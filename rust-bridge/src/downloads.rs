use std::collections::HashMap;
use std::fs::{self, OpenOptions};
use std::io::{self, Read, Write};
use std::path::{Path, PathBuf};
use std::time::{Duration, SystemTime, UNIX_EPOCH};

use libresoda::model::Song;
use libresoda::soda::crypto::decrypt_stream_with_auth;
use libresoda::soda::quality::is_lossless;
use libresoda::soda::track::fetch_web_track_v2;
use serde::{Deserialize, Serialize};

use crate::lyrics::{parse_raw_or_lrc_lyrics, LyricLineDto};
use crate::state::EngineState;

const INDEX_FILE: &str = "index.json";

#[derive(Debug, Clone, Default, Deserialize)]
#[serde(default)]
pub struct DownloadTrackInput {
    pub id: String,
    pub name: String,
    pub artist: String,
    pub album: String,
    pub duration_ms: i64,
    pub cover: String,
    pub is_vip: bool,
}

#[derive(Debug, Clone, Default, Deserialize)]
#[serde(default)]
pub struct DirectDownloadInput {
    pub id: String,
    pub name: String,
    pub artist: String,
    pub album: String,
    pub duration_ms: i64,
    pub cover: String,
    pub is_vip: bool,
    pub audio_url: String,
    pub headers: HashMap<String, String>,
    pub format: String,
    pub quality: String,
    pub bitrate: i64,
    pub is_lossless: bool,
    pub raw_lyrics: String,
    pub soda_track_id: String,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
#[serde(default)]
pub struct DownloadedTrackMeta {
    pub id: String,
    pub name: String,
    pub artist: String,
    pub album: String,
    pub duration_ms: i64,
    pub cover_url: String,
    pub cover_path: String,
    pub audio_file: String,
    pub lyrics_file: String,
    pub format: String,
    pub quality: String,
    pub bitrate: i64,
    pub size: i64,
    pub is_lossless: bool,
    pub is_preview: bool,
    pub is_vip: bool,
    pub downloaded_at: u64,
}

fn sanitize_id(raw: &str) -> String {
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

fn read_index_unlocked(dl_dir: &Path) -> Vec<DownloadedTrackMeta> {
    let path = dl_dir.join(INDEX_FILE);
    let Ok(raw) = fs::read_to_string(path) else {
        return Vec::new();
    };
    let parsed: Vec<DownloadedTrackMeta> = serde_json::from_str(&raw).unwrap_or_default();
    parsed
        .into_iter()
        .filter(|item| {
            !item.id.is_empty()
                && !item.audio_file.is_empty()
                && dl_dir.join(&item.audio_file).is_file()
        })
        .collect()
}

fn write_index_unlocked(dl_dir: &Path, items: &[DownloadedTrackMeta]) -> Result<(), String> {
    let _ = fs::create_dir_all(dl_dir);
    let path = dl_dir.join(INDEX_FILE);
    let tmp = dl_dir.join("index.json.tmp");
    let text = serde_json::to_string(items).map_err(|e| format!("序列化离线索引失败: {e}"))?;
    fs::write(&tmp, text).map_err(|e| format!("写入离线索引失败: {e}"))?;
    let _ = fs::remove_file(&path);
    fs::rename(&tmp, &path)
        .or_else(|_| {
            fs::copy(&tmp, &path).map(|_| {
                let _ = fs::remove_file(&tmp);
            })
        })
        .map_err(|e| format!("更新离线索引失败: {e}"))
}

pub fn list_downloads(engine: &EngineState) -> (Vec<DownloadedTrackMeta>, u64) {
    let _guard = engine.downloads_lock.lock();
    let list = read_index_unlocked(&engine.downloads_dir);
    let total_bytes: u64 = list
        .iter()
        .map(|item| {
            let p = engine.downloads_dir.join(&item.audio_file);
            fs::metadata(&p)
                .map(|m| m.len())
                .unwrap_or(item.size.max(0) as u64)
        })
        .sum();
    (list, total_bytes)
}

pub fn find_downloaded_track(
    engine: &EngineState,
    track_id: &str,
) -> Option<(DownloadedTrackMeta, PathBuf)> {
    let tid = track_id.trim();
    if tid.is_empty() {
        return None;
    }
    let _guard = engine.downloads_lock.lock();
    let list = read_index_unlocked(&engine.downloads_dir);
    let item = list.into_iter().find(|x| x.id == tid)?;
    let path = engine.downloads_dir.join(&item.audio_file);
    let len = fs::metadata(&path).map(|m| m.len()).unwrap_or(0);
    if len > 4096 {
        Some((item, path))
    } else {
        None
    }
}

pub fn load_downloaded_lyrics(engine: &EngineState, track_id: &str) -> Option<Vec<LyricLineDto>> {
    let safe_id = sanitize_id(track_id.trim());
    if safe_id.is_empty() {
        return None;
    }
    let path = engine.downloads_dir.join(format!("{safe_id}.lyrics.json"));
    let raw = fs::read_to_string(path).ok()?;
    let lines: Vec<LyricLineDto> = serde_json::from_str(&raw).ok()?;
    if lines.is_empty() {
        None
    } else {
        Some(lines)
    }
}

fn save_cover_file(dl_dir: &Path, safe_id: &str, raw_cover: &str) -> String {
    let cover_url = raw_cover.trim();
    if cover_url.starts_with("file://") {
        return cover_url.to_string();
    }
    if !cover_url.starts_with("http") {
        return String::new();
    }
    let secure_url = if let Some(rest) = cover_url.strip_prefix("http://") {
        format!("https://{rest}")
    } else {
        cover_url.to_string()
    };
    let cover_agent = ureq::AgentBuilder::new()
        .timeout_connect(Duration::from_secs(5))
        .timeout_read(Duration::from_secs(6))
        .build();
    if let Ok(c_resp) = cover_agent
        .get(&secure_url)
        .set("User-Agent", "Mozilla/5.0 (Android; WearOS)")
        .call()
    {
        let mut buf = Vec::new();
        let mut limited = c_resp.into_reader().take(512 * 1024);
        if limited.read_to_end(&mut buf).is_ok() && buf.len() > 256 {
            let c_path = dl_dir.join(format!("{safe_id}.cover"));
            if fs::write(&c_path, &buf).is_ok() {
                return format!("file://{}", c_path.to_string_lossy());
            }
        }
    }
    String::new()
}

pub fn download_track(
    engine: &EngineState,
    input: DownloadTrackInput,
) -> Result<DownloadedTrackMeta, String> {
    let tid = input.id.trim().to_string();
    let safe_id = sanitize_id(&tid);
    if safe_id.is_empty() {
        return Err(String::from("曲目 ID 无效"));
    }
    if let Some((existing, _)) = find_downloaded_track(engine, &tid) {
        return Ok(existing);
    }

    let _ = fs::create_dir_all(&engine.downloads_dir);
    let song = Song {
        id: tid.clone(),
        ..Default::default()
    };
    let info = engine
        .soda
        .get_download_info(&song)
        .map_err(|e| format!("获取下载地址失败: {e}"))?;

    let ext = sanitize_ext(&info.format);
    let final_audio_name = format!("{safe_id}.{ext}");
    let final_audio_path = engine.downloads_dir.join(&final_audio_name);
    let part_audio_path = engine.downloads_dir.join(format!("{safe_id}.dl.part"));
    let _ = fs::remove_file(&part_audio_path);

    let mut out_file = OpenOptions::new()
        .create(true)
        .write(true)
        .truncate(true)
        .open(&part_audio_path)
        .map_err(|e| format!("创建离线文件失败: {e}"))?;

    let agent = ureq::AgentBuilder::new()
        .timeout_connect(Duration::from_secs(8))
        .timeout_read(Duration::from_secs(45))
        .build();
    let resp = agent
        .get(&info.url)
        .set("User-Agent", "Mozilla/5.0 (Linux; Android 14; WearOS)")
        .call()
        .map_err(|e| {
            let _ = fs::remove_file(&part_audio_path);
            format!("下载音频流失败: {e}")
        })?;

    let mut reader = resp.into_reader();
    let write_res: Result<(), String> = if info.play_auth.trim().is_empty() {
        io::copy(&mut reader, &mut out_file)
            .map(|_| ())
            .map_err(|e| format!("写入离线音频失败: {e}"))
    } else {
        decrypt_stream_with_auth(&mut reader, &info.play_auth, &mut out_file)
            .map_err(|e| format!("离线解密音频失败: {e}"))
    };
    let _ = out_file.flush();
    drop(out_file);

    if let Err(err) = write_res {
        let _ = fs::remove_file(&part_audio_path);
        return Err(err);
    }
    let audio_len = fs::metadata(&part_audio_path).map(|m| m.len()).unwrap_or(0);
    if audio_len < 4096 {
        let _ = fs::remove_file(&part_audio_path);
        return Err(String::from("下载的音频内容不完整"));
    }

    let _ = fs::remove_file(&final_audio_path);
    fs::rename(&part_audio_path, &final_audio_path)
        .or_else(|_| {
            fs::copy(&part_audio_path, &final_audio_path).map(|_| {
                let _ = fs::remove_file(&part_audio_path);
            })
        })
        .map_err(|e| {
            let _ = fs::remove_file(&part_audio_path);
            format!("保存离线音频失败: {e}")
        })?;

    let mut lyrics_file = String::new();
    let raw_lrc = match fetch_web_track_v2(&engine.soda, &tid) {
        Ok(resp) if !resp.lyric.content.trim().is_empty() => Ok(resp.lyric.content),
        _ => engine.soda.get_lyrics(&song).map_err(|e| format!("{e}")),
    };
    if let Ok(raw_text) = raw_lrc {
        let parsed = parse_raw_or_lrc_lyrics(&raw_text);
        if !parsed.is_empty() {
            let lrc_name = format!("{safe_id}.lyrics.json");
            if let Ok(lrc_json) = serde_json::to_string(&parsed) {
                if fs::write(engine.downloads_dir.join(&lrc_name), lrc_json).is_ok() {
                    lyrics_file = lrc_name;
                }
            }
        }
    }

    let cover_url = input.cover.trim().to_string();
    let cover_path_str = save_cover_file(&engine.downloads_dir, &safe_id, &cover_url);
    let resolved_dur_ms = if input.duration_ms > 0 {
        input.duration_ms
    } else if info.duration > 1.0 {
        (info.duration * 1000.0) as i64
    } else {
        0
    };
    let now_sec = SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_secs())
        .unwrap_or(0);

    let meta = DownloadedTrackMeta {
        id: tid.clone(),
        name: if input.name.trim().is_empty() {
            String::from("未知曲目")
        } else {
            input.name.trim().to_string()
        },
        artist: if input.artist.trim().is_empty() {
            String::from("未知歌手")
        } else {
            input.artist.trim().to_string()
        },
        album: input.album.trim().to_string(),
        duration_ms: resolved_dur_ms,
        cover_url,
        cover_path: cover_path_str,
        audio_file: final_audio_name,
        lyrics_file,
        format: ext,
        quality: info.quality.clone(),
        bitrate: info.bitrate,
        size: audio_len as i64,
        is_lossless: is_lossless(&info),
        is_preview: info.is_preview,
        is_vip: input.is_vip,
        downloaded_at: now_sec,
    };

    {
        let _guard = engine.downloads_lock.lock();
        let mut list = read_index_unlocked(&engine.downloads_dir);
        list.retain(|x| x.id != tid);
        list.insert(0, meta.clone());
        write_index_unlocked(&engine.downloads_dir, &list)?;
    }

    Ok(meta)
}

/// 直链离线下载（用于落雪自定义源曲目 & 汽水 VIP 自动换源后的完整版离线落盘）
pub fn download_direct_track(
    engine: &EngineState,
    input: DirectDownloadInput,
) -> Result<DownloadedTrackMeta, String> {
    let tid = input.id.trim().to_string();
    let safe_id = sanitize_id(&tid);
    if safe_id.is_empty() {
        return Err(String::from("曲目 ID 无效"));
    }
    if input.audio_url.trim().is_empty() {
        return Err(String::from("音频下载链接为空"));
    }
    if let Some((existing, _)) = find_downloaded_track(engine, &tid) {
        return Ok(existing);
    }

    let _ = fs::create_dir_all(&engine.downloads_dir);
    let ext = sanitize_ext(&input.format);
    let final_audio_name = format!("{safe_id}.{ext}");
    let final_audio_path = engine.downloads_dir.join(&final_audio_name);
    let part_audio_path = engine.downloads_dir.join(format!("{safe_id}.dl.part"));
    let _ = fs::remove_file(&part_audio_path);

    let mut out_file = OpenOptions::new()
        .create(true)
        .write(true)
        .truncate(true)
        .open(&part_audio_path)
        .map_err(|e| format!("创建离线文件失败: {e}"))?;

    let agent = ureq::AgentBuilder::new()
        .timeout_connect(Duration::from_secs(10))
        .timeout_read(Duration::from_secs(50))
        .build();
    let mut req = agent.get(input.audio_url.trim());
    let mut has_ua = false;
    for (k, v) in &input.headers {
        if !k.trim().is_empty() {
            if k.eq_ignore_ascii_case("user-agent") {
                has_ua = true;
            }
            req = req.set(k.trim(), v.trim());
        }
    }
    if !has_ua {
        req = req.set("User-Agent", "Mozilla/5.0 (Linux; Android 14; WearOS)");
    }

    let resp = req.call().map_err(|e| {
        let _ = fs::remove_file(&part_audio_path);
        format!("下载外部音频流失败: {e}")
    })?;
    let mut reader = resp.into_reader();
    let write_res = io::copy(&mut reader, &mut out_file)
        .map(|_| ())
        .map_err(|e| format!("写入外部离线音频失败: {e}"));
    let _ = out_file.flush();
    drop(out_file);

    if let Err(err) = write_res {
        let _ = fs::remove_file(&part_audio_path);
        return Err(err);
    }
    let audio_len = fs::metadata(&part_audio_path).map(|m| m.len()).unwrap_or(0);
    if audio_len < 4096 {
        let _ = fs::remove_file(&part_audio_path);
        return Err(String::from("外部离线音频内容不完整"));
    }

    let _ = fs::remove_file(&final_audio_path);
    fs::rename(&part_audio_path, &final_audio_path)
        .or_else(|_| {
            fs::copy(&part_audio_path, &final_audio_path).map(|_| {
                let _ = fs::remove_file(&part_audio_path);
            })
        })
        .map_err(|e| {
            let _ = fs::remove_file(&part_audio_path);
            format!("保存离线音频失败: {e}")
        })?;

    // 优先使用传入的歌词文本；若未传且带汽水曲目 ID，则自动附带汽水官方逐字歌词
    let mut lyrics_file = String::new();
    let raw_lrc_text = if !input.raw_lyrics.trim().is_empty() {
        Some(input.raw_lyrics.clone())
    } else if !input.soda_track_id.trim().is_empty() {
        let soda_id = input.soda_track_id.trim();
        let song = Song {
            id: soda_id.to_string(),
            ..Default::default()
        };
        match fetch_web_track_v2(&engine.soda, soda_id) {
            Ok(resp) if !resp.lyric.content.trim().is_empty() => Some(resp.lyric.content),
            _ => engine.soda.get_lyrics(&song).ok(),
        }
    } else {
        None
    };

    if let Some(raw_text) = raw_lrc_text {
        let parsed = parse_raw_or_lrc_lyrics(&raw_text);
        if !parsed.is_empty() {
            let lrc_name = format!("{safe_id}.lyrics.json");
            if let Ok(lrc_json) = serde_json::to_string(&parsed) {
                if fs::write(engine.downloads_dir.join(&lrc_name), lrc_json).is_ok() {
                    lyrics_file = lrc_name;
                }
            }
        }
    }

    let cover_url = input.cover.trim().to_string();
    let cover_path_str = save_cover_file(&engine.downloads_dir, &safe_id, &cover_url);
    let now_sec = SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_secs())
        .unwrap_or(0);

