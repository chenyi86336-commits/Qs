mod downloads;
mod lyrics;
mod roaming;
mod signer;
mod state;
mod stream_proxy;

use std::collections::{HashMap, HashSet};
use std::fs;

use jni::objects::{JClass, JString};
use jni::sys::{jboolean, jint, jlong, jstring, JNI_TRUE};
use jni::JNIEnv;
use libresoda::model::{Playlist, QRLoginStatus, Song};
use libresoda::soda::collection::{collect_media, collected_items, uncollect_media};
use libresoda::soda::media_ref::MediaRef;
use libresoda::soda::playlist::fetch_playlist_detail_paged;
use libresoda::soda::quality::is_lossless;
use libresoda::soda::track::fetch_web_track_v2;
use libresoda::soda::user_playlist::fetch_pc_me;
use serde::Serialize;

use crate::downloads::{
    delete_download, download_direct_track, download_track, find_downloaded_track, list_downloads,
    load_downloaded_lyrics, DirectDownloadInput, DownloadTrackInput, DownloadedTrackMeta,
};
use crate::lyrics::{parse_raw_or_lrc_lyrics, LyricLineDto};
use crate::roaming::{
    fetch_discover_radios, fetch_feed_scenes, fetch_roaming_songs, FeedSceneDto, PlayedInput,
};
use crate::stream_proxy::{
    invalidate_cache_prefix, start_or_reuse_direct_proxy, start_or_reuse_stream, CachedTrackMeta,
};

#[derive(Serialize)]
struct HandshakeResult {
    ok: bool,
    arch: &'static str,
    pointer_bits: usize,
    engine_version: &'static str,
    data_dir: String,
    message: &'static str,
}

#[derive(Serialize)]
struct InitResult {
    ok: bool,
    logged_in: bool,
    has_device: bool,
    arch: &'static str,
    pointer_bits: usize,
    engine_version: &'static str,
    quality: String,
    signer_mode: String,
    error: String,
}

#[derive(Serialize)]
struct QrCreatePayload {
    ok: bool,
    token: String,
    scan_url: String,
    qr_image: String,
    expire_time: i64,
    error: String,
}

#[derive(Serialize)]
struct QrPollPayload {
    ok: bool,
    status: &'static str,
    message: String,
    logged_in: bool,
    verify_url: String,
    error: String,
}

#[derive(Serialize)]
struct AccountPayload {
    ok: bool,
    logged_in: bool,
    user_id: String,
    nickname: String,
    avatar_url: String,
    is_vip: bool,
    vip_stage: String,
    error: String,
}

#[derive(Serialize)]
struct SimpleResult {
    ok: bool,
    error: String,
}

#[derive(Serialize)]
struct PlaylistDto {
    id: String,
    name: String,
    cover: String,
    track_count: i64,
    play_count: i64,
    creator: String,
    description: String,
}

#[derive(Serialize)]
struct PlaylistsPayload {
    ok: bool,
    playlists: Vec<PlaylistDto>,
    has_more: bool,
    next_cursor: String,
    error: String,
}

#[derive(Serialize)]
struct TrackDto {
    id: String,
    name: String,
    artist: String,
    album: String,
    duration_ms: i64,
    cover: String,
    is_vip: bool,
    is_invalid: bool,
}

#[derive(Serialize)]
struct TracksPayload {
    ok: bool,
    playlist_id: String,
    total: usize,
    offset: usize,
    has_more: bool,
    tracks: Vec<TrackDto>,
    error: String,
}

#[derive(Serialize)]
struct TrackIdsPayload {
    ok: bool,
    ids: Vec<String>,
    error: String,
}

#[derive(Serialize)]
struct FeedModesPayload {
    ok: bool,
    scenes: Vec<FeedSceneDto>,
    error: String,
}

#[derive(Serialize)]
struct PrepareAudioPayload {
    ok: bool,
    track_id: String,
    play_uri: String,
    format: String,
    quality: String,
    bitrate: i64,
    duration_sec: f64,
    size: i64,
    is_preview: bool,
    is_lossless: bool,
    is_direct: bool,
    note: String,
    from_cache: bool,
    error: String,
}

#[derive(Serialize)]
struct ProxyUrlPayload {
    ok: bool,
    play_uri: String,
    from_cache: bool,
    detected_ext: String,
    error: String,
}

#[derive(Serialize)]
struct LyricsPayload {
    ok: bool,
    track_id: String,
    lines: Vec<LyricLineDto>,
    error: String,
}

#[derive(Serialize)]
struct DownloadsListPayload {
    ok: bool,
    tracks: Vec<DownloadedTrackMeta>,
    total_bytes: u64,
    error: String,
}

#[derive(Serialize)]
struct DownloadOnePayload {
    ok: bool,
    track: Option<DownloadedTrackMeta>,
    error: String,
}

#[derive(Serialize)]
struct CacheStatsPayload {
    ok: bool,
    file_count: usize,
    total_bytes: u64,
    error: String,
}

fn to_jstring<'local>(env: &mut JNIEnv<'local>, value: impl Serialize) -> jstring {
    let json = serde_json::to_string(&value)
        .unwrap_or_else(|_| r#"{"ok":false,"error":"JSON序列化失败"}"#.to_string());
    match env.new_string(json) {
        Ok(s) => s.into_raw(),
        Err(_) => std::ptr::null_mut(),
    }
}

fn read_jstring<'local>(env: &mut JNIEnv<'local>, input: &JString<'local>) -> String {
    match env.get_string(input) {
        Ok(s) => s.into(),
        Err(_) => String::new(),
    }
}

fn map_playlist(p: Playlist) -> PlaylistDto {
    PlaylistDto {
        id: p.id,
        name: p.name,
        cover: p.cover,
        track_count: p.track_count,
        play_count: p.play_count,
        creator: p.creator,
        description: p.description,
    }
}

