use std::collections::HashMap;
use std::fs;
use std::path::{Path, PathBuf};
use std::sync::{Arc, Mutex, OnceLock};
use std::time::UNIX_EPOCH;

use libresoda::model::Song;
use libresoda::soda::qr_login::QrDevice;
use libresoda::soda::signature::{AppCredentials, NoopSignature};
use libresoda::Soda;
use serde::{Deserialize, Serialize};

use crate::lyrics::LyricLineDto;
use crate::signer;

const SESSION_FILE: &str = "qishui_session.json";
const DEVICE_FILE: &str = "qishui_device.json";
const PREFS_FILE: &str = "qishui_prefs.json";
const LIKED_IDS_FILE: &str = "liked_ids.json";
const AUDIO_CACHE_DIR: &str = "audio_cache";
const DOWNLOADS_DIR: &str = "downloads";

pub const CURRENT_PREFS_SCHEMA: u32 = 2;
pub const MAX_AUDIO_CACHE_BYTES: u64 = 48 * 1024 * 1024;
pub const TARGET_AUDIO_CACHE_BYTES: u64 = 32 * 1024 * 1024;

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
struct PersistedSession {
    cookie: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(default)]
pub struct EnginePrefs {
    pub schema_version: u32,
    pub quality: String,
    pub signer_mode: String,
}

impl Default for EnginePrefs {
    fn default() -> Self {
        Self {
            schema_version: CURRENT_PREFS_SCHEMA,
            quality: String::from("high"),
            signer_mode: String::from("dual"),
        }
    }
}

pub struct EngineState {
    pub data_dir: PathBuf,
    pub audio_cache_dir: PathBuf,
    pub downloads_dir: PathBuf,
    pub downloads_lock: Mutex<()>,
    pub soda: Soda,
    pub prefs: Mutex<EnginePrefs>,
    pub playlist_cache: Mutex<HashMap<String, Vec<Song>>>,
    pub lyrics_cache: Mutex<Vec<(String, Vec<LyricLineDto>)>>,
}

static ENGINE: OnceLock<EngineState> = OnceLock::new();

pub fn init_engine(data_dir: &str) -> Result<&'static EngineState, String> {
    if let Some(existing) = ENGINE.get() {
        return Ok(existing);
    }

    let dir = PathBuf::from(data_dir);
    let cache_dir = dir.join(AUDIO_CACHE_DIR);
    let dl_dir = dir.join(DOWNLOADS_DIR);
    if !dir.as_os_str().is_empty() {
        let _ = fs::create_dir_all(&dir);
        let _ = fs::create_dir_all(&cache_dir);
        let _ = fs::create_dir_all(&dl_dir);
    }

    let saved_cookie = load_cookie(&dir).unwrap_or_default();
    let prefs = load_and_migrate_prefs(&dir);
    let device = load_or_create_device(&dir);

    let soda = Soda::new(saved_cookie);
    soda.enable_http_login();
    let _ = soda.set_qr_device(device.clone());
    soda.set_app_credentials(AppCredentials {
        device_id: device.device_id.clone(),
        iid: device.install_id.clone(),
        ..Default::default()
    });

    apply_prefs_to_soda(&soda, &prefs);

    let state = EngineState {
        data_dir: dir,
        audio_cache_dir: cache_dir,
        downloads_dir: dl_dir,
        downloads_lock: Mutex::new(()),
        soda,
        prefs: Mutex::new(prefs),
        playlist_cache: Mutex::new(HashMap::new()),
        lyrics_cache: Mutex::new(Vec::new()),
    };

    let _ = ENGINE.set(state);
    ENGINE
        .get()
        .ok_or_else(|| String::from("Rust 引擎初始化失败"))
}

pub fn get_engine() -> Result<&'static EngineState, String> {
    ENGINE
        .get()
        .ok_or_else(|| String::from("引擎尚未初始化，请先调用 initEngine"))
}

pub fn apply_prefs_to_soda(soda: &Soda, prefs: &EnginePrefs) {
    let quality_str = match prefs.quality.as_str() {
        "auto" => "",
        other => other,
    };
    soda.set_quality_preference(quality_str);

    match signer::build_provider(&prefs.signer_mode) {
        Some(provider) => soda.set_signature_provider(provider),
        None => soda.set_signature_provider(Arc::new(NoopSignature)),
    }
}

pub fn save_prefs(data_dir: &Path, prefs: &EnginePrefs) -> Result<(), String> {
    if data_dir.as_os_str().is_empty() {
        return Ok(());
    }
    let _ = fs::create_dir_all(data_dir);
    let path = data_dir.join(PREFS_FILE);
    let text = serde_json::to_string(prefs).map_err(|e| format!("序列化偏好失败: {e}"))?;
    fs::write(&path, text).map_err(|e| format!("写入偏好失败: {e}"))
}

fn load_and_migrate_prefs(data_dir: &Path) -> EnginePrefs {
    let path = data_dir.join(PREFS_FILE);
    if let Ok(raw) = fs::read_to_string(&path) {
        if let Ok(mut parsed) = serde_json::from_str::<EnginePrefs>(&raw) {
            if parsed.schema_version < CURRENT_PREFS_SCHEMA {
                let q = parsed.quality.trim();
                if q.is_empty() || q == "auto" {
                    parsed.quality = String::from("high");
                }
                parsed.schema_version = CURRENT_PREFS_SCHEMA;
                let _ = save_prefs(data_dir, &parsed);
            }
            return parsed;
        }
    }
    let defaults = EnginePrefs::default();
    let _ = save_prefs(data_dir, &defaults);
    defaults
}

