use std::collections::HashMap;
use std::fs::{self, File, OpenOptions};
use std::io::{self, Read, Seek, SeekFrom, Write};
use std::net::{TcpListener, TcpStream};
use std::path::{Path, PathBuf};
use std::sync::{Arc, Condvar, Mutex, OnceLock};
use std::thread;
use std::time::Duration;

use libresoda::soda::crypto::decrypt_stream_with_auth;
use libresoda::soda::quality::is_lossless;
use libresoda::soda::DownloadInfo;
use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct CachedTrackMeta {
    pub file_name: String,
    pub format: String,
    pub quality: String,
    pub bitrate: i64,
    pub duration_sec: f64,
    pub size: i64,
    pub is_preview: bool,
    pub is_lossless: bool,
    pub note: String,
}

struct DownloadProgress {
    bytes_written: u64,
    finished: bool,
    error: Option<String>,
    final_len: u64,
}

pub struct StreamSession {
    pub temp_path: PathBuf,
    pub final_path: PathBuf,
    pub meta_path: PathBuf,
    pub mime_type: String,
    pub expected_len: Option<u64>,
    state: Mutex<DownloadProgress>,
    condvar: Condvar,
}

impl StreamSession {
    fn new(
        temp_path: PathBuf,
        final_path: PathBuf,
        meta_path: PathBuf,
        mime_type: String,
        expected_len: Option<u64>,
    ) -> Self {
        Self {
            temp_path,
            final_path,
            meta_path,
            mime_type,
            expected_len,
            state: Mutex::new(DownloadProgress {
                bytes_written: 0,
                finished: false,
                error: None,
                final_len: 0,
            }),
            condvar: Condvar::new(),
        }
    }

    fn notify_bytes(&self, total_written: u64) {
        if let Ok(mut guard) = self.state.lock() {
            guard.bytes_written = total_written;
            self.condvar.notify_all();
        }
    }

    fn mark_finished(&self, final_len: u64) {
        if let Ok(mut guard) = self.state.lock() {
            guard.bytes_written = final_len;
            guard.final_len = final_len;
            guard.finished = true;
            self.condvar.notify_all();
        }
    }

    fn mark_error(&self, err: String) {
        if let Ok(mut guard) = self.state.lock() {
            guard.error = Some(err);
            guard.finished = true;
            self.condvar.notify_all();
        }
    }
}

struct ProgressFileWriter {
    file: File,
    session: Arc<StreamSession>,
    written: u64,
    unflushed: u64,
}

impl Write for ProgressFileWriter {
    fn write(&mut self, buf: &[u8]) -> io::Result<usize> {
        let n = self.file.write(buf)?;
        self.written = self.written.saturating_add(n as u64);
        self.unflushed = self.unflushed.saturating_add(n as u64);
        let threshold = if self.written < 32_768 { 4_096 } else { 16_384 };
        if self.unflushed >= threshold {
            let _ = self.file.flush();
            self.unflushed = 0;
            self.session.notify_bytes(self.written);
        }
        Ok(n)
    }

    fn flush(&mut self) -> io::Result<()> {
        self.file.flush()?;
        self.unflushed = 0;
        self.session.notify_bytes(self.written);
        Ok(())
    }
}

pub struct StreamServer {
    pub port: u16,
    sessions: Arc<Mutex<HashMap<String, Arc<StreamSession>>>>,
}

static SERVER: OnceLock<StreamServer> = OnceLock::new();

pub fn get_or_start_server() -> Result<&'static StreamServer, String> {
    if let Some(existing) = SERVER.get() {
        return Ok(existing);
    }
    let listener = TcpListener::bind("127.0.0.1:0")
        .map_err(|e| format!("启动本地流式解密端口失败: {e}"))?;
    let port = listener
        .local_addr()
        .map_err(|e| format!("获取本地端口失败: {e}"))?
        .port();
    let sessions: Arc<Mutex<HashMap<String, Arc<StreamSession>>>> =
        Arc::new(Mutex::new(HashMap::new()));
    let sessions_bg = Arc::clone(&sessions);
    thread::spawn(move || {
        for incoming in listener.incoming() {
            if let Ok(stream) = incoming {
                let sessions_ref = Arc::clone(&sessions_bg);
                thread::spawn(move || {
                    handle_http_client(stream, sessions_ref);
                });
            }
        }
    });
    let _ = SERVER.set(StreamServer { port, sessions });
    SERVER
        .get()
        .ok_or_else(|| String::from("本地流式代理初始化失败"))
}