fn normalize_duration_ms(raw: i64) -> i64 {
    if raw <= 0 {
        0
    } else if raw < 10_000 {
        raw.saturating_mul(1000)
    } else {
        raw
    }
}

fn map_track(s: &Song) -> TrackDto {
    TrackDto {
        id: s.id.clone(),
        name: s.name.clone(),
        artist: s.artist.clone(),
        album: s.album.clone(),
        duration_ms: normalize_duration_ms(s.duration),
        cover: s.cover.clone(),
        is_vip: s.is_vip,
        is_invalid: s.is_invalid,
    }
}

fn status_str(status: QRLoginStatus) -> &'static str {
    match status {
        QRLoginStatus::Waiting => "waiting",
        QRLoginStatus::Scanned => "scanned",
        QRLoginStatus::Success => "success",
        QRLoginStatus::Expired => "expired",
        QRLoginStatus::Failed => "failed",
    }
}

fn sanitize_token(raw: &str) -> String {
    raw.chars()
        .filter(|c| c.is_ascii_alphanumeric() || *c == '_' || *c == '-')
        .collect()
}

fn sanitize_ext(format: &str) -> String {
    let lower = format.trim().to_ascii_lowercase();
    match lower.as_str() {
        "m4a" | "mp4" | "aac" | "flac" | "mp3" | "ogg" | "wav" => lower,
        _ => String::from("m4a"),
    }
}

fn normalize_https_url(url: &str) -> String {
    let trimmed = url.trim();
    if let Some(rest) = trimmed.strip_prefix("http://") {
        format!("https://{rest}")
    } else {
        trimmed.to_string()
    }
}

fn prepare_audio_internal(tid: &str, allow_direct_play: bool) -> PrepareAudioPayload {
    let safe_id = sanitize_token(tid);
    if safe_id.is_empty() {
        return PrepareAudioPayload {
            ok: false,
            track_id: tid.to_string(),
            play_uri: String::new(),
            format: String::new(),
            quality: String::new(),
            bitrate: 0,
            duration_sec: 0.0,
            size: 0,
            is_preview: false,
            is_lossless: false,
            is_direct: false,
            note: String::new(),
            from_cache: false,
            error: String::from("无效曲目 ID"),
        };
    }

    let engine = match state::get_engine() {
        Ok(e) => e,
        Err(err) => {
            return PrepareAudioPayload {
                ok: false,
                track_id: tid.to_string(),
                play_uri: String::new(),
                format: String::new(),
                quality: String::new(),
                bitrate: 0,
                duration_sec: 0.0,
                size: 0,
                is_preview: false,
                is_lossless: false,
                is_direct: false,
                note: String::new(),
                from_cache: false,
                error: err,
            };
        }
    };

    if let Some((dl_meta, dl_path)) = find_downloaded_track(engine, tid) {
        return PrepareAudioPayload {
            ok: true,
            track_id: tid.to_string(),
            play_uri: format!("file://{}", dl_path.to_string_lossy()),
            format: dl_meta.format,
            quality: dl_meta.quality,
            bitrate: dl_meta.bitrate,
            duration_sec: (dl_meta.duration_ms as f64) / 1000.0,
            size: dl_meta.size,
            is_preview: dl_meta.is_preview,
            is_lossless: dl_meta.is_lossless,
            is_direct: false,
            note: String::from("本地离线音频"),
            from_cache: true,
            error: String::new(),
        };
    }

    let prefs = engine.prefs.lock().map(|g| g.clone()).unwrap_or_default();
    let cache_key = format!("{}_{}", safe_id, sanitize_token(&prefs.quality));
    let meta_path = engine
        .audio_cache_dir
        .join(format!("{cache_key}.meta.json"));

    if let Ok(raw_meta) = fs::read_to_string(&meta_path) {
        if let Ok(meta) = serde_json::from_str::<CachedTrackMeta>(&raw_meta) {
            let cached_file = engine.audio_cache_dir.join(&meta.file_name);
            if !meta.is_preview
                && cached_file.is_file()
                && fs::metadata(&cached_file)
                    .map(|m| m.len() > 8192)
                    .unwrap_or(false)
            {
                return PrepareAudioPayload {
                    ok: true,
                    track_id: tid.to_string(),
                    play_uri: format!("file://{}", cached_file.to_string_lossy()),
                    format: meta.format,
                    quality: meta.quality,
                    bitrate: meta.bitrate,
                    duration_sec: meta.duration_sec,
                    size: meta.size,
                    is_preview: meta.is_preview,
                    is_lossless: meta.is_lossless,
                    is_direct: false,
                    note: meta.note,
                    from_cache: true,
                    error: String::new(),
                };
            }
        }
    }

    let _ = fs::create_dir_all(&engine.audio_cache_dir);
    state::trim_audio_cache_if_needed(&engine.audio_cache_dir, &cache_key);

    let song = Song {
        id: tid.to_string(),
        ..Default::default()
    };
    let info = match engine.soda.get_download_info(&song) {
        Ok(i) => i,
        Err(err) => {
            return PrepareAudioPayload {
                ok: false,
                track_id: tid.to_string(),
                play_uri: String::new(),
                format: String::new(),
                quality: String::new(),
                bitrate: 0,
                duration_sec: 0.0,
                size: 0,
                is_preview: false,
                is_lossless: false,
                is_direct: false,
                note: String::new(),
                from_cache: false,
                error: format!("解析音频流失败: {err}"),
            };
        }
    };

    let ext = sanitize_ext(&info.format);
    let lossless = is_lossless(&info);
    let note_text = if !info.note.trim().is_empty() {
        info.note.clone()
    } else if info.is_preview {
        String::from("当前为试听片段（签名波动或需会员权限）")
    } else {
        String::new()
    };

    if allow_direct_play && info.play_auth.trim().is_empty() && info.url.trim().starts_with("http") {
        return PrepareAudioPayload {
            ok: true,
            track_id: tid.to_string(),
            play_uri: normalize_https_url(&info.url),
            format: ext,
            quality: info.quality,
            bitrate: info.bitrate,
            duration_sec: info.duration,
            size: info.size,
            is_preview: info.is_preview,
            is_lossless: lossless,
            is_direct: true,
            note: note_text,
            from_cache: false,
            error: String::new(),
        };
    }

    match start_or_reuse_stream(
        cache_key,
        ext.clone(),
        engine.audio_cache_dir.clone(),
        info.clone(),
    ) {
        Ok(local_url) => PrepareAudioPayload {
            ok: true,
            track_id: tid.to_string(),
            play_uri: local_url,
            format: ext,
            quality: info.quality,
            bitrate: info.bitrate,
            duration_sec: info.duration,
            size: info.size,
            is_preview: info.is_preview,
            is_lossless: lossless,
            is_direct: false,
            note: note_text,
            from_cache: false,
            error: String::new(),
        },
        Err(err) => PrepareAudioPayload {
            ok: false,
            track_id: tid.to_string(),
            play_uri: String::new(),
            format: String::new(),
            quality: String::new(),
            bitrate: 0,
            duration_sec: 0.0,
            size: 0,
            is_preview: false,
            is_lossless: false,
            is_direct: false,
            note: String::new(),
            from_cache: false,
            error: err,
        },
    }
}