pub fn load_local_liked_ids(data_dir: &Path) -> Vec<String> {
    let path = data_dir.join(LIKED_IDS_FILE);
    if let Ok(raw) = fs::read_to_string(&path) {
        if let Ok(list) = serde_json::from_str::<Vec<String>>(&raw) {
            return list;
        }
    }
    Vec::new()
}

pub fn save_local_liked_ids(data_dir: &Path, ids: &[String]) {
    if data_dir.as_os_str().is_empty() {
        return;
    }
    let _ = fs::create_dir_all(data_dir);
    let path = data_dir.join(LIKED_IDS_FILE);
    if let Ok(text) = serde_json::to_string(ids) {
        let _ = fs::write(&path, text);
    }
}

pub fn clear_local_liked_ids(data_dir: &Path) {
    if data_dir.as_os_str().is_empty() {
        return;
    }
    let _ = fs::remove_file(data_dir.join(LIKED_IDS_FILE));
}

pub fn save_cookie(data_dir: &Path, cookie: &str) -> Result<(), String> {
    if data_dir.as_os_str().is_empty() {
        return Ok(());
    }
    let _ = fs::create_dir_all(data_dir);
    let path = data_dir.join(SESSION_FILE);
    let payload = PersistedSession {
        cookie: cookie.to_string(),
    };
    let text = serde_json::to_string(&payload).map_err(|e| format!("序列化会话失败: {e}"))?;
    fs::write(&path, text).map_err(|e| format!("写入会话文件失败: {e}"))
}

pub fn clear_cookie(data_dir: &Path) {
    if data_dir.as_os_str().is_empty() {
        return;
    }
    let path = data_dir.join(SESSION_FILE);
    let _ = fs::remove_file(path);
}

fn load_cookie(data_dir: &Path) -> Option<String> {
    let path = data_dir.join(SESSION_FILE);
    let raw = fs::read_to_string(path).ok()?;
    let parsed: PersistedSession = serde_json::from_str(&raw).ok()?;
    let trimmed = parsed.cookie.trim().to_string();
    if trimmed.is_empty() {
        None
    } else {
        Some(trimmed)
    }
}

fn load_or_create_device(data_dir: &Path) -> QrDevice {
    let path = data_dir.join(DEVICE_FILE);
    if let Ok(raw) = fs::read_to_string(&path) {
        if let Ok(dev) = serde_json::from_str::<QrDevice>(&raw) {
            if dev.is_valid() {
                return dev;
            }
        }
    }

    let generated = QrDevice::generate();
    if !data_dir.as_os_str().is_empty() {
        let _ = fs::create_dir_all(data_dir);
        if let Ok(text) = serde_json::to_string(&generated) {
            let _ = fs::write(path, text);
        }
    }
    generated
}

pub fn audio_cache_stats(cache_dir: &Path) -> (usize, u64) {
    let mut file_count: usize = 0;
    let mut total_bytes: u64 = 0;
    if let Ok(entries) = fs::read_dir(cache_dir) {
        for entry in entries.flatten() {
            if let Ok(meta) = entry.metadata() {
                if meta.is_file() {
                    file_count += 1;
                    total_bytes = total_bytes.saturating_add(meta.len());
                }
            }
        }
    }
    (file_count, total_bytes)
}

pub fn clear_audio_cache(cache_dir: &Path) -> (usize, u64) {
    let mut removed_count: usize = 0;
    let mut freed_bytes: u64 = 0;
    if let Ok(entries) = fs::read_dir(cache_dir) {
        for entry in entries.flatten() {
            if let Ok(meta) = entry.metadata() {
                if meta.is_file() {
                    let len = meta.len();
                    if fs::remove_file(entry.path()).is_ok() {
                        removed_count += 1;
                        freed_bytes = freed_bytes.saturating_add(len);
                    }
                }
            }
        }
    }
    (removed_count, freed_bytes)
}

pub fn trim_audio_cache_if_needed(cache_dir: &Path, keep_prefix: &str) {
    let mut files: Vec<(PathBuf, u64, u64)> = Vec::new();
    let mut total_bytes: u64 = 0;

    if let Ok(entries) = fs::read_dir(cache_dir) {
        for entry in entries.flatten() {
            let path = entry.path();
            if let Ok(meta) = entry.metadata() {
                if meta.is_file() {
                    let len = meta.len();
                    total_bytes = total_bytes.saturating_add(len);
                    let mtime = meta
                        .modified()
                        .ok()
                        .and_then(|t| t.duration_since(UNIX_EPOCH).ok())
                        .map(|d| d.as_secs())
                        .unwrap_or(0);
                    files.push((path, len, mtime));
                }
            }
        }
    }

    if total_bytes <= MAX_AUDIO_CACHE_BYTES {
        return;
    }

    files.sort_by_key(|item| item.2);
    for (path, len, _) in files {
        if total_bytes <= TARGET_AUDIO_CACHE_BYTES {
            break;
        }
        let fname = path
            .file_name()
            .and_then(|n| n.to_str())
            .unwrap_or_default();
        if !keep_prefix.is_empty() && fname.starts_with(keep_prefix) {
            continue;
        }
        if fs::remove_file(&path).is_ok() {
            total_bytes = total_bytes.saturating_sub(len);
        }
    }
}