pub fn mime_for_ext(ext: &str) -> &'static str {
    match ext {
        "flac" => "audio/flac",
        "mp3" => "audio/mpeg",
        "ogg" => "audio/ogg",
        "wav" => "audio/wav",
        "aac" => "audio/aac",
        _ => "audio/mp4",
    }
}

pub fn invalidate_cache_prefix(cache_dir: &Path, prefix: &str) {
    let clean: String = prefix
        .chars()
        .filter(|c| c.is_ascii_alphanumeric() || *c == '_' || *c == '-')
        .collect();
    if clean.is_empty() {
        return;
    }
    if let Some(server) = SERVER.get() {
        if let Ok(mut map) = server.sessions.lock() {
            map.retain(|k, _| !k.starts_with(&clean));
        }
    }
    if let Ok(entries) = fs::read_dir(cache_dir) {
        for entry in entries.flatten() {
            let name = entry.file_name().to_string_lossy().to_string();
            if name.starts_with(&clean) {
                let _ = fs::remove_file(entry.path());
            }
        }
    }
}

fn is_obvious_text_error_payload(head: &[u8]) -> bool {
    if head.is_empty() {
        return true;
    }
    let mut start = 0usize;
    while start < head.len() && matches!(head[start], b' ' | b'\t' | b'\r' | b'\n') {
        start += 1;
    }
    if start >= head.len() {
        return true;
    }
    let trimmed = &head[start..];
    if trimmed.starts_with(b"{") || trimmed.starts_with(b"[") {
        return true;
    }
    let prefix_len = trimmed.len().min(32);
    let lower = String::from_utf8_lossy(&trimmed[..prefix_len]).to_ascii_lowercase();
    if lower.starts_with("<!doc")
        || lower.starts_with("<html")
        || lower.starts_with("<?xml")
        || lower.starts_with("<head")
        || lower.starts_with("<body")
        || lower.starts_with("error")
        || lower.starts_with("forbidden")
        || lower.starts_with("not found")
        || lower.starts_with("403 ")
        || lower.starts_with("404 ")
        || lower.starts_with("access denied")
    {
        return true;
    }
    false
}

fn sniff_audio_ext_from_head(head: &[u8]) -> Option<&'static str> {
    if head.len() < 4 {
        return None;
    }
    if &head[0..4] == b"fLaC" {
        return Some("flac");
    }
    if head.len() >= 8 && &head[4..8] == b"ftyp" {
        return Some("m4a");
    }
    if &head[0..4] == b"OggS" {
        return Some("ogg");
    }
    if head.len() >= 12 && &head[0..4] == b"RIFF" && &head[8..12] == b"WAVE" {
        return Some("wav");
    }
    if &head[0..3] == b"ID3" {
        return Some("mp3");
    }
    let scan_limit = head.len().saturating_sub(2).min(64);
    for i in 0..scan_limit {
        let b0 = head[i];
        let b1 = head[i + 1];
        if b0 == 0xFF && (b1 & 0xE0) == 0xE0 {
            if (b1 & 0xF6) == 0xF0 {
                return Some("aac");
            }
            if (b1 & 0x06) != 0x00 {
                return Some("mp3");
            }
        }
    }
    None
}

fn validate_cached_audio_file(path: &Path) -> Option<String> {
    let meta = fs::metadata(path).ok()?;
    if meta.len() < 8192 {
        return None;
    }
    let mut file = File::open(path).ok()?;
    let mut head = [0u8; 64];
    let n = file.read(&mut head).ok()?;
    if n < 16 || is_obvious_text_error_payload(&head[..n]) {
        return None;
    }
    sniff_audio_ext_from_head(&head[..n]).map(|s| s.to_string())
}

fn ext_from_content_type(ct: &str) -> Option<&'static str> {
    let lower = ct.to_ascii_lowercase();
    if lower.contains("flac") {
        Some("flac")
    } else if lower.contains("mp4") || lower.contains("m4a") {
        Some("m4a")
    } else if lower.contains("mpeg") || lower.contains("mp3") {
        Some("mp3")
    } else if lower.contains("aac") {
        Some("aac")
    } else if lower.contains("ogg") || lower.contains("opus") {
        Some("ogg")
    } else if lower.contains("wav") {
        Some("wav")
    } else {
        None
    }
}