#[no_mangle]
pub extern "system" fn Java_com_qishui_watch_bridge_NativeBridge_nativeHandshake<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    data_dir: JString<'local>,
) -> jstring {
    let dir_str = read_jstring(&mut env, &data_dir);
    let payload = HandshakeResult {
        ok: true,
        arch: std::env::consts::ARCH,
        pointer_bits: usize::BITS as usize,
        engine_version: env!("CARGO_PKG_VERSION"),
        data_dir: dir_str,
        message: "32-bit libresoda v8.2 + 落雪首包验流引擎就绪",
    };
    to_jstring(&mut env, payload)
}

#[no_mangle]
pub extern "system" fn Java_com_qishui_watch_bridge_NativeBridge_nativeInitEngine<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    data_dir: JString<'local>,
) -> jstring {
    let dir = read_jstring(&mut env, &data_dir);
    let payload = match state::init_engine(&dir) {
        Ok(engine) => {
            let prefs = engine.prefs.lock().map(|g| g.clone()).unwrap_or_default();
            InitResult {
                ok: true,
                logged_in: !engine.soda.cookie().trim().is_empty(),
                has_device: engine.soda.qr_device().is_some(),
                arch: std::env::consts::ARCH,
                pointer_bits: usize::BITS as usize,
                engine_version: env!("CARGO_PKG_VERSION"),
                quality: prefs.quality,
                signer_mode: prefs.signer_mode,
                error: String::new(),
            }
        }
        Err(err) => InitResult {
            ok: false,
            logged_in: false,
            has_device: false,
            arch: std::env::consts::ARCH,
            pointer_bits: usize::BITS as usize,
            engine_version: env!("CARGO_PKG_VERSION"),
            quality: String::from("high"),
            signer_mode: String::from("dual"),
            error: err,
        },
    };
    to_jstring(&mut env, payload)
}

#[no_mangle]
pub extern "system" fn Java_com_qishui_watch_bridge_NativeBridge_nativeCreateQr<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
) -> jstring {
    let payload = match state::get_engine() {
        Ok(engine) => match engine.soda.create_qr() {
            Ok(qr) => QrCreatePayload {
                ok: true,
                token: qr.token,
                scan_url: qr.scan_url,
                qr_image: qr.qr_image,
                expire_time: qr.expire_time,
                error: String::new(),
            },
            Err(err) => QrCreatePayload {
                ok: false,
                token: String::new(),
                scan_url: String::new(),
                qr_image: String::new(),
                expire_time: 0,
                error: format!("获取二维码失败: {err}"),
            },
        },
        Err(err) => QrCreatePayload {
            ok: false,
            token: String::new(),
            scan_url: String::new(),
            qr_image: String::new(),
            expire_time: 0,
            error: err,
        },
    };
    to_jstring(&mut env, payload)
}

#[no_mangle]
pub extern "system" fn Java_com_qishui_watch_bridge_NativeBridge_nativePollQr<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    token: JString<'local>,
) -> jstring {
    let token_str = read_jstring(&mut env, &token);
    let payload = match state::get_engine() {
        Ok(engine) => match engine.soda.check_qr(&token_str) {
            Ok(res) => {
                let status = status_str(res.status);
                let mut logged_in = false;
                let mut save_err = String::new();
                if res.status == QRLoginStatus::Success {
                    let effective_cookie = if !res.cookie.trim().is_empty() {
                        res.cookie.clone()
                    } else {
                        engine.soda.cookie()
                    };
                    if !effective_cookie.trim().is_empty() {
                        engine.soda.set_cookie(effective_cookie.clone());
                        if let Err(e) = state::save_cookie(&engine.data_dir, &effective_cookie) {
                            save_err = e;
                        }
                        logged_in = true;
                    }
                }
                let verify_url = engine
                    .soda
                    .second_verify_url(&token_str)
                    .unwrap_or_default();
                QrPollPayload {
                    ok: true,
                    status,
                    message: res.message,
                    logged_in,
                    verify_url,
                    error: save_err,
                }
            }
            Err(err) => QrPollPayload {
                ok: false,
                status: "failed",
                message: String::new(),
                logged_in: false,
                verify_url: String::new(),
                error: format!("轮询状态失败: {err}"),
            },
        },
        Err(err) => QrPollPayload {
            ok: false,
            status: "failed",
            message: String::new(),
            logged_in: false,
            verify_url: String::new(),
            error: err,
        },
    };
    to_jstring(&mut env, payload)
}

