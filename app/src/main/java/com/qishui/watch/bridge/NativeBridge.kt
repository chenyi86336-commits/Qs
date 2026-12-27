package com.qishui.watch.bridge

import org.json.JSONObject

data class HandshakeInfo(
    val ok: Boolean,
    val arch: String,
    val pointerBits: Int,
    val engineVersion: String,
    val dataDirReady: Boolean,
    val message: String,
)

object NativeBridge {
    private var loadError: String? = null

    init {
        try {
            System.loadLibrary("qishui_bridge")
        } catch (t: Throwable) {
            loadError = "${t::class.java.simpleName}: ${t.message}"
        }
    }

    @JvmStatic
    private external fun nativeHandshake(dataDir: String): String

    fun handshake(dataDir: String): HandshakeInfo {
        loadError?.let { err ->
            return HandshakeInfo(
                ok = false,
                arch = "unknown",
                pointerBits = 0,
                engineVersion = "-",
                dataDirReady = false,
                message = "SO 加载失败: $err",
            )
        }

        return try {
            val raw = nativeHandshake(dataDir)
            val json = JSONObject(raw)
            HandshakeInfo(
                ok = json.optBoolean("ok", false),
                arch = json.optString("arch", "unknown"),
                pointerBits = json.optInt("pointer_bits", 0),
                engineVersion = json.optString("engine_version", "-"),
                dataDirReady = json.optString("data_dir", "").isNotBlank(),
                message = json.optString("message", "未知状态"),
            )
        } catch (t: Throwable) {
            HandshakeInfo(
                ok = false,
                arch = "unknown",
                pointerBits = 0,
                engineVersion = "-",
                dataDirReady = false,
                message = "JNI 调用异常: ${t.message}",
            )
        }
    }
}