fn is_text_content_type(ct: &str) -> bool {
    let lower = ct.to_ascii_lowercase();
    lower.contains("text/html")
        || lower.contains("application/json")
        || lower.contains("text/plain")
        || lower.contains("application/xml")
        || lower.contains("text/xml")
}

pub fn start_or_reuse_stream(
    cache_key: String,
    ext: String,
    cache_dir: PathBuf,
    info: DownloadInfo,
) -> Result<String, String> {
    let server = get_or_start_server()?;
    let final_name = format!("{cache_key}.{ext}");
    let final_path = cache_dir.join(&final_name);
    let temp_path = cache_dir.join(format!("{cache_key}.stream.part"));
    let meta_path = cache_dir.join(format!("{cache_key}.meta.json"));
    let mime = mime_for_ext(&ext).to_string();
    let expected_len = if info.size > 0 {
        Some(info.size as u64)
    } else {
        None
    };

    let existing = server
        .sessions
        .lock()
        .ok()
        .and_then(|map| map.get(&cache_key).cloned());
    let need_new = match existing {
        Some(ref sess) => sess
            .state
            .lock()
            .map(|st| st.error.is_some())
            .unwrap_or(true),
        None => true,
    };

    if need_new {
        let session = Arc::new(StreamSession::new(
            temp_path,
            final_path,
            meta_path,
            mime,
            expected_len,
        ));
        if let Ok(mut map) = server.sessions.lock() {
            if map.len() >= 8 {
                map.retain(|_, v| v.state.lock().map(|s| !s.finished).unwrap_or(false));
            }
            map.insert(cache_key.clone(), Arc::clone(&session));
        }
        let ext_clone = ext.clone();
        let final_name_clone = final_name;
        thread::spawn(move || {
            run_progressive_download(session, info, ext_clone, final_name_clone);
        });
    }

    Ok(format!(
        "http://127.0.0.1:{}/stream/{}.{}",
        server.port, cache_key, ext
    ))
}

fn call_direct_upstream(
    agent: &ureq::Agent,
    url: &str,
    headers: &[(String, String)],
    include_referer: bool,
) -> Result<ureq::Response, ureq::Error> {
    let mut req = agent.get(url);
    let mut has_ua = false;
    for (k, v) in headers {
        let key = k.trim();
        let val = v.trim();
        if key.is_empty() || val.is_empty() {
            continue;
        }
        if !include_referer && key.eq_ignore_ascii_case("referer") {
            continue;
        }
        if key.eq_ignore_ascii_case("user-agent") {
            has_ua = true;
        }
        req = req.set(key, val);
    }
    if !has_ua {
        req = req.set(
            "User-Agent",
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36",
        );
    }
    req = req.set("Accept", "*/*");
    req.call()
}