#[no_mangle]
pub extern "system" fn Java_com_qishui_watch_bridge_NativeBridge_nativeGetAccountInfo<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
) -> jstring {
    let payload = match state::get_engine() {
        Ok(engine) => {
            if engine.soda.cookie().trim().is_empty() {
                AccountPayload {
                    ok: true,
                    logged_in: false,
                    user_id: String::new(),
                    nickname: String::new(),
                    avatar_url: String::new(),
                    is_vip: false,
                    vip_stage: String::new(),
                    error: String::new(),
                }
            } else {
                match fetch_pc_me(&engine.soda) {
                    Ok(resp) => {
                        let info = resp.my_info;
                        let name = if !info.nickname.trim().is_empty() {
                            info.nickname
                        } else {
                            info.public_name
                        };
                        let avatar = info
                            .larger_avatar_url
                            .urls
                            .into_iter()
                            .find(|u| !u.trim().is_empty())
                            .unwrap_or_default();
                        let logged_in = !info.id.trim().is_empty() || !name.trim().is_empty();
                        AccountPayload {
                            ok: true,
                            logged_in,
                            user_id: info.id,
                            nickname: name,
                            avatar_url: avatar,
                            is_vip: info.is_vip,
                            vip_stage: info.vip_stage,
                            error: if logged_in {
                                String::new()
                            } else {
                                resp.status_info.status_msg
                            },
                        }
                    }
                    Err(err) => AccountPayload {
                        ok: false,
                        logged_in: false,
                        user_id: String::new(),
                        nickname: String::new(),
                        avatar_url: String::new(),
                        is_vip: false,
                        vip_stage: String::new(),
                        error: format!("获取账号信息失败: {err}"),
                    },
                }
            }
        }
        Err(err) => AccountPayload {
            ok: false,
            logged_in: false,
            user_id: String::new(),
            nickname: String::new(),
            avatar_url: String::new(),
            is_vip: false,
            vip_stage: String::new(),
            error: err,
        },
    };
    to_jstring(&mut env, payload)
}

#[no_mangle]
pub extern "system" fn Java_com_qishui_watch_bridge_NativeBridge_nativeLogout<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
) -> jstring {
    let payload = match state::get_engine() {
        Ok(engine) => {
            engine.soda.set_cookie("");
            state::clear_cookie(&engine.data_dir);
            state::clear_local_liked_ids(&engine.data_dir);
            if let Ok(mut cache) = engine.playlist_cache.lock() {
                cache.clear();
            }
            if let Ok(mut lrc_cache) = engine.lyrics_cache.lock() {
                lrc_cache.clear();
            }
            SimpleResult {
                ok: true,
                error: String::new(),
            }
        }
        Err(err) => SimpleResult {
            ok: false,
            error: err,
        },
    };
    to_jstring(&mut env, payload)
}

#[no_mangle]
pub extern "system" fn Java_com_qishui_watch_bridge_NativeBridge_nativeGetMyPlaylists<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    cursor: JString<'local>,
    count: jint,
) -> jstring {
    let cursor_str = read_jstring(&mut env, &cursor);
    let safe_count = (count as i64).clamp(1, 50);
    let payload = match state::get_engine() {
        Ok(engine) => match engine.soda.get_my_playlists(&cursor_str, safe_count) {
            Ok(page) => {
                if cursor_str.is_empty() && page.playlists.is_empty() {
                    match engine.soda.get_user_playlists(1, safe_count) {
                        Ok(fallback_list) => PlaylistsPayload {
                            ok: true,
                            playlists: fallback_list.into_iter().map(map_playlist).collect(),
                            has_more: false,
                            next_cursor: String::new(),
                            error: String::new(),
                        },
                        Err(_) => PlaylistsPayload {
                            ok: true,
                            playlists: Vec::new(),
                            has_more: page.has_more,
                            next_cursor: page.next_cursor,
                            error: String::new(),
                        },
                    }
                } else {
                    PlaylistsPayload {
                        ok: true,
                        playlists: page.playlists.into_iter().map(map_playlist).collect(),
                        has_more: page.has_more,
                        next_cursor: page.next_cursor,
                        error: String::new(),
                    }
                }
            }
            Err(first_err) => {
                if cursor_str.is_empty() {
                    match engine.soda.get_user_playlists(1, safe_count) {
                        Ok(fallback_list) => PlaylistsPayload {
                            ok: true,
                            playlists: fallback_list.into_iter().map(map_playlist).collect(),
                            has_more: false,
                            next_cursor: String::new(),
                            error: String::new(),
                        },
                        Err(second_err) => PlaylistsPayload {
                            ok: false,
                            playlists: Vec::new(),
                            has_more: false,
                            next_cursor: String::new(),
                            error: format!("拉取歌单失败: {first_err} / {second_err}"),
                        },
                    }
                } else {
                    PlaylistsPayload {
                        ok: false,
                        playlists: Vec::new(),
                        has_more: false,
                        next_cursor: String::new(),
                        error: format!("加载更多歌单失败: {first_err}"),
                    }
                }
            }
        },
        Err(err) => PlaylistsPayload {
            ok: false,
            playlists: Vec::new(),
            has_more: false,
            next_cursor: String::new(),
            error: err,
        },
    };
    to_jstring(&mut env, payload)
}

#[no_mangle]
pub extern "system" fn Java_com_qishui_watch_bridge_NativeBridge_nativeGetRecommendPlaylists<
    'local,
>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
) -> jstring {
    let payload = match state::get_engine() {
        Ok(engine) => match engine.soda.get_recommend_playlists() {
            Ok(list) => PlaylistsPayload {
                ok: true,
                playlists: list.into_iter().map(map_playlist).collect(),
                has_more: false,
                next_cursor: String::new(),
                error: String::new(),
            },
            Err(err) => PlaylistsPayload {
                ok: false,
                playlists: Vec::new(),
                has_more: false,
                next_cursor: String::new(),
                error: format!("拉取推荐歌单失败: {err}"),
            },
        },
        Err(err) => PlaylistsPayload {
            ok: false,
            playlists: Vec::new(),
            has_more: false,
            next_cursor: String::new(),
            error: err,
        },
    };
    to_jstring(&mut env, payload)
}

