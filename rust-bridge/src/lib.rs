use jni::objects::{JClass, JString};
use jni::sys::jstring;
use jni::JNIEnv;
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

#[no_mangle]
pub extern "system" fn Java_com_qishui_watch_bridge_NativeBridge_nativeHandshake<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    data_dir: JString<'local>,
) -> jstring {
    let dir_str: String = match env.get_string(&data_dir) {
        Ok(s) => s.into(),
        Err(_) => String::from("<invalid_utf8>"),
    };

    let payload = HandshakeResult {
        ok: true,
        arch: std::env::consts::ARCH,
        pointer_bits: usize::BITS as usize,
        engine_version: env!("CARGO_PKG_VERSION"),
        data_dir: dir_str,
        message: "32-bit Rust JNI 握手成功",
    };

    let json = serde_json::to_string(&payload)
        .unwrap_or_else(|_| r#"{"ok":false,"message":"JSON序列化失败"}"#.to_string());

    match env.new_string(json) {
        Ok(output) => output.into_raw(),
        Err(_) => std::ptr::null_mut(),
    }
}