    let meta = DownloadedTrackMeta {
        id: tid.clone(),
        name: if input.name.trim().is_empty() {
            String::from("未知曲目")
        } else {
            input.name.trim().to_string()
        },
        artist: if input.artist.trim().is_empty() {
            String::from("未知歌手")
        } else {
            input.artist.trim().to_string()
        },
        album: input.album.trim().to_string(),
        duration_ms: input.duration_ms.max(0),
        cover_url,
        cover_path: cover_path_str,
        audio_file: final_audio_name,
        lyrics_file,
        format: ext.clone(),
        quality: if input.quality.trim().is_empty() {
            String::from("320k")
        } else {
            input.quality.trim().to_string()
        },
        bitrate: input.bitrate.max(0),
        size: audio_len as i64,
        is_lossless: input.is_lossless || ext == "flac" || ext == "wav",
        is_preview: false,
        is_vip: input.is_vip,
        downloaded_at: now_sec,
    };

    {
        let _guard = engine.downloads_lock.lock();
        let mut list = read_index_unlocked(&engine.downloads_dir);
        list.retain(|x| x.id != tid);
        list.insert(0, meta.clone());
        write_index_unlocked(&engine.downloads_dir, &list)?;
    }

    Ok(meta)
}

pub fn delete_download(engine: &EngineState, track_id: &str) -> Result<(), String> {
    let tid = track_id.trim();
    if tid.is_empty() {
        return Ok(());
    }
    let safe_id = sanitize_id(tid);
    let _guard = engine.downloads_lock.lock();
    let mut list = read_index_unlocked(&engine.downloads_dir);
    if let Some(item) = list.iter().find(|x| x.id == tid).cloned() {
        if !item.audio_file.is_empty() {
            let _ = fs::remove_file(engine.downloads_dir.join(&item.audio_file));
        }
        if !item.lyrics_file.is_empty() {
            let _ = fs::remove_file(engine.downloads_dir.join(&item.lyrics_file));
        }
    }
    if !safe_id.is_empty() {
        let _ = fs::remove_file(engine.downloads_dir.join(format!("{safe_id}.cover")));
        let _ = fs::remove_file(engine.downloads_dir.join(format!("{safe_id}.lyrics.json")));
    }
    list.retain(|x| x.id != tid);
    write_index_unlocked(&engine.downloads_dir, &list)
}