#[no_mangle]
pub extern "system" fn Java_com_qishui_watch_bridge_NativeBridge_nativeGetDiscoverRadios<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
) -> jstring {
    let payload = match state::get_engine() {
        Ok(engine) => match fetch_discover_radios(&engine.soda) {
            Ok(list) => PlaylistsPayload {
                ok: true,
                playlists: list.into_iter().map(map_playlist).collect(),
                has_more: false,
                next_cursor: String::new(),
                error: String::new(),
            },
            Err(err) => PlaylistsPayload {
                ok: false,
                playlists: Vec::new(),
                has_more: false,
                next_cursor: String::new(),
                error: err,
            },
        },
        Err(err) => PlaylistsPayload {
            ok: false,
            playlists: Vec::new(),
            has_more: false,
            next_cursor: String::new(),
            error: err,
        },
    };
    to_jstring(&mut env, payload)
}

#[no_mangle]
pub extern "system" fn Java_com_qishui_watch_bridge_NativeBridge_nativeSearchTracks<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    keyword: JString<'local>,
) -> jstring {
    let kw = read_jstring(&mut env, &keyword);
    let trimmed = kw.trim();
    if trimmed.is_empty() {
        return to_jstring(
            &mut env,
            TracksPayload {
                ok: true,
                playlist_id: String::from("search"),
                total: 0,
                offset: 0,
                has_more: false,
                tracks: Vec::new(),
                error: String::new(),
            },
        );
    }
    let payload = match state::get_engine() {
        Ok(engine) => match engine.soda.search(trimmed) {
            Ok(songs) => {
                let total = songs.len();
                TracksPayload {
                    ok: true,
                    playlist_id: format!("search:{trimmed}"),
                    total,
                    offset: 0,
                    has_more: false,
                    tracks: songs.iter().take(40).map(map_track).collect(),
                    error: String::new(),
                }
            }
            Err(err) => TracksPayload {
                ok: false,
                playlist_id: String::from("search"),
                total: 0,
                offset: 0,
                has_more: false,
                tracks: Vec::new(),
                error: format!("搜索失败: {err}"),
            },
        },
        Err(err) => TracksPayload {
            ok: false,
            playlist_id: String::from("search"),
            total: 0,
            offset: 0,
            has_more: false,
            tracks: Vec::new(),
            error: err,
        },
    };
    to_jstring(&mut env, payload)
}

#[no_mangle]
pub extern "system" fn Java_com_qishui_watch_bridge_NativeBridge_nativeGetPlaylistTracks<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    playlist_id: JString<'local>,
    offset: jint,
    limit: jint,
    force_refresh: jboolean,
) -> jstring {
    let pid = read_jstring(&mut env, &playlist_id);
    let start = offset.max(0) as usize;
    let page_size = limit.clamp(1, 50) as usize;
    let refresh = force_refresh == JNI_TRUE;
    let payload = match state::get_engine() {
        Ok(engine) => {
            let cached_songs = if !refresh {
                engine
                    .playlist_cache
                    .lock()
                    .ok()
                    .and_then(|map| map.get(&pid).cloned())
            } else {
                None
            };
            let songs_res: Result<Vec<Song>, String> = match cached_songs {
                Some(songs) => Ok(songs),
                None => {
                    let fetched = fetch_playlist_detail_paged(&engine.soda, &pid)
                        .map(|(_, songs)| songs)
                        .or_else(|_| engine.soda.get_playlist_songs(&pid))
                        .map_err(|e| format!("拉取歌单曲目失败: {e}"));
                    if let Ok(ref list) = fetched {
                        if let Ok(mut map) = engine.playlist_cache.lock() {
                            if map.len() >= 6 && !map.contains_key(&pid) {
                                map.clear();
                            }
                            map.insert(pid.clone(), list.clone());
                        }
                    }
                    fetched
                }
            };
            match songs_res {
                Ok(all_songs) => {
                    let total = all_songs.len();
                    let end = (start.saturating_add(page_size)).min(total);
                    let slice = if start < total {
                        all_songs[start..end].iter().map(map_track).collect()
                    } else {
                        Vec::new()
                    };
                    TracksPayload {
                        ok: true,
                        playlist_id: pid,
                        total,
                        offset: start,
                        has_more: end < total,
                        tracks: slice,
                        error: String::new(),
                    }
                }
                Err(err) => TracksPayload {
                    ok: false,
                    playlist_id: pid,
                    total: 0,
                    offset: start,
                    has_more: false,
                    tracks: Vec::new(),
                    error: err,
                },
            }
        }
        Err(err) => TracksPayload {
            ok: false,
            playlist_id: pid,
            total: 0,
            offset: start,
            has_more: false,
            tracks: Vec::new(),
            error: err,
        },
    };
    to_jstring(&mut env, payload)
}

#[no_mangle]
pub extern "system" fn Java_com_qishui_watch_bridge_NativeBridge_nativeGetLikedTrackIds<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    sync_remote: jboolean,
) -> jstring {
    let do_remote = sync_remote == JNI_TRUE;
    let payload = match state::get_engine() {
        Ok(engine) => {
            let mut id_set: HashSet<String> = state::load_local_liked_ids(&engine.data_dir)
                .into_iter()
                .filter(|s| !s.trim().is_empty())
                .collect();
            if do_remote {
                if let Ok(items) = collected_items(&engine.soda, "", 50, &["track"]) {
                    let mut changed = false;
                    for item in items {
                        let id = item.id().trim().to_string();
                        if !id.is_empty() && id_set.insert(id) {
                            changed = true;
                        }
                    }
                    if changed {
                        let vec_ids: Vec<String> = id_set.iter().cloned().collect();
                        state::save_local_liked_ids(&engine.data_dir, &vec_ids);
                    }
                }
            }
            TrackIdsPayload {
                ok: true,
                ids: id_set.into_iter().collect(),
                error: String::new(),
            }
        }
        Err(err) => TrackIdsPayload {
            ok: false,
            ids: Vec::new(),
            error: err,
        },
    };
    to_jstring(&mut env, payload)
}

