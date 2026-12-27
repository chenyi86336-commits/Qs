package com.qishui.watch.lx

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONObject

data class LxImportServerState(
    val running: Boolean = false,
    val url: String = "",
    val token: String = "",
    val statusMessage: String = "未启动",
    val lastImportedName: String = "",
    val importCount: Int = 0,
    val error: String = "",
)

/**
 * 手表端按需启停的局域网扫码推源服务（仅在打开扫码导入页时运行，退出即关零耗电）：
 * 手机扫码后可在简洁网页中选择本地 .js 文件、粘贴在线链接或直接粘贴脚本代码一键推送到手表。
 */
object LxImportServer {
    private val _state = MutableStateFlow(LxImportServerState())
    val state: StateFlow<LxImportServerState> = _state.asStateFlow()

    private val runningFlag = AtomicBoolean(false)
    @Volatile
    private var serverSocket: ServerSocket? = null
    @Volatile
    private var activeToken: String = ""

    fun start(): LxImportServerState {
        if (runningFlag.get() && serverSocket != null) {
            return _state.value
        }
        val ip = detectLocalIpv4()
        if (ip.isBlank()) {
            val errState = LxImportServerState(
                running = false,
                statusMessage = "未检测到手表 Wi-Fi 局域网 IP",
                error = "请先让手表连上与手机相同的 Wi-Fi，或改用「本地文件管理器」直接导入。",
            )
            _state.value = errState
            return errState
        }

        return runCatching {
            val sock = ServerSocket(0)
            val port = sock.localPort
            val token = "%06d".format(SecureRandom().nextInt(1_000_000))
            serverSocket = sock
            activeToken = token
            runningFlag.set(true)

            val url = "http://$ip:$port/?token=$token"
            val startedState = LxImportServerState(
                running = true,
                url = url,
                token = token,
                statusMessage = "等待手机扫码上传 .js 音源...",
                error = "",
            )
            _state.value = startedState

            Thread({
                while (runningFlag.get()) {
                    val client = runCatching { sock.accept() }.getOrNull() ?: break
                    Thread({ handleClient(client) }, "lx-import-client").start()
                }
            }, "lx-import-accept").start()

            startedState
        }.getOrElse { e ->
            stop()
            val errState = LxImportServerState(
                running = false,
                statusMessage = "启动局域网推源失败",
                error = e.message ?: "端口绑定失败",
            )
            _state.value = errState
            errState
        }
    }

    fun stop() {
        runningFlag.set(false)
        runCatching { serverSocket?.close() }
        serverSocket = null
        activeToken = ""
        _state.update { it.copy(running = false, statusMessage = "已停止") }
    }

