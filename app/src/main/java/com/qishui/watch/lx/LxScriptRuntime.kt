package com.qishui.watch.lx

import android.content.Context
import android.os.Handler
import android.os.HandlerThread
import android.util.Base64
import com.whl.quickjs.android.QuickJSLoader
import com.whl.quickjs.wrapper.JSCallFunction
import com.whl.quickjs.wrapper.QuickJSContext
import java.io.ByteArrayOutputStream
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.spec.X509EncodedKeySpec
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.Deflater
import java.util.zip.GZIPInputStream
import java.util.zip.Inflater
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import okhttp3.Call
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

data class LxInitOutcome(
    val ok: Boolean,
    val capabilities: List<LxPlatformCapability> = emptyList(),
    val updateLog: String = "",
    val error: String = "",
)

/**
 * 落雪自定义源 QuickJS 单线程隔离运行时（v9.0 原版协议 + OkHttp 驱动）：
 * - 1:1 对齐 lx-music-compose 的 `user-api-preload.js`（lx_setup / __lx_native_call__ / __lx_native__）
 * - `lx.request` 全面切换至 OkHttp 4.12：原生 HTTP/2、跨协议 301/302 跳转、自动 GZIP 解压、遵守 Android 系统代理
 * - 所有 JS 执行与回调严格限定在专属 HandlerThread，杜绝多线程并发崩溃
 */