#[no_mangle]
pub extern "system" fn Java_com_qishui_watch_bridge_NativeBridge_nativeMergeLocalLikedIds<
    'local,
>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    ids_json: JString<'local>,
) -> jstring {
    let raw = read_jstring(&mut env, &ids_json);
    let incoming: Vec<String> = serde_json::from_str(&raw).unwrap_or_default();
    let payload = match state::get_engine() {
        Ok(engine) => {
            let mut id_set: HashSet<String> = state::load_local_liked_ids(&engine.data_dir)
                .into_iter()
                .collect();
            let mut changed = false;
            for id in incoming {
                let t = id.trim().to_string();
                if !t.is_empty() && id_set.insert(t) {
                    changed = true;
                }
            }
            if changed {
                let merged: Vec<String> = id_set.into_iter().collect();
                state::save_local_liked_ids(&engine.data_dir, &merged);
            }
            SimpleResult {
                ok: true,
                error: String::new(),
            }
        }
        Err(err) => SimpleResult {
            ok: false,
            error: err,
        },
    };
    to_jstring(&mut env, payload)
}

#[no_mangle]
pub extern "system" fn Java_com_qishui_watch_bridge_NativeBridge_nativeSetTrackLiked<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    track_id: JString<'local>,
    liked: jboolean,
) -> jstring {
    let tid = read_jstring(&mut env, &track_id);
    let want_like = liked == JNI_TRUE;
    if tid.trim().is_empty() {
        return to_jstring(
            &mut env,
            SimpleResult {
                ok: false,
                error: String::from("曲目 ID 为空"),
            },
        );
    }
    let payload = match state::get_engine() {
        Ok(engine) => {
            let clean_id = tid.trim().to_string();
            let media_ref = [MediaRef::track(&clean_id)];
            let res = if want_like {
                collect_media(&engine.soda, &media_ref)
            } else {
                uncollect_media(&engine.soda, &media_ref)
            };
            match res {
                Ok(_) => {
                    let mut id_set: HashSet<String> = state::load_local_liked_ids(&engine.data_dir)
                        .into_iter()
                        .collect();
                    if want_like {
                        id_set.insert(clean_id);
                    } else {
                        id_set.remove(&clean_id);
                    }
                    let updated: Vec<String> = id_set.into_iter().collect();
                    state::save_local_liked_ids(&engine.data_dir, &updated);
                    SimpleResult {
                        ok: true,
                        error: String::new(),
                    }
                }
                Err(err) => SimpleResult {
                    ok: false,
                    error: format!("红心同步失败: {err}"),
                },
            }
        }
        Err(err) => SimpleResult {
            ok: false,
            error: err,
        },
    };
    to_jstring(&mut env, payload)
}

#[no_mangle]
pub extern "system" fn Java_com_qishui_watch_bridge_NativeBridge_nativeGetFeedModes<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
) -> jstring {
    let payload = match state::get_engine() {
        Ok(engine) => match fetch_feed_scenes(&engine.soda) {
            Ok(scenes) => FeedModesPayload {
                ok: true,
                scenes,
                error: String::new(),
            },
            Err(err) => FeedModesPayload {
                ok: false,
                scenes: Vec::new(),
                error: err,
            },
        },
        Err(err) => FeedModesPayload {
            ok: false,
            scenes: Vec::new(),
            error: err,
        },
    };
    to_jstring(&mut env, payload)
}

#[no_mangle]
pub extern "system" fn Java_com_qishui_watch_bridge_NativeBridge_nativeFetchRoamingTracks<
    'local,
>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    scene_mode_id: jlong,
    sub_queue_type: JString<'local>,
    played_json: JString<'local>,
) -> jstring {
    let sub_type = read_jstring(&mut env, &sub_queue_type);
    let played_raw = read_jstring(&mut env, &played_json);
    let played_inputs: Vec<PlayedInput> = if played_raw.trim().is_empty() {
        Vec::new()
    } else {
        serde_json::from_str(&played_raw).unwrap_or_default()
    };
    let payload = match state::get_engine() {
        Ok(engine) => {
            match fetch_roaming_songs(&engine.soda, scene_mode_id, &sub_type, &played_inputs) {
                Ok(songs) => {
                    let total = songs.len();
                    TracksPayload {
                        ok: true,
                        playlist_id: format!("roaming:{scene_mode_id}:{sub_type}"),
                        total,
                        offset: 0,
                        has_more: true,
                        tracks: songs.iter().map(map_track).collect(),
                        error: String::new(),
                    }
                }
                Err(err) => TracksPayload {
                    ok: false,
                    playlist_id: String::from("roaming"),
                    total: 0,
                    offset: 0,
                    has_more: false,
                    tracks: Vec::new(),
                    error: err,
                },
            }
        }
        Err(err) => TracksPayload {
            ok: false,
            playlist_id: String::from("roaming"),
            total: 0,
            offset: 0,
            has_more: false,
            tracks: Vec::new(),
            error: err,
        },
    };
    to_jstring(&mut env, payload)
}

#[no_mangle]
pub extern "system" fn Java_com_qishui_watch_bridge_NativeBridge_nativePrepareTrackAudio<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    track_id: JString<'local>,
) -> jstring {
    let tid = read_jstring(&mut env, &track_id);
    let payload = prepare_audio_internal(&tid, true);
    to_jstring(&mut env, payload)
}

#[no_mangle]
pub extern "system" fn Java_com_qishui_watch_bridge_NativeBridge_nativePrefetchTrack<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    track_id: JString<'local>,
) -> jstring {
    let tid = read_jstring(&mut env, &track_id);
    let res = prepare_audio_internal(&tid, false);
    to_jstring(
        &mut env,
        SimpleResult {
            ok: res.ok,
            error: res.error,
        },
    )
}