    private fun handleClient(socket: Socket) {
        socket.use { sock ->
            runCatching {
                sock.soTimeout = 10_000
                val input = BufferedInputStream(sock.getInputStream())
                val headerBytes = ByteArrayOutputStream()
                var prev = 0
                var matchState = 0
                while (headerBytes.size() < 16_384) {
                    val b = input.read()
                    if (b < 0) break
                    headerBytes.write(b)
                    if (b == '\n'.code && prev == '\r'.code) {
                        matchState += 1
                        if (matchState == 2) break
                    } else if (b != '\r'.code) {
                        matchState = 0
                    }
                    prev = b
                }
                val headerText = headerBytes.toString("UTF-8")
                val lines = headerText.split("\r\n")
                val requestLine = lines.firstOrNull().orEmpty()
                val parts = requestLine.split(" ")
                val method = parts.getOrNull(0)?.uppercase().orEmpty()
                val fullPath = parts.getOrNull(1).orEmpty()

                val pathOnly = fullPath.substringBefore('?')
                val queryStr = fullPath.substringAfter('?', "")
                val reqToken = parseQueryParam(queryStr, "token")

                if (reqToken != activeToken || activeToken.isBlank()) {
                    sendResponse(sock, 403, "text/plain; charset=utf-8", "口令无效或已过期，请重新扫码")
                    return
                }

                if (method == "GET" && (pathOnly == "/" || pathOnly.isEmpty())) {
                    sendResponse(sock, 200, "text/html; charset=utf-8", buildUploadHtml(activeToken))
                    return
                }

                if (method == "POST" && pathOnly == "/import") {
                    var contentLength = 0
                    for (line in lines.drop(1)) {
                        val idx = line.indexOf(':')
                        if (idx > 0 && line.substring(0, idx).trim().equals("content-length", ignoreCase = true)) {
                            contentLength = line.substring(idx + 1).trim().toIntOrNull() ?: 0
                        }
                    }
                    if (contentLength <= 0 || contentLength > 2 * 1024 * 1024) {
                        sendJson(sock, 400, false, "上传内容为空或超过 2MB 限制")
                        return
                    }
                    val bodyBuf = ByteArray(contentLength)
                    var readTotal = 0
                    while (readTotal < contentLength) {
                        val n = input.read(bodyBuf, readTotal, contentLength - readTotal)
                        if (n <= 0) break
                        readTotal += n
                    }
                    val bodyStr = String(bodyBuf, 0, readTotal, StandardCharsets.UTF_8)
                    val reqJson = runCatching { JSONObject(bodyStr) }.getOrNull()
                    if (reqJson == null) {
                        sendJson(sock, 400, false, "请求格式错误")
                        return
                    }
                    val mode = reqJson.optString("mode", "script")
                    val nameHint = reqJson.optString("name", "uploaded.js")
                    val content = reqJson.optString("content", "")

                    _state.update { it.copy(statusMessage = "正在校验新音源...") }
                    val res = if (mode == "url") {
                        LxSourceManager.importFromUrl(content)
                    } else {
                        LxSourceManager.importFromScript(content, fileNameHint = nameHint)
                    }

                    if (res.ok) {
                        _state.update {
                            it.copy(
                                statusMessage = res.message,
                                lastImportedName = res.record?.name.orEmpty(),
                                importCount = it.importCount + 1,
                                error = "",
                            )
                        }
                        sendJson(sock, 200, true, res.message)
                    } else {
                        _state.update { it.copy(statusMessage = res.message, error = res.message) }
                        sendJson(sock, 200, false, res.message)
                    }
                    return
                }

                sendResponse(sock, 404, "text/plain; charset=utf-8", "Not Found")
            }
        }
    }

    private fun parseQueryParam(query: String, key: String): String {
        if (query.isBlank()) return ""
        for (pair in query.split("&")) {
            val idx = pair.indexOf('=')
            if (idx > 0 && pair.substring(0, idx) == key) {
                return pair.substring(idx + 1)
            }
        }
        return ""
    }

    private fun sendJson(sock: Socket, code: Int, ok: Boolean, message: String) {
        val body = JSONObject().apply {
            put("ok", ok)
            put("message", message)
        }.toString()
        sendResponse(sock, code, "application/json; charset=utf-8", body)
    }

    private fun sendResponse(sock: Socket, code: Int, contentType: String, body: String) {
        val bodyBytes = body.toByteArray(StandardCharsets.UTF_8)
        val statusText = when (code) {
            200 -> "OK"
            400 -> "Bad Request"
            403 -> "Forbidden"
            else -> "Not Found"
        }
        val header = buildString {
            append("HTTP/1.1 $code $statusText\r\n")
            append("Content-Type: $contentType\r\n")
            append("Content-Length: ${bodyBytes.size}\r\n")
            append("Connection: close\r\n\r\n")
        }.toByteArray(StandardCharsets.UTF_8)
        val out = sock.getOutputStream()
        out.write(header)
        out.write(bodyBytes)
        out.flush()
    }