/// v8.2.1 极速首包验流通用直链代理：
/// - 建连超时收紧为 3.5s、首包读超时收紧为 4.5s，遇死源/Cloudflare 522 秒级快速失败；
/// - 仅在 HTTP 403 时补 Referer 重试，5xx/超时绝不重复等待；
/// - 首包魔数校验 + 透传 Content-Length 与正确 Content-Type。
pub fn start_or_reuse_direct_proxy(
    cache_key: String,
    hint_ext: String,
    cache_dir: PathBuf,
    url: String,
    headers: Vec<(String, String)>,
) -> Result<(String, bool, String), String> {
    let _ = fs::create_dir_all(&cache_dir);

    for candidate_ext in [hint_ext.as_str(), "flac", "m4a", "mp3", "aac", "ogg", "wav"] {
        let p = cache_dir.join(format!("{cache_key}.{candidate_ext}"));
        if p.is_file() {
            if let Some(real_ext) = validate_cached_audio_file(&p) {
                return Ok((format!("file://{}", p.to_string_lossy()), true, real_ext));
            } else {
                let _ = fs::remove_file(&p);
                let _ = fs::remove_file(cache_dir.join(format!("{cache_key}.meta.json")));
            }
        }
    }

    let server = get_or_start_server()?;

    // v8.2.1 极速验流超时：建连 3.5s，首包读取 4.5s（彻底消除 Cloudflare 522 挂起十几秒的问题）
    let agent = ureq::AgentBuilder::new()
        .timeout_connect(Duration::from_millis(3500))
        .timeout_read(Duration::from_millis(4500))
        .build();

    let has_referer_header = headers
        .iter()
        .any(|(k, v)| k.trim().eq_ignore_ascii_case("referer") && !v.trim().is_empty());

    let first_attempt = call_direct_upstream(&agent, &url, &headers, false);
    let resp = match first_attempt {
        Ok(r) => r,
        Err(ureq::Error::Status(403, _)) if has_referer_header => {
            match call_direct_upstream(&agent, &url, &headers, true) {
                Ok(r2) => r2,
                Err(ureq::Error::Status(code, _)) => {
                    return Err(format!("音源链接拒访 (HTTP {code})"));
                }
                Err(e2) => return Err(format!("音源连接超时或失败: {e2}")),
            }
        }
        Err(ureq::Error::Status(code, _)) => {
            return Err(format!("音源链接异常 (HTTP {code})"));
        }
        Err(e) => return Err(format!("音源连接超时或失败: {e}")),
    };

    let status = resp.status();
    if status != 200 && status != 206 {
        return Err(format!("音源返回异常状态 (HTTP {status})"));
    }

    let content_type = resp.header("content-type").unwrap_or("").to_string();
    if is_text_content_type(&content_type) {
        return Err(format!("音源返回非音频文本 ({content_type})"));
    }

    let expected_len = resp
        .header("content-length")
        .and_then(|v| v.trim().parse::<u64>().ok())
        .filter(|&n| n >= 2048);

    let mut reader = resp.into_reader();
    let mut head_buf = Vec::with_capacity(4096);
    let mut chunk = [0u8; 1024];
    while head_buf.len() < 4096 {
        match reader.read(&mut chunk) {
            Ok(0) => break,
            Ok(n) => head_buf.extend_from_slice(&chunk[..n]),
            Err(e) => {
                if head_buf.is_empty() {
                    return Err(format!("读取音频首包超时: {e}"));
                }
                break;
            }
        }
    }

    if head_buf.len() < 64 {
        return Err(String::from("音源返回的音频数据过短或为空"));
    }
    if is_obvious_text_error_payload(&head_buf) {
        return Err(String::from("音源返回了限流/报错页面（非有效音频）"));
    }

    let sniffed_ext = sniff_audio_ext_from_head(&head_buf);
    let ct_ext = ext_from_content_type(&content_type);
    if sniffed_ext.is_none() && ct_ext.is_none() {
        if !content_type.to_ascii_lowercase().starts_with("audio/") {
            return Err(String::from("音源返回的不是可识别的音频流"));
        }
    }

    let real_ext = sniffed_ext
        .or(ct_ext)
        .unwrap_or_else(|| match hint_ext.as_str() {
            "flac" | "m4a" | "mp3" | "aac" | "ogg" | "wav" => hint_ext.as_str(),
            _ => "mp3",
        })
        .to_string();

    let final_name = format!("{cache_key}.{real_ext}");
    let final_path = cache_dir.join(&final_name);
    let temp_path = cache_dir.join(format!("{cache_key}.stream.part"));
    let meta_path = cache_dir.join(format!("{cache_key}.meta.json"));
    let mime = mime_for_ext(&real_ext).to_string();

    let _ = fs::remove_file(&temp_path);
    let mut file = OpenOptions::new()
        .create(true)
        .write(true)
        .truncate(true)
        .open(&temp_path)
        .map_err(|e| format!("创建本地代理缓存失败: {e}"))?;
    file.write_all(&head_buf)
        .map_err(|e| format!("写入音频首包失败: {e}"))?;
    let _ = file.flush();

    let session = Arc::new(StreamSession::new(
        temp_path,
        final_path,
        meta_path,
        mime,
        expected_len,
    ));
    session.notify_bytes(head_buf.len() as u64);

    if let Ok(mut map) = server.sessions.lock() {
        if map.len() >= 8 {
            map.retain(|_, v| v.state.lock().map(|s| !s.finished).unwrap_or(false));
        }
        map.insert(cache_key.clone(), Arc::clone(&session));
    }

    let initial_written = head_buf.len() as u64;
    let ext_clone = real_ext.clone();
    let final_name_clone = final_name;
    thread::spawn(move || {
        continue_direct_proxy_download(
            session,
            reader,
            file,
            initial_written,
            ext_clone,
            final_name_clone,
        );
    });

    Ok((
        format!(
            "http://127.0.0.1:{}/stream/{}.{}",
            server.port, cache_key, real_ext
        ),
        false,
        real_ext,
    ))
}