#[no_mangle]
pub extern "system" fn Java_com_qishui_watch_bridge_NativeBridge_nativeGetLyrics<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    track_id: JString<'local>,
) -> jstring {
    let tid = read_jstring(&mut env, &track_id);
    if tid.trim().is_empty() {
        return to_jstring(
            &mut env,
            LyricsPayload {
                ok: false,
                track_id: tid,
                lines: Vec::new(),
                error: String::from("曲目 ID 为空"),
            },
        );
    }
    let payload = match state::get_engine() {
        Ok(engine) => {
            if let Ok(cache) = engine.lyrics_cache.lock() {
                if let Some((_, cached)) = cache.iter().find(|(id, _)| id == &tid) {
                    return to_jstring(
                        &mut env,
                        LyricsPayload {
                            ok: true,
                            track_id: tid,
                            lines: cached.clone(),
                            error: String::new(),
                        },
                    );
                }
            }

            if let Some(offline_lines) = load_downloaded_lyrics(engine, &tid) {
                return to_jstring(
                    &mut env,
                    LyricsPayload {
                        ok: true,
                        track_id: tid,
                        lines: offline_lines,
                        error: String::new(),
                    },
                );
            }

            let raw_lyric_res: Result<String, String> = match fetch_web_track_v2(&engine.soda, &tid)
            {
                Ok(resp) if !resp.lyric.content.trim().is_empty() => Ok(resp.lyric.content),
                _ => {
                    let song = Song {
                        id: tid.clone(),
                        ..Default::default()
                    };
                    engine
                        .soda
                        .get_lyrics(&song)
                        .map_err(|e| format!("获取歌词失败: {e}"))
                }
            };

            match raw_lyric_res {
                Ok(raw_text) => {
                    let parsed = parse_raw_or_lrc_lyrics(&raw_text);
                    if let Ok(mut cache) = engine.lyrics_cache.lock() {
                        if cache.len() >= 12 {
                            cache.remove(0);
                        }
                        cache.push((tid.clone(), parsed.clone()));
                    }
                    LyricsPayload {
                        ok: true,
                        track_id: tid,
                        lines: parsed,
                        error: String::new(),
                    }
                }
                Err(err) => LyricsPayload {
                    ok: false,
                    track_id: tid,
                    lines: Vec::new(),
                    error: err,
                },
            }
        }
        Err(err) => LyricsPayload {
            ok: false,
            track_id: tid,
            lines: Vec::new(),
            error: err,
        },
    };
    to_jstring(&mut env, payload)
}

#[no_mangle]
pub extern "system" fn Java_com_qishui_watch_bridge_NativeBridge_nativeSetPreferences<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    quality: JString<'local>,
    signer_mode: JString<'local>,
) -> jstring {
    let q = read_jstring(&mut env, &quality);
    let sm = read_jstring(&mut env, &signer_mode);
    let payload = match state::get_engine() {
        Ok(engine) => {
            let updated = state::EnginePrefs {
                schema_version: state::CURRENT_PREFS_SCHEMA,
                quality: if q.trim().is_empty() {
                    String::from("high")
                } else {
                    q
                },
                signer_mode: if sm.trim().is_empty() {
                    String::from("dual")
                } else {
                    sm
                },
            };
            state::apply_prefs_to_soda(&engine.soda, &updated);
            if let Ok(mut guard) = engine.prefs.lock() {
                *guard = updated.clone();
            }
            match state::save_prefs(&engine.data_dir, &updated) {
                Ok(()) => SimpleResult {
                    ok: true,
                    error: String::new(),
                },
                Err(e) => SimpleResult {
                    ok: false,
                    error: e,
                },
            }
        }
        Err(err) => SimpleResult {
            ok: false,
            error: err,
        },
    };
    to_jstring(&mut env, payload)
}

#[no_mangle]
pub extern "system" fn Java_com_qishui_watch_bridge_NativeBridge_nativeGetCacheStats<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
) -> jstring {
    let payload = match state::get_engine() {
        Ok(engine) => {
            let (count, bytes) = state::audio_cache_stats(&engine.audio_cache_dir);
            CacheStatsPayload {
                ok: true,
                file_count: count,
                total_bytes: bytes,
                error: String::new(),
            }
        }
        Err(err) => CacheStatsPayload {
            ok: false,
            file_count: 0,
            total_bytes: 0,
            error: err,
        },
    };
    to_jstring(&mut env, payload)
}

#[no_mangle]
pub extern "system" fn Java_com_qishui_watch_bridge_NativeBridge_nativeClearAudioCache<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
) -> jstring {
    let payload = match state::get_engine() {
        Ok(engine) => {
            let _ = state::clear_audio_cache(&engine.audio_cache_dir);
            let (count, bytes) = state::audio_cache_stats(&engine.audio_cache_dir);
            CacheStatsPayload {
                ok: true,
                file_count: count,
                total_bytes: bytes,
                error: String::new(),
            }
        }
        Err(err) => CacheStatsPayload {
            ok: false,
            file_count: 0,
            total_bytes: 0,
            error: err,
        },
    };
    to_jstring(&mut env, payload)
}

#[no_mangle]
pub extern "system" fn Java_com_qishui_watch_bridge_NativeBridge_nativeGetDownloadedTracks<
    'local,
>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
) -> jstring {
    let payload = match state::get_engine() {
        Ok(engine) => {
            let (tracks, total_bytes) = list_downloads(engine);
            DownloadsListPayload {
                ok: true,
                tracks,
                total_bytes,
                error: String::new(),
            }
        }
        Err(err) => DownloadsListPayload {
            ok: false,
            tracks: Vec::new(),
            total_bytes: 0,
            error: err,
        },
    };
    to_jstring(&mut env, payload)
}