class LxScriptRuntime(
    private val appContext: Context,
    val sourceId: String,
    private val scriptHeader: LxScriptHeader,
    private val rawScript: String,
    private val onLog: (String) -> Unit,
) {
    companion object {
        private val loaderInitLock = Any()

        @Volatile
        private var quickJsLoaded = false

        private val baseOkHttpClient: OkHttpClient = OkHttpClient.Builder()
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(18, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .build()

        fun ensureQuickJsLoaded() {
            if (quickJsLoaded) return
            synchronized(loaderInitLock) {
                if (!quickJsLoaded) {
                    QuickJSLoader.init()
                    quickJsLoaded = true
                }
            }
        }

        fun parseHeader(rawScript: String, fallbackName: String = "未命名音源"): LxScriptHeader {
            val head = rawScript.take(4096)
            fun extractTag(tag: String): String {
                val regex = Regex("""@${tag}\s+([^\r\n*]+)""")
                val match = regex.find(head) ?: return ""
                return match.groupValues.getOrNull(1)?.trim().orEmpty()
            }
            val name = extractTag("name").ifBlank {
                fallbackName.removeSuffix(".js").trim().ifBlank { "未命名音源" }
            }
            return LxScriptHeader(
                name = name.take(36),
                description = extractTag("description").take(80),
                version = extractTag("version").take(24),
                author = extractTag("author").take(32),
                homepage = extractTag("homepage").take(120),
            )
        }

        internal fun extractHost(url: String): String {
            return runCatching { URI(url).host.orEmpty() }.getOrDefault("").ifBlank { url.take(32) }
        }
    }

    private val secretKey = UUID.randomUUID().toString()
    private val workerThread = HandlerThread("lx-qjs-${sourceId.take(8)}").apply { start() }
    private val workerHandler = Handler(workerThread.looper)
    private val destroyed = AtomicBoolean(false)

    @Volatile
    private var jsContext: QuickJSContext? = null

    private val initLatch = CountDownLatch(1)

    @Volatile
    private var initCapabilities: List<LxPlatformCapability> = emptyList()

    @Volatile
    private var initUpdateLog: String = ""

    @Volatile
    private var initError: String = ""

    @Volatile
    private var initDone: Boolean = false

    private val callSeq = AtomicInteger(1)
    private val pendingCalls = ConcurrentHashMap<String, PendingCall>()
    private val pendingTimers = ConcurrentHashMap<Int, Runnable>()
    private val activeHttpCalls = ConcurrentHashMap<String, Call>()

    private class PendingCall {
        val latch = CountDownLatch(1)

        @Volatile
        var ok: Boolean = false

        @Volatile
        var resultJson: String = ""

        @Volatile
        var error: String = ""
    }

    fun initialize(timeoutMs: Long = 7000L): LxInitOutcome {
        val evalErrorHolder = arrayOfNulls<String>(1)
        val evalDone = CountDownLatch(1)

        workerHandler.post {
            try {
                ensureQuickJsLoaded()
                val ctx = QuickJSContext.create()
                jsContext = ctx
                ctx.setConsole(object : QuickJSContext.Console {
                    override fun log(info: String?) {
                        if (!info.isNullOrBlank()) onLog("[${scriptHeader.name}/I] ${info.take(180)}")
                    }

                    override fun info(info: String?) {
                        if (!info.isNullOrBlank()) onLog("[${scriptHeader.name}/I] ${info.take(180)}")
                    }

                    override fun warn(info: String?) {
                        if (!info.isNullOrBlank()) onLog("[${scriptHeader.name}/W] ${info.take(180)}")
                    }

                    override fun error(info: String?) {
                        if (!info.isNullOrBlank()) onLog("[${scriptHeader.name}/E] ${info.take(180)}")
                    }
                })
                bindHostBridges(ctx)
                val preloadCode = loadPreloadAsset()
                ctx.evaluate(preloadCode)
                val setupFn = ctx.globalObject.getJSFunction("lx_setup")
                if (setupFn == null) {
                    throw IllegalStateException("预加载脚本缺少 lx_setup 入口")
                }
                setupFn.call(
                    secretKey,
                    sourceId,
                    scriptHeader.name,
                    scriptHeader.description,
                    scriptHeader.version,
                    scriptHeader.author,
                    scriptHeader.homepage,
                    rawScript,
                )
                setupFn.release()
                ctx.evaluate(rawScript)
            } catch (t: Throwable) {
                evalErrorHolder[0] = t.message ?: t.toString()
                initError = evalErrorHolder[0].orEmpty()
                onLog("[${scriptHeader.name}] 初始化异常: $initError")
                initLatch.countDown()
            } finally {
                evalDone.countDown()
            }
        }

        if (!evalDone.await(timeoutMs, TimeUnit.MILLISECONDS)) {
            return LxInitOutcome(ok = false, error = "脚本加载超时")
        }
        if (evalErrorHolder[0] != null) {
            return LxInitOutcome(ok = false, error = "脚本语法/运行错误: ${evalErrorHolder[0]}")
        }

        val receivedInited = initLatch.await(timeoutMs, TimeUnit.MILLISECONDS)
        if (!receivedInited) {
            return LxInitOutcome(
                ok = false,
                error = "未收到脚本 inited 事件（可能网络超时或非落雪 v2 协议脚本）",
            )
        }
        if (!initDone || initError.isNotBlank()) {
            return LxInitOutcome(ok = false, error = initError.ifBlank { "脚本初始化失败" })
        }
        return LxInitOutcome(
            ok = true,
            capabilities = initCapabilities,
            updateLog = initUpdateLog,
        )
    }

    fun requestMusicUrl(
        platform: String,
        quality: String,
        musicInfoJson: JSONObject,
        timeoutMs: Long = 10_000L,
    ): Result<String> {
        if (destroyed.get()) return Result.failure(IllegalStateException("运行时已销毁"))
        val requestKey = "req_${callSeq.getAndIncrement()}"
        val pending = PendingCall()
        pendingCalls[requestKey] = pending

        val payload = JSONObject().apply {
            put("requestKey", requestKey)
            put("data", JSONObject().apply {
                put("source", platform)
                put("action", "musicUrl")
                put("info", JSONObject().apply {
                    put("type", quality)
                    put("musicInfo", musicInfoJson)
                })
            })
        }.toString()

        workerHandler.post {
            val ctx = jsContext
            if (destroyed.get() || ctx == null) {
                pending.ok = false
                pending.error = "JS 运行时未就绪"
                pending.latch.countDown()
                return@post
            }
            try {
                callJsLocked(ctx, "request", payload)
            } catch (t: Throwable) {
                pending.ok = false
                pending.error = t.message ?: "JS 调用失败"
                pending.latch.countDown()
            }
        }

        val completed = pending.latch.await(timeoutMs, TimeUnit.MILLISECONDS)
        pendingCalls.remove(requestKey)
        if (!completed) {
            return Result.failure(RuntimeException("音源取链超时 (${timeoutMs / 1000}s)"))
        }
        if (!pending.ok) {
            return Result.failure(RuntimeException(pending.error.ifBlank { "音源未返回链接" }))
        }
        return runCatching {
            val root = JSONObject(pending.resultJson)
            val resultObj = root.optJSONObject("result")
            val dataVal = resultObj?.opt("data")
            val url = when (dataVal) {
                is JSONObject -> dataVal.optString("url", "").trim()
                is String -> dataVal.trim()
                else -> root.optString("url", "").trim()
            }
            if (!url.startsWith("http://") && !url.startsWith("https://")) {
                throw IllegalStateException("音源返回了无效链接: ${url.take(60)}")
            }
            url
        }
    }

    fun destroy() {
        if (!destroyed.compareAndSet(false, true)) return
        for ((_, pending) in pendingCalls) {
            pending.ok = false
            pending.error = "音源已关闭"
            pending.latch.countDown()
        }
        pendingCalls.clear()
        for ((_, call) in activeHttpCalls) {
            runCatching { call.cancel() }
        }
        activeHttpCalls.clear()
        for ((_, r) in pendingTimers) {
            workerHandler.removeCallbacks(r)
        }
        pendingTimers.clear()

        val done = CountDownLatch(1)
        workerHandler.post {
            runCatching { jsContext?.destroy() }
            jsContext = null
            done.countDown()
        }
        runCatching { done.await(800L, TimeUnit.MILLISECONDS) }
        workerThread.quitSafely()
    }

    private fun loadPreloadAsset(): String {
        return appContext.assets.open("script/user-api-preload.js")
            .bufferedReader(StandardCharsets.UTF_8)
            .use { it.readText() }
    }

    private fun callJsLocked(ctx: QuickJSContext, action: String, dataJson: String? = null) {
        val fn = ctx.globalObject.getJSFunction("__lx_native__")
            ?: throw IllegalStateException("预加载桥接 __lx_native__ 缺失")
        try {
            if (dataJson == null) {
                fn.call(secretKey, action)
            } else {
                fn.call(secretKey, action, dataJson)
            }
        } finally {
            fn.release()
        }
    }

    private fun bindHostBridges(ctx: QuickJSContext) {
        val global = ctx.globalObject

        global.setProperty("__lx_native_call__", JSCallFunction { args ->
            val callKey = args.getOrNull(0)?.toString().orEmpty()
            if (callKey != secretKey) return@JSCallFunction null
            val action = args.getOrNull(1)?.toString().orEmpty()
            val data = args.getOrNull(2)?.toString().orEmpty()
            handleNativeCall(action, data)
            null
        })

        global.setProperty("__lx_native_call__set_timeout", JSCallFunction { args ->
            val id = (args.getOrNull(0) as? Number)?.toInt() ?: return@JSCallFunction null
            val delay = ((args.getOrNull(1) as? Number)?.toLong() ?: 0L).coerceIn(0L, 60_000L)
            val runnable = Runnable {
                pendingTimers.remove(id)
                if (destroyed.get()) return@Runnable
                val c = jsContext ?: return@Runnable
                runCatching { callJsLocked(c, "__set_timeout__", id.toString()) }
            }
            pendingTimers[id] = runnable
            workerHandler.postDelayed(runnable, delay)
            null
        })

        global.setProperty("__lx_native_call__utils_str2b64", JSCallFunction { args ->
            val str = args.getOrNull(0)?.toString().orEmpty()
            Base64.encodeToString(str.toByteArray(StandardCharsets.UTF_8), Base64.NO_WRAP)
        })

        global.setProperty("__lx_native_call__utils_buf2b64", JSCallFunction { args ->
            val raw = args.getOrNull(0)?.toString().orEmpty()
            val arr = runCatching { JSONArray(raw) }.getOrNull() ?: JSONArray()
            val bytes = ByteArray(arr.length()) { i -> (arr.optInt(i, 0) and 0xFF).toByte() }
            Base64.encodeToString(bytes, Base64.NO_WRAP)
        })

        global.setProperty("__lx_native_call__utils_b642buf", JSCallFunction { args ->
            val b64 = args.getOrNull(0)?.toString().orEmpty()
            val bytes = runCatching { Base64.decode(b64, Base64.DEFAULT) }.getOrDefault(ByteArray(0))
            val sb = StringBuilder(bytes.size * 4 + 2)
            sb.append('[')
            for (i in bytes.indices) {
                if (i > 0) sb.append(',')
                sb.append(bytes[i].toInt() and 0xFF)
            }
            sb.append(']')
            sb.toString()
        })

        global.setProperty("__lx_native_call__utils_str2md5", JSCallFunction { args ->
            val raw = args.getOrNull(0)?.toString().orEmpty()
            val decoded = runCatching { URLDecoder.decode(raw, "UTF-8") }.getOrDefault(raw)
            val md = MessageDigest.getInstance("MD5").digest(decoded.toByteArray(StandardCharsets.UTF_8))
            md.joinToString("") { b -> "%02x".format(b) }
        })

        global.setProperty("__lx_native_call__utils_aes_encrypt", JSCallFunction { args ->
            val dataB64 = args.getOrNull(0)?.toString().orEmpty()
            val keyB64 = args.getOrNull(1)?.toString().orEmpty()
            val ivB64 = args.getOrNull(2)?.toString().orEmpty()
            val mode = args.getOrNull(3)?.toString().orEmpty()
            val data = Base64.decode(dataB64, Base64.DEFAULT)
            val key = Base64.decode(keyB64, Base64.DEFAULT)
            val keySpec = SecretKeySpec(key, "AES")
            val isCbc = mode.contains("CBC", ignoreCase = true) || ivB64.isNotBlank()
            val encrypted = if (isCbc) {
                val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
                val iv = Base64.decode(ivB64, Base64.DEFAULT)
                cipher.init(Cipher.ENCRYPT_MODE, keySpec, IvParameterSpec(iv))
                cipher.doFinal(data)
            } else {
                val useNoPadding = mode.contains("NoPadding", ignoreCase = true)
                val cipherName = if (useNoPadding) "AES/ECB/NoPadding" else "AES/ECB/PKCS5Padding"
                val cipher = Cipher.getInstance(cipherName)
                cipher.init(Cipher.ENCRYPT_MODE, keySpec)
                val input = if (useNoPadding && data.size % 16 != 0) {
                    data + ByteArray(16 - data.size % 16)
                } else {
                    data
                }
                cipher.doFinal(input)
            }
            Base64.encodeToString(encrypted, Base64.NO_WRAP)
        })

        global.setProperty("__lx_native_call__utils_rsa_encrypt", JSCallFunction { args ->
            val dataB64 = args.getOrNull(0)?.toString().orEmpty()
            val rawKey = args.getOrNull(1)?.toString().orEmpty()
            val padding = args.getOrNull(2)?.toString().orEmpty().ifBlank { "RSA/ECB/NoPadding" }
            val data = Base64.decode(dataB64, Base64.DEFAULT)
            val cleanPem = rawKey
                .replace("-----BEGIN PUBLIC KEY-----", "")
                .replace("-----END PUBLIC KEY-----", "")
                .replace("-----BEGIN RSA PUBLIC KEY-----", "")
                .replace("-----END RSA PUBLIC KEY-----", "")
                .replace("\\s".toRegex(), "")
            val keyBytes = Base64.decode(cleanPem, Base64.DEFAULT)
            val pubKey = KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(keyBytes))
            val cipher = Cipher.getInstance(padding)
            cipher.init(Cipher.ENCRYPT_MODE, pubKey)
            val encrypted = cipher.doFinal(data)
            Base64.encodeToString(encrypted, Base64.NO_WRAP)
        })

        global.setProperty("__lx_native_call__utils_zlib_inflate", JSCallFunction { args ->
            val b64 = args.getOrNull(0)?.toString().orEmpty()
            val input = Base64.decode(b64, Base64.DEFAULT)
            val inflater = Inflater()
            try {
                inflater.setInput(input)
                val out = ByteArrayOutputStream()
                val buf = ByteArray(4096)
                while (!inflater.finished()) {
                    val count = inflater.inflate(buf)
                    if (count <= 0) break
                    out.write(buf, 0, count)
                }
                Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
            } finally {
                inflater.end()
            }
        })

        global.setProperty("__lx_native_call__utils_zlib_deflate", JSCallFunction { args ->
            val b64 = args.getOrNull(0)?.toString().orEmpty()
            val input = Base64.decode(b64, Base64.DEFAULT)
            val deflater = Deflater()
            try {
                deflater.setInput(input)
                deflater.finish()
                val out = ByteArrayOutputStream()
                val buf = ByteArray(4096)
                while (!deflater.finished()) {
                    val count = deflater.deflate(buf)
                    if (count <= 0) break
                    out.write(buf, 0, count)
                }
                Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
            } finally {
                deflater.end()
            }
        })
    }

    private fun handleNativeCall(action: String, dataJson: String) {
        when (action) {
            "init" -> {
                val parsed = runCatching { JSONObject(dataJson) }.getOrNull()
                val ok = parsed?.optBoolean("status", false) == true
                if (!ok) {
                    initError = parsed?.optString("errorMessage", "").orEmpty().ifBlank { "脚本初始化返回失败" }
                    initDone = false
                    initLatch.countDown()
                    return
                }
                val sourcesObj = parsed?.optJSONObject("info")?.optJSONObject("sources")
                val caps = ArrayList<LxPlatformCapability>()
                if (sourcesObj != null) {
                    val keys = sourcesObj.keys()
                    while (keys.hasNext()) {
                        val code = keys.next().trim().lowercase()
                        val item = sourcesObj.optJSONObject(code) ?: continue
                        val actions = ArrayList<String>()
                        val aArr = item.optJSONArray("actions")
                        if (aArr != null) {
                            for (i in 0 until aArr.length()) {
                                val a = aArr.optString(i, "").trim()
                                if (a.isNotEmpty()) actions.add(a)
                            }
                        }
                        val qualities = ArrayList<String>()
                        val qArr = item.optJSONArray("qualitys") ?: item.optJSONArray("qualities")
                        if (qArr != null) {
                            for (i in 0 until qArr.length()) {
                                val q = qArr.optString(i, "").trim()
                                if (q.isNotEmpty()) qualities.add(q)
                            }
                        }
                        caps.add(
                            LxPlatformCapability(
                                code = code,
                                name = item.optString("name", LxPlatform.labelOf(code)),
                                actions = if (actions.isEmpty()) listOf("musicUrl") else actions,
                                qualities = qualities,
                            )
                        )
                    }
                }
                initCapabilities = caps
                initDone = true
                onLog("[${scriptHeader.name}] 初始化成功，支持: ${caps.joinToString(",") { it.code }}")
                initLatch.countDown()
            }

            "showUpdateAlert" -> {
                val parsed = runCatching { JSONObject(dataJson) }.getOrNull()
                val log = parsed?.optString("log", "").orEmpty().take(200)
                if (log.isNotBlank()) {
                    initUpdateLog = log
                    onLog("[${scriptHeader.name}] 更新提示: $log")
                }
            }

            "request" -> {
                val parsed = runCatching { JSONObject(dataJson) }.getOrNull() ?: return
                val reqKey = parsed.optString("requestKey", "")
                val url = parsed.optString("url", "")
                val optsObj = parsed.optJSONObject("options") ?: JSONObject()
                if (reqKey.isNotBlank() && url.isNotBlank()) {
                    dispatchOkHttpRequest(reqKey, url, optsObj)
                }
            }

            "cancelRequest" -> {
                val reqKey = runCatching {
                    val trimmed = dataJson.trim()
                    if (trimmed.startsWith("\"") && trimmed.endsWith("\"")) {
                        trimmed.substring(1, trimmed.length - 1)
                    } else if (trimmed.startsWith("{")) {
                        JSONObject(trimmed).optString("requestKey", trimmed)
                    } else {
                        trimmed
                    }
                }.getOrDefault(dataJson)
                activeHttpCalls.remove(reqKey)?.let { runCatching { it.cancel() } }
            }

            "response" -> {
                val parsed = runCatching { JSONObject(dataJson) }.getOrNull() ?: return
                val reqKey = parsed.optString("requestKey", "")
                val ok = parsed.optBoolean("status", false)
                val errMsg = parsed.optString("errorMessage", "")
                val pending = pendingCalls[reqKey]
                    ?: if (pendingCalls.size == 1) pendingCalls.values.firstOrNull() else null
                pending?.let { p ->
                    p.ok = ok
                    p.resultJson = dataJson
                    p.error = errMsg
                    p.latch.countDown()
                }
            }

            else -> {
                onLog("[${scriptHeader.name}] 收到事件: $action")
            }
        }
    }

    /**
     * OkHttp 4.12 异步 HTTP 引擎：
     * - HTTP/2 + 现代 TLS + 跨协议 301/302 重定向 + 系统代理 + 透明 GZIP 解压（含脚本手写 Accept-Encoding: gzip 兼容）
     */
    private fun dispatchOkHttpRequest(requestKey: String, urlStr: String, opts: JSONObject) {
        if (destroyed.get()) return
        val method = opts.optString("method", "GET").trim().uppercase().ifBlank { "GET" }
        val timeoutMs = opts.optLong("timeout", 15_000L).coerceIn(2_000L, 60_000L)
        val binary = opts.optBoolean("binary", false)

        val client = baseOkHttpClient.newBuilder()
            .connectTimeout(timeoutMs.coerceAtMost(15_000L), TimeUnit.MILLISECONDS)
            .readTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            .writeTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            .build()

        val reqBuilder = Request.Builder().url(urlStr)
        var hasUa = false
        var customContentType: String? = null
        val headersObj = opts.optJSONObject("headers")
        if (headersObj != null) {
            val keys = headersObj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val v = headersObj.optString(k, "")
                if (k.equals("user-agent", ignoreCase = true)) hasUa = true
                if (k.equals("content-type", ignoreCase = true) && v.isNotBlank()) customContentType = v
                // 避免脚本手动设置 Accept-Encoding 绕过 OkHttp 自动解压；即使传了我们下方也会按 Content-Encoding 兜底解压
                if (!k.equals("accept-encoding", ignoreCase = true)) {
                    reqBuilder.header(k, v)
                }
            }
        }
        if (!hasUa) {
            reqBuilder.header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; WOW64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36")
        }

        val requestBody = if (method == "GET" || method == "HEAD") {
            null
        } else {
            val formObj = opts.optJSONObject("form") ?: opts.optJSONObject("formData")
            val bodyVal = opts.opt("body")
            when {
                formObj != null -> {
                    val fb = FormBody.Builder(StandardCharsets.UTF_8)
                    val fk = formObj.keys()
                    while (fk.hasNext()) {
                        val k = fk.next()
                        fb.add(k, formObj.optString(k, ""))
                    }
                    fb.build()
                }
                bodyVal != null && bodyVal != JSONObject.NULL -> {
                    val (payloadText, defaultMime) = when (bodyVal) {
                        is JSONObject -> bodyVal.toString() to "application/json; charset=utf-8"
                        is JSONArray -> bodyVal.toString() to "application/json; charset=utf-8"
                        else -> bodyVal.toString() to "text/plain; charset=utf-8"
                    }
                    val mime = (customContentType ?: defaultMime).toMediaTypeOrNull()
                    payloadText.toRequestBody(mime)
                }
                else -> "".toRequestBody(null)
            }
        }

        val call = try {
            val req = reqBuilder.method(method, requestBody).build()
            client.newCall(req)
        } catch (t: Throwable) {
            postHttpResponseToJs(requestKey, error = t.message ?: "构造请求失败", responseObj = null)
            return
        }

        activeHttpCalls[requestKey] = call
        call.enqueue(object : okhttp3.Callback {
            override fun onFailure(call: Call, e: java.io.IOException) {
                activeHttpCalls.remove(requestKey)
                val host = extractHost(urlStr)
                val msg = e.message ?: e::class.java.simpleName
                onLog("[${scriptHeader.name}] lx.req $host 失败: $msg")
                postHttpResponseToJs(requestKey, error = msg, responseObj = null)
            }

            override fun onResponse(call: Call, response: okhttp3.Response) {
                activeHttpCalls.remove(requestKey)
                response.use { resp ->
                    val statusCode = resp.code
                    val statusMessage = resp.message
                    val respHeaders = JSONObject()
                    for (i in 0 until resp.headers.size) {
                        val name = resp.headers.name(i).lowercase()
                        val value = resp.headers.value(i)
                        val prev = respHeaders.optString(name, "")
                        respHeaders.put(name, if (prev.isEmpty()) value else "$prev, $value")
                    }

                    val rawBytes = runCatching {
                        val bodyStream = resp.body?.byteStream() ?: return@runCatching ByteArray(0)
                        val isGzip = resp.header("Content-Encoding")?.contains("gzip", ignoreCase = true) == true
                        val stream = if (isGzip) GZIPInputStream(bodyStream) else bodyStream
                        stream.use { input ->
                            val out = ByteArrayOutputStream()
                            val buf = ByteArray(8192)
                            var total = 0
                            while (true) {
                                val n = input.read(buf)
                                if (n <= 0) break
                                total += n
                                if (total > 2 * 1024 * 1024) break
                                out.write(buf, 0, n)
                            }
                            out.toByteArray()
                        }
                    }.getOrDefault(ByteArray(0))

                    val rawText = String(rawBytes, StandardCharsets.UTF_8)
                    val bodyValue: Any = if (binary) {
                        rawText
                    } else {
                        val trimmed = rawText.trim()
                        when {
                            trimmed.startsWith("{") -> runCatching { JSONObject(trimmed) }.getOrDefault(rawText)
                            trimmed.startsWith("[") -> runCatching { JSONArray(trimmed) }.getOrDefault(rawText)
                            else -> rawText
                        }
                    }

                    val host = extractHost(urlStr)
                    if (statusCode !in 200..299) {
                        onLog("[${scriptHeader.name}] lx.req $host HTTP $statusCode")
                    }

                    val respObj = JSONObject().apply {
                        put("statusCode", statusCode)
                        put("statusMessage", statusMessage)
                        put("headers", respHeaders)
                        put("body", bodyValue)
                    }
                    postHttpResponseToJs(requestKey, error = null, responseObj = respObj)
                }
            }
        })
    }

    private fun postHttpResponseToJs(requestKey: String, error: String?, responseObj: JSONObject?) {
        if (destroyed.get()) return
        val payload = JSONObject().apply {
            put("requestKey", requestKey)
            if (error != null) put("error", error)
            if (responseObj != null) put("response", responseObj)
        }.toString()
        workerHandler.post {
            val ctx = jsContext ?: return@post
            if (destroyed.get()) return@post
            runCatching {
                callJsLocked(ctx, "response", payload)
            }.onFailure { e ->
                onLog("[${scriptHeader.name}] HTTP回派异常: ${e.message}")
            }
        }
    }
}