fn continue_direct_proxy_download(
    session: Arc<StreamSession>,
    mut reader: Box<dyn Read + Send + Sync>,
    file: File,
    initial_written: u64,
    ext: String,
    final_name: String,
) {
    let mut writer = ProgressFileWriter {
        file,
        session: Arc::clone(&session),
        written: initial_written,
        unflushed: 0,
    };

    let transfer_res = io::copy(&mut reader, &mut writer)
        .map(|_| ())
        .map_err(|e| format!("读取外部音频流中断: {e}"));
    let _ = writer.flush();
    let total_written = writer.written;
    drop(writer);

    if let Err(err) = transfer_res {
        let _ = fs::remove_file(&session.temp_path);
        session.mark_error(err);
        return;
    }
    if total_written < 4096 {
        let _ = fs::remove_file(&session.temp_path);
        session.mark_error(String::from("外部音频数据不完整"));
        return;
    }

    let _ = fs::remove_file(&session.final_path);
    let moved = fs::rename(&session.temp_path, &session.final_path).or_else(|_| {
        fs::copy(&session.temp_path, &session.final_path).map(|_| {
            let _ = fs::remove_file(&session.temp_path);
        })
    });
    if let Err(e) = moved {
        let _ = fs::remove_file(&session.temp_path);
        session.mark_error(format!("落盘缓存音频失败: {e}"));
        return;
    }

    let final_size = fs::metadata(&session.final_path)
        .map(|m| m.len())
        .unwrap_or(total_written);
    let meta = CachedTrackMeta {
        file_name: final_name,
        format: ext.clone(),
        quality: String::from("lx"),
        bitrate: 0,
        duration_sec: 0.0,
        size: final_size as i64,
        is_preview: false,
        is_lossless: ext == "flac" || ext == "wav",
        note: String::from("自定义音源缓存"),
    };
    if let Ok(meta_json) = serde_json::to_string(&meta) {
        let _ = fs::write(&session.meta_path, meta_json);
    }
    session.mark_finished(final_size);
}

fn run_progressive_download(
    session: Arc<StreamSession>,
    info: DownloadInfo,
    ext: String,
    final_name: String,
) {
    let _ = fs::remove_file(&session.temp_path);
    let file = match OpenOptions::new()
        .create(true)
        .write(true)
        .truncate(true)
        .open(&session.temp_path)
    {
        Ok(f) => f,
        Err(e) => {
            session.mark_error(format!("创建临时音频文件失败: {e}"));
            return;
        }
    };

    let agent = ureq::AgentBuilder::new()
        .timeout_connect(Duration::from_secs(6))
        .timeout_read(Duration::from_secs(20))
        .build();
    let resp = match agent
        .get(&info.url)
        .set("User-Agent", "Mozilla/5.0 (Linux; Android 14; WearOS)")
        .call()
    {
        Ok(r) => r,
        Err(e) => {
            let _ = fs::remove_file(&session.temp_path);
            session.mark_error(format!("拉取音频流失败: {e}"));
            return;
        }
    };

    let mut reader = resp.into_reader();
    let mut writer = ProgressFileWriter {
        file,
        session: Arc::clone(&session),
        written: 0,
        unflushed: 0,
    };

    let transfer_res: Result<(), String> = if info.play_auth.trim().is_empty() {
        io::copy(&mut reader, &mut writer)
            .map(|_| ())
            .map_err(|e| format!("读取明文音频流失败: {e}"))
    } else {
        decrypt_stream_with_auth(&mut reader, &info.play_auth, &mut writer)
            .map_err(|e| format!("本地流式解密失败: {e}"))
    };
    let _ = writer.flush();
    let total_written = writer.written;
    drop(writer);

    if let Err(err) = transfer_res {
        let _ = fs::remove_file(&session.temp_path);
        session.mark_error(err);
        return;
    }
    if total_written < 2048 {
        let _ = fs::remove_file(&session.temp_path);
        session.mark_error(String::from("音频数据过短或为空"));
        return;
    }

    let _ = fs::remove_file(&session.final_path);
    let moved = fs::rename(&session.temp_path, &session.final_path).or_else(|_| {
        fs::copy(&session.temp_path, &session.final_path).map(|_| {
            let _ = fs::remove_file(&session.temp_path);
        })
    });
    if let Err(e) = moved {
        let _ = fs::remove_file(&session.temp_path);
        session.mark_error(format!("落盘解密音频失败: {e}"));
        return;
    }

    let final_size = fs::metadata(&session.final_path)
        .map(|m| m.len())
        .unwrap_or(total_written);
    let lossless = is_lossless(&info);
    let note_text = if !info.note.trim().is_empty() {
        info.note.clone()
    } else if info.is_preview {
        String::from("当前为试听片段（签名波动或需会员权限）")
    } else {
        String::new()
    };

    let meta = CachedTrackMeta {
        file_name: final_name,
        format: ext,
        quality: info.quality.clone(),
        bitrate: info.bitrate,
        duration_sec: info.duration,
        size: final_size as i64,
        is_preview: info.is_preview,
        is_lossless: lossless,
        note: note_text,
    };
    if let Ok(meta_json) = serde_json::to_string(&meta) {
        let _ = fs::write(&session.meta_path, meta_json);
    }
    session.mark_finished(final_size);
}