#[no_mangle]
pub extern "system" fn Java_com_qishui_watch_bridge_NativeBridge_nativeDownloadTrack<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    track_json: JString<'local>,
) -> jstring {
    let raw = read_jstring(&mut env, &track_json);
    let input: DownloadTrackInput = match serde_json::from_str(&raw) {
        Ok(v) => v,
        Err(e) => {
            return to_jstring(
                &mut env,
                DownloadOnePayload {
                    ok: false,
                    track: None,
                    error: format!("解析下载曲目信息失败: {e}"),
                },
            );
        }
    };
    let payload = match state::get_engine() {
        Ok(engine) => match download_track(engine, input) {
            Ok(meta) => DownloadOnePayload {
                ok: true,
                track: Some(meta),
                error: String::new(),
            },
            Err(err) => DownloadOnePayload {
                ok: false,
                track: None,
                error: err,
            },
        },
        Err(err) => DownloadOnePayload {
            ok: false,
            track: None,
            error: err,
        },
    };
    to_jstring(&mut env, payload)
}

#[no_mangle]
pub extern "system" fn Java_com_qishui_watch_bridge_NativeBridge_nativeDeleteDownload<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    track_id: JString<'local>,
) -> jstring {
    let tid = read_jstring(&mut env, &track_id);
    let payload = match state::get_engine() {
        Ok(engine) => match delete_download(engine, &tid) {
            Ok(()) => SimpleResult {
                ok: true,
                error: String::new(),
            },
            Err(err) => SimpleResult {
                ok: false,
                error: err,
            },
        },
        Err(err) => SimpleResult {
            ok: false,
            error: err,
        },
    };
    to_jstring(&mut env, payload)
}

#[no_mangle]
pub extern "system" fn Java_com_qishui_watch_bridge_NativeBridge_nativeStartProxyUrl<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    cache_key: JString<'local>,
    url: JString<'local>,
    headers_json: JString<'local>,
    ext: JString<'local>,
) -> jstring {
    let raw_key = read_jstring(&mut env, &cache_key);
    let url_str = read_jstring(&mut env, &url);
    let headers_raw = read_jstring(&mut env, &headers_json);
    let ext_raw = read_jstring(&mut env, &ext);

    let safe_key = sanitize_token(&raw_key);
    if safe_key.is_empty() || !url_str.trim().starts_with("http") {
        return to_jstring(
            &mut env,
            ProxyUrlPayload {
                ok: false,
                play_uri: String::new(),
                from_cache: false,
                detected_ext: String::new(),
                error: String::from("代理参数或音频地址无效"),
            },
        );
    }

    let safe_ext = sanitize_ext(&ext_raw);
    let headers_map: HashMap<String, String> = if headers_raw.trim().is_empty() {
        HashMap::new()
    } else {
        serde_json::from_str(&headers_raw).unwrap_or_default()
    };
    let headers_vec: Vec<(String, String)> = headers_map.into_iter().collect();

    let payload = match state::get_engine() {
        Ok(engine) => {
            state::trim_audio_cache_if_needed(&engine.audio_cache_dir, &safe_key);
            match start_or_reuse_direct_proxy(
                safe_key,
                safe_ext,
                engine.audio_cache_dir.clone(),
                url_str.trim().to_string(),
                headers_vec,
            ) {
                Ok((play_uri, from_cache, detected_ext)) => ProxyUrlPayload {
                    ok: true,
                    play_uri,
                    from_cache,
                    detected_ext,
                    error: String::new(),
                },
                Err(err) => ProxyUrlPayload {
                    ok: false,
                    play_uri: String::new(),
                    from_cache: false,
                    detected_ext: String::new(),
                    error: err,
                },
            }
        }
        Err(err) => ProxyUrlPayload {
            ok: false,
            play_uri: String::new(),
            from_cache: false,
            detected_ext: String::new(),
            error: err,
        },
    };
    to_jstring(&mut env, payload)
}

#[no_mangle]
pub extern "system" fn Java_com_qishui_watch_bridge_NativeBridge_nativeDownloadDirectTrack<
    'local,
>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    payload_json: JString<'local>,
) -> jstring {
    let raw = read_jstring(&mut env, &payload_json);
    let input: DirectDownloadInput = match serde_json::from_str(&raw) {
        Ok(v) => v,
        Err(e) => {
            return to_jstring(
                &mut env,
                DownloadOnePayload {
                    ok: false,
                    track: None,
                    error: format!("解析外部下载任务失败: {e}"),
                },
            );
        }
    };
    let payload = match state::get_engine() {
        Ok(engine) => match download_direct_track(engine, input) {
            Ok(meta) => DownloadOnePayload {
                ok: true,
                track: Some(meta),
                error: String::new(),
            },
            Err(err) => DownloadOnePayload {
                ok: false,
                track: None,
                error: err,
            },
        },
        Err(err) => DownloadOnePayload {
            ok: false,
            track: None,
            error: err,
        },
    };
    to_jstring(&mut env, payload)
}

#[no_mangle]
pub extern "system" fn Java_com_qishui_watch_bridge_NativeBridge_nativeParseLyricsText<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    raw_text: JString<'local>,
) -> jstring {
    let text = read_jstring(&mut env, &raw_text);
    let lines = parse_raw_or_lrc_lyrics(&text);
    to_jstring(
        &mut env,
        LyricsPayload {
            ok: true,
            track_id: String::new(),
            lines,
            error: String::new(),
        },
    )
}

#[no_mangle]
pub extern "system" fn Java_com_qishui_watch_bridge_NativeBridge_nativeInvalidateTrackCache<
    'local,
>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    prefix: JString<'local>,
) -> jstring {
    let p = read_jstring(&mut env, &prefix);
    let payload = match state::get_engine() {
        Ok(engine) => {
            invalidate_cache_prefix(&engine.audio_cache_dir, &p);
            SimpleResult {
                ok: true,
                error: String::new(),
            }
        }
        Err(err) => SimpleResult {
            ok: false,
            error: err,
        },
    };
    to_jstring(&mut env, payload)
}
