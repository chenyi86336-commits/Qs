use std::collections::HashMap;
use std::fs::{self, File, OpenOptions};
use std::io::{self, Read, Seek, SeekFrom, Write};
use std::net::{TcpListener, TcpStream};
use std::path::PathBuf;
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
    state: Mutex<DownloadProgress>,
    condvar: Condvar,
}

impl StreamSession {
    fn new(temp_path: PathBuf, final_path: PathBuf, meta_path: PathBuf, mime_type: String) -> Self {
        Self {
            temp_path,
            final_path,
            meta_path,
            mime_type,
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
            temp_path, final_path, meta_path, mime,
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

/// 通用直链透传代理（专为落雪自定义源设计）：
/// 1. 穿透 Android 明文 HTTP 拦截（支持任意 http:// / https:// 音源直链）
/// 2. 透明注入自定义 Referer / User-Agent 等防盗链请求头
/// 3. 边播边写盘至 audio_cache/，同曲二次重播零延迟直读本地文件
pub fn start_or_reuse_direct_proxy(
    cache_key: String,
    ext: String,
    cache_dir: PathBuf,
    url: String,
    headers: Vec<(String, String)>,
) -> Result<(String, bool), String> {
    let _ = fs::create_dir_all(&cache_dir);
    let final_name = format!("{cache_key}.{ext}");
    let final_path = cache_dir.join(&final_name);
    if final_path.is_file()
        && fs::metadata(&final_path)
            .map(|m| m.len() > 8192)
            .unwrap_or(false)
    {
        return Ok((format!("file://{}", final_path.to_string_lossy()), true));
    }

    let server = get_or_start_server()?;
    let temp_path = cache_dir.join(format!("{cache_key}.stream.part"));
    let meta_path = cache_dir.join(format!("{cache_key}.meta.json"));
    let mime = mime_for_ext(&ext).to_string();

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
            temp_path, final_path, meta_path, mime,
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
            run_direct_proxy_download(session, url, headers, ext_clone, final_name_clone);
        });
    }

    Ok((
        format!(
            "http://127.0.0.1:{}/stream/{}.{}",
            server.port, cache_key, ext
        ),
        false,
    ))
}

fn run_direct_proxy_download(
    session: Arc<StreamSession>,
    url: String,
    headers: Vec<(String, String)>,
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
        .timeout_connect(Duration::from_secs(8))
        .timeout_read(Duration::from_secs(25))
        .build();
    let mut req = agent.get(&url);
    let mut has_ua = false;
    for (k, v) in &headers {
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

    let resp = match req.call() {
        Ok(r) => r,
        Err(e) => {
            let _ = fs::remove_file(&session.temp_path);
            session.mark_error(format!("拉取外部音频流失败: {e}"));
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

    let transfer_res = io::copy(&mut reader, &mut writer)
        .map(|_| ())
        .map_err(|e| format!("读取外部音频流失败: {e}"));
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
        session.mark_error(String::from("外部音频数据为空或过短"));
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

    let header = format!(
        "HTTP/1.1 200 OK\r\nContent-Type: {}\r\nConnection: close\r\n\r\n",
        session.mime_type
    );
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

    let mut pos: u64 = 0;
    let mut buf = [0u8; 32_768];
    loop {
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
            let to_read = (avail - pos).min(buf.len() as u64) as usize;
            if file.seek(SeekFrom::Start(pos)).is_err() {
                break;
            }
            match file.read(&mut buf[..to_read]) {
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