fn handle_http_client(
    mut stream: TcpStream,
    sessions: Arc<Mutex<HashMap<String, Arc<StreamSession>>>>,
) {
    let _ = stream.set_read_timeout(Some(Duration::from_secs(5)));
    let _ = stream.set_write_timeout(Some(Duration::from_secs(15)));

    let mut req_buf = [0u8; 2048];
    let n = match stream.read(&mut req_buf) {
        Ok(n) if n > 0 => n,
        _ => return,
    };
    let req_text = String::from_utf8_lossy(&req_buf[..n]);
    let first_line = req_text.lines().next().unwrap_or_default();
    let mut parts = first_line.split_whitespace();
    let method = parts.next().unwrap_or_default();
    let path = parts.next().unwrap_or_default();
    if method != "GET" && method != "HEAD" {
        let _ = stream.write_all(b"HTTP/1.1 405 Method Not Allowed\r\nConnection: close\r\n\r\n");
        return;
    }

    let raw_key = path.strip_prefix("/stream/").unwrap_or_default();
    let cache_key = raw_key
        .split('?')
        .next()
        .unwrap_or_default()
        .rsplit_once('.')
        .map(|(k, _)| k)
        .unwrap_or(raw_key);

    let session = sessions
        .lock()
        .ok()
        .and_then(|map| map.get(cache_key).cloned());
    let Some(session) = session else {
        let _ = stream.write_all(b"HTTP/1.1 404 Not Found\r\nConnection: close\r\n\r\n");
        return;
    };

    let range_header = req_text
        .lines()
        .find(|l| l.to_ascii_lowercase().starts_with("range:"))
        .and_then(|l| l.split_once(':').map(|(_, v)| v.trim().to_string()));

    let (already_finished, final_len, init_err) = {
        let mut guard = match session.state.lock() {
            Ok(g) => g,
            Err(_) => return,
        };
        let mut waited_loops = 0u32;
        while guard.bytes_written == 0 && !guard.finished && waited_loops < 80 {
            match session.condvar.wait_timeout(guard, Duration::from_millis(200)) {
                Ok((g, _)) => guard = g,
                Err(_) => return,
            }
            waited_loops += 1;
        }
        (guard.finished, guard.final_len, guard.error.clone())
    };

    if init_err.is_some() {
        let _ = stream.write_all(b"HTTP/1.1 502 Bad Gateway\r\nConnection: close\r\n\r\n");
        return;
    }

    if already_finished && final_len > 0 && session.final_path.is_file() {
        let Ok(mut file) = File::open(&session.final_path) else {
            let _ = stream.write_all(b"HTTP/1.1 404 Not Found\r\nConnection: close\r\n\r\n");
            return;
        };
        let (start, end, is_partial) = parse_byte_range(range_header.as_deref(), final_len);
        let content_len = end.saturating_sub(start).saturating_add(1);
        let header = if is_partial {
            format!(
                "HTTP/1.1 206 Partial Content\r\nContent-Type: {}\r\nAccept-Ranges: bytes\r\nContent-Range: bytes {}-{}/{}\r\nContent-Length: {}\r\nConnection: close\r\n\r\n",
                session.mime_type, start, end, final_len, content_len
            )
        } else {
            format!(
                "HTTP/1.1 200 OK\r\nContent-Type: {}\r\nAccept-Ranges: bytes\r\nContent-Length: {}\r\nConnection: close\r\n\r\n",
                session.mime_type, final_len
            )
        };
        if stream.write_all(header.as_bytes()).is_err() {
            return;
        }
        if method == "HEAD" {
            return;
        }
        if file.seek(SeekFrom::Start(start)).is_err() {
            return;
        }
        let mut remaining = content_len;
        let mut buf = [0u8; 32_768];
        while remaining > 0 {
            let to_read = remaining.min(buf.len() as u64) as usize;
            match file.read(&mut buf[..to_read]) {
                Ok(0) => break,
                Ok(read_n) => {
                    if stream.write_all(&buf[..read_n]).is_err() {
                        break;
                    }
                    remaining = remaining.saturating_sub(read_n as u64);
                }
                Err(_) => break,
            }
        }
        return;
    }

    let (mut pos, end_opt, header) = if let Some(total_len) = session.expected_len {
        let (start, end, is_partial) = parse_byte_range(range_header.as_deref(), total_len);
        let content_len = end.saturating_sub(start).saturating_add(1);
        let hdr = if is_partial {
            format!(
                "HTTP/1.1 206 Partial Content\r\nContent-Type: {}\r\nAccept-Ranges: bytes\r\nContent-Range: bytes {}-{}/{}\r\nContent-Length: {}\r\nConnection: close\r\n\r\n",
                session.mime_type, start, end, total_len, content_len
            )
        } else {
            format!(
                "HTTP/1.1 200 OK\r\nContent-Type: {}\r\nAccept-Ranges: bytes\r\nContent-Length: {}\r\nConnection: close\r\n\r\n",
                session.mime_type, total_len
            )
        };
        (start, Some(end), hdr)
    } else {
        (
            0u64,
            None,
            format!(
                "HTTP/1.1 200 OK\r\nContent-Type: {}\r\nConnection: close\r\n\r\n",
                session.mime_type
            ),
        )
    };

    if stream.write_all(header.as_bytes()).is_err() {
        return;
    }
    if method == "HEAD" {
        return;
    }

    let mut file = match File::open(&session.temp_path).or_else(|_| File::open(&session.final_path))
    {
        Ok(f) => f,
        Err(_) => return,
    };

    let mut buf = [0u8; 32_768];
    loop {
        if let Some(end_byte) = end_opt {
            if pos > end_byte {
                break;
            }
        }
        let (avail, finished, has_err) = {
            let mut guard = match session.state.lock() {
                Ok(g) => g,
                Err(_) => return,
            };
            while pos >= guard.bytes_written && !guard.finished {
                match session.condvar.wait_timeout(guard, Duration::from_millis(200)) {
                    Ok((g, _)) => guard = g,
                    Err(_) => return,
                }
            }
            (guard.bytes_written, guard.finished, guard.error.is_some())
        };

        if has_err && pos >= avail {
            break;
        }
        if avail > pos {
            let mut to_read = (avail - pos).min(buf.len() as u64);
            if let Some(end_byte) = end_opt {
                let rem = end_byte.saturating_sub(pos).saturating_add(1);
                to_read = to_read.min(rem);
            }
            if to_read == 0 {
                break;
            }
            if file.seek(SeekFrom::Start(pos)).is_err() {
                if let Ok(reopened) = File::open(&session.final_path) {
                    file = reopened;
                    if file.seek(SeekFrom::Start(pos)).is_err() {
                        break;
                    }
                } else {
                    break;
                }
            }
            match file.read(&mut buf[..to_read as usize]) {
                Ok(0) => {
                    if finished {
                        break;
                    }
                }
                Ok(read_n) => {
                    if stream.write_all(&buf[..read_n]).is_err() {
                        break;
                    }
                    pos = pos.saturating_add(read_n as u64);
                }
                Err(_) => break,
            }
        } else if finished {
            break;
        }
    }
}

fn parse_byte_range(header: Option<&str>, total_len: u64) -> (u64, u64, bool) {
    let last = total_len.saturating_sub(1);
    let Some(raw) = header else {
        return (0, last, false);
    };
    let Some(spec) = raw.strip_prefix("bytes=") else {
        return (0, last, false);
    };
    let first_range = spec.split(',').next().unwrap_or_default().trim();
    let Some((s_str, e_str)) = first_range.split_once('-') else {
        return (0, last, false);
    };
    let start = s_str.trim().parse::<u64>().unwrap_or(0).min(last);
    let end = if e_str.trim().is_empty() {
        last
    } else {
        e_str.trim().parse::<u64>().unwrap_or(last).min(last)
    };
    if end < start {
        (0, last, false)
    } else {
        (start, end, true)
    }
}
