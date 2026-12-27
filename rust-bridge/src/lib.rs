mod state;

use jni::objects::{JClass, JString};
use jni::sys::{jboolean, jint, jstring, JNI_TRUE};
use jni::JNIEnv;
use libresoda::model::{Playlist, QRLoginStatus, Song};
use libresoda::soda::playlist::fetch_playlist_detail_paged;
use libresoda::soda::user_playlist::fetch_pc_me;
use serde::Serialize;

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

fn map_track(s: &Song) -> TrackDto {
    TrackDto {
        id: s.id.clone(),
        name: s.name.clone(),
        artist: s.artist.clone(),
        album: s.album.clone(),
        duration_ms: s.duration,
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
        message: "32-bit libresoda 内核就绪",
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
        Ok(engine) => InitResult {
            ok: true,
            logged_in: !engine.soda.cookie().trim().is_empty(),
            has_device: engine.soda.qr_device().is_some(),
            arch: std::env::consts::ARCH,
            pointer_bits: usize::BITS as usize,
            engine_version: env!("CARGO_PKG_VERSION"),
            error: String::new(),
        },
        Err(err) => InitResult {
            ok: false,
            logged_in: false,
            has_device: false,
            arch: std::env::consts::ARCH,
            pointer_bits: usize::BITS as usize,
            engine_version: env!("CARGO_PKG_VERSION"),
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
            if let Ok(mut cache) = engine.playlist_cache.lock() {
                cache.clear();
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
                            // 仅缓存最近 4 个歌单，控制 32 位内存占用
                            if map.len() >= 4 && !map.contains_key(&pid) {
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
