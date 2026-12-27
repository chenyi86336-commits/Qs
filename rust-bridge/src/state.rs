use std::collections::HashMap;
use std::fs;
use std::path::{Path, PathBuf};
use std::sync::{Mutex, OnceLock};

use libresoda::model::Song;
use libresoda::soda::qr_login::QrDevice;
use libresoda::Soda;
use serde::{Deserialize, Serialize};

const SESSION_FILE: &str = "qishui_session.json";
const DEVICE_FILE: &str = "qishui_device.json";

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
struct PersistedSession {
    cookie: String,
}

pub struct EngineState {
    pub data_dir: PathBuf,
    pub soda: Soda,
    pub playlist_cache: Mutex<HashMap<String, Vec<Song>>>,
}

static ENGINE: OnceLock<EngineState> = OnceLock::new();

pub fn init_engine(data_dir: &str) -> Result<&'static EngineState, String> {
    if let Some(existing) = ENGINE.get() {
        return Ok(existing);
    }

    let dir = PathBuf::from(data_dir);
    if !dir.as_os_str().is_empty() {
        let _ = fs::create_dir_all(&dir);
    }

    let saved_cookie = load_cookie(&dir).unwrap_or_default();
    let soda = Soda::new(saved_cookie);
    soda.enable_http_login();

    let device = load_or_create_device(&dir);
    let _ = soda.set_qr_device(device);

    let state = EngineState {
        data_dir: dir,
        soda,
        playlist_cache: Mutex::new(HashMap::new()),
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