    private fun detectLocalIpv4(): String {
        return runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching ""
            var fallback = ""
            while (interfaces.hasMoreElements()) {
                val iface = interfaces.nextElement()
                if (!iface.isUp || iface.isLoopback) continue
                val addrs = iface.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val host = addr.hostAddress.orEmpty()
                        if (iface.name.startsWith("wlan", ignoreCase = true)) {
                            return@runCatching host
                        }
                        if (fallback.isBlank() && (host.startsWith("192.168.") || host.startsWith("10.") || host.startsWith("172."))) {
                            fallback = host
                        }
                    }
                }
            }
            fallback
        }.getOrDefault("")
    }

    private fun buildUploadHtml(token: String): String = """<!DOCTYPE html>
<html lang="zh-CN">
<head>
<meta charset="utf-8" />
<meta name="viewport" content="width=device-width,initial-scale=1" />
<title>汽水手表 · 推送落雪音源</title>
<style>
  body { margin:0; padding:18px; background:#0b0d12; color:#eef2f7; font-family:-apple-system,BlinkMacSystemFont,sans-serif; }
  .card { background:#161a22; border:1px solid #2a3140; border-radius:16px; padding:16px; margin-bottom:14px; }
  h2 { margin:0 0 6px; font-size:18px; color:#47ffb8; }
  p { margin:0 0 12px; font-size:13px; color:#9aa4b2; }
  label { display:block; font-size:13px; font-weight:600; margin-bottom:8px; }
  input[type=file], input[type=text], textarea { width:100%; box-sizing:border-box; background:#0e1117; color:#fff; border:1px solid #2f3748; border-radius:10px; padding:10px; font-size:14px; margin-bottom:10px; }
  textarea { min-height:110px; font-family:monospace; font-size:12px; }
  button { width:100%; background:#47ffb8; color:#0a0d10; border:none; border-radius:12px; padding:12px; font-size:15px; font-weight:700; cursor:pointer; }
  button:disabled { opacity:.5; }
  #msg { margin-top:10px; font-size:14px; line-height:1.5; word-break:break-all; }
</style>
</head>
<body>
  <div class="card">
    <h2>汽水手表 · 落雪音源推送</h2>
    <p>选择手机里的 .js 音源文件，手表会自动跑 QuickJS 校验并保存。</p>
    <label>方式 1：选择本地 .js 文件（可多次选文件）</label>
    <input id="fileInput" type="file" accept=".js,text/javascript,application/javascript,text/plain" multiple />
    <button id="btnFile" onclick="uploadFiles()">发送选中文件到手表</button>
  </div>
  <div class="card">
    <label>方式 2：粘贴在线 .js 直链 URL</label>
    <input id="urlInput" type="text" placeholder="https://.../source.js" />
    <button id="btnUrl" onclick="uploadUrl()">手表直接拉取链接</button>
  </div>
  <div class="card">
    <label>方式 3：直接粘贴脚本源码</label>
    <textarea id="rawInput" placeholder="粘贴落雪 .js 源码..."></textarea>
    <button id="btnRaw" onclick="uploadRaw()">发送源码到手表</button>
  </div>
  <div id="msg"></div>
<script>
const TOKEN = '$token';
function setMsg(t, ok) {
  const el = document.getElementById('msg');
  el.style.color = ok === false ? '#ff6b7a' : '#47ffb8';
  el.textContent = t;
}
async function postImport(payload) {
  const resp = await fetch('/import?token=' + encodeURIComponent(TOKEN), {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(payload)
  });
  return await resp.json();
}
async function uploadFiles() {
  const files = document.getElementById('fileInput').files;
  if (!files || !files.length) return setMsg('请先选择至少一个 .js 文件', false);
  let okCount = 0, failMsgs = [];
  for (const f of files) {
    setMsg('正在发送 ' + f.name + ' ...', true);
    const text = await f.text();
    const res = await postImport({ mode: 'script', name: f.name, content: text });
    if (res.ok) okCount++; else failMsgs.push(f.name + ': ' + res.message);
  }
  setMsg('完成：成功 ' + okCount + ' 个' + (failMsgs.length ? '；失败：' + failMsgs.join(' | ') : ''), failMsgs.length === 0);
}
async function uploadUrl() {
  const u = document.getElementById('urlInput').value.trim();
  if (!u) return setMsg('请输入 .js 链接', false);
  setMsg('正在推送链接并校验...', true);
  const res = await postImport({ mode: 'url', name: 'remote.js', content: u });
  setMsg(res.message, res.ok);
}
async function uploadRaw() {
  const raw = document.getElementById('rawInput').value.trim();
  if (!raw) return setMsg('请先粘贴脚本代码', false);
  setMsg('正在发送源码并校验...', true);
  const res = await postImport({ mode: 'script', name: 'pasted.js', content: raw });
  setMsg(res.message, res.ok);
}
</script>
</body>
</html>"""
}
