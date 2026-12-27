package com.qishui.watch.lx

import android.content.Context
import android.os.Handler
import android.os.HandlerThread
import android.util.Base64
import com.whl.quickjs.android.QuickJSLoader
import com.whl.quickjs.wrapper.JSCallFunction
import com.whl.quickjs.wrapper.QuickJSContext
import java.io.ByteArrayOutputStream
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.spec.X509EncodedKeySpec
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.Deflater
import java.util.zip.Inflater
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import org.json.JSONArray
import org.json.JSONObject

data class LxInitOutcome(
    val ok: Boolean,
    val capabilities: List<LxPlatformCapability> = emptyList(),
    val updateLog: String = "",
    val error: String = "",
)

/**
 * 落雪自定义源 QuickJS 单线程隔离运行时：
 * - 复用 wang.harlon.quickjs:wrapper-android:3.2.3（纯 32 位 armeabi-v7a 预编译）
 * - 所有 JS 执行与回调严格限定在专属 HandlerThread，杜绝多线程并发崩溃
 * - HTTP 请求丢给后台线程池，回包后切回 JS 线程自动推进 Promise 微任务
 * - 完整实现 lx.request / lx.utils.buffer / crypto / zlib / setTimeout / console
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

        private val httpExecutor = Executors.newCachedThreadPool()
        private val secureRandom = SecureRandom()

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
    }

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
    private val pendingCalls = ConcurrentHashMap<Int, PendingCall>()
    private val pendingTimers = ConcurrentHashMap<Int, Runnable>()
    private val activeHttpConns = ConcurrentHashMap<Int, HttpURLConnection>()

    private class PendingCall {
        val latch = CountDownLatch(1)
        @Volatile
        var ok: Boolean = false
        @Volatile
        var resultJson: String = ""
        @Volatile
        var error: String = ""
    }

    fun initialize(timeoutMs: Long = 6500L): LxInitOutcome {
        val evalErrorHolder = arrayOfNulls<String>(1)
        val evalDone = CountDownLatch(1)

        workerHandler.post {
            try {
                ensureQuickJsLoaded()
                val ctx = QuickJSContext.create()
                jsContext = ctx
                bindHostBridges(ctx)

                val preloadCode = loadPreloadAsset()
                ctx.evaluate(preloadCode)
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
        timeoutMs: Long = 7000L,
    ): Result<String> {
        if (destroyed.get()) return Result.failure(IllegalStateException("运行时已销毁"))
        val callId = callSeq.getAndIncrement()
        val pending = PendingCall()
        pendingCalls[callId] = pending

        val payload = JSONObject().apply {
            put("source", platform)
            put("action", "musicUrl")
            put("info", JSONObject().apply {
                put("type", quality)
                put("musicInfo", musicInfoJson)
            })
        }

        workerHandler.post {
            val ctx = jsContext
            if (destroyed.get() || ctx == null) {
                pending.ok = false
                pending.error = "JS 运行时未就绪"
                pending.latch.countDown()
                return@post
            }
            try {
                val fn = ctx.globalObject.getJSFunction("__lxDispatchRequest")
                if (fn != null) {
                    fn.call(callId, payload.toString())
                    fn.release()
                } else {
                    pending.ok = false
                    pending.error = "预加载桥接缺失"
                    pending.latch.countDown()
                }
            } catch (t: Throwable) {
                pending.ok = false
                pending.error = t.message ?: "JS 调用失败"
                pending.latch.countDown()
            }
        }

        val completed = pending.latch.await(timeoutMs, TimeUnit.MILLISECONDS)
        pendingCalls.remove(callId)
        if (!completed) {
            return Result.failure(RuntimeException("音源取链超时 (${timeoutMs / 1000}s)"))
        }
        if (!pending.ok) {
            return Result.failure(RuntimeException(pending.error.ifBlank { "音源未返回链接" }))
        }
        return runCatching {
            val obj = JSONObject(pending.resultJson)
            val rawVal = obj.opt("value")
            val url = when (rawVal) {
                is String -> rawVal.trim()
                is JSONObject -> rawVal.optString("url", "").trim()
                else -> rawVal?.toString()?.trim().orEmpty()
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
        for ((_, conn) in activeHttpConns) {
            runCatching { conn.disconnect() }
        }
        activeHttpConns.clear()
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
        return appContext.assets.open("script/user-api-preload.js").bufferedReader(StandardCharsets.UTF_8).use {
            it.readText()
        }
    }

    private fun bindHostBridges(ctx: QuickJSContext) {
        val global = ctx.globalObject
        val infoJson = JSONObject().apply {
            put("name", scriptHeader.name)
            put("description", scriptHeader.description)
            put("version", scriptHeader.version)
            put("author", scriptHeader.author)
            put("homepage", scriptHeader.homepage)
            put("rawScript", rawScript)
        }.toString()
        global.setProperty("__lxInitScriptInfoJson", infoJson)

        global.setProperty("__lxNativeConsole", JSCallFunction { args ->
            val level = args.getOrNull(0)?.toString().orEmpty()
            val msg = args.getOrNull(1)?.toString().orEmpty()
            onLog("[${scriptHeader.name}/$level] ${msg.take(180)}")
            null
        })

        global.setProperty("__lxNativeSend", JSCallFunction { args ->
            val eventName = args.getOrNull(0)?.toString().orEmpty()
            val payloadJson = args.getOrNull(1)?.toString().orEmpty()
            handleScriptSend(eventName, payloadJson)
            null
        })

        global.setProperty("__lxNativeRequestResult", JSCallFunction { args ->
            val callId = (args.getOrNull(0) as? Number)?.toInt() ?: return@JSCallFunction null
            val ok = args.getOrNull(1) as? Boolean ?: false
            val dataJson = args.getOrNull(2)?.toString().orEmpty()
            val err = args.getOrNull(3)?.toString().orEmpty()
            pendingCalls[callId]?.let { p ->
                p.ok = ok
                p.resultJson = dataJson
                p.error = err
                p.latch.countDown()
            }
            null
        })

        global.setProperty("__lxNativeSetTimeout", JSCallFunction { args ->
            val id = (args.getOrNull(0) as? Number)?.toInt() ?: return@JSCallFunction null
            val delay = ((args.getOrNull(1) as? Number)?.toLong() ?: 0L).coerceIn(0L, 30_000L)
            val runnable = Runnable {
                pendingTimers.remove(id)
                if (destroyed.get()) return@Runnable
                val c = jsContext ?: return@Runnable
                runCatching {
                    val fn = c.globalObject.getJSFunction("__lxRunTimer")
                    if (fn != null) {
                        fn.call(id)
                        fn.release()
                    }
                }
            }
            pendingTimers[id] = runnable
            workerHandler.postDelayed(runnable, delay)
            null
        })

        global.setProperty("__lxNativeClearTimeout", JSCallFunction { args ->
            val id = (args.getOrNull(0) as? Number)?.toInt() ?: return@JSCallFunction null
            pendingTimers.remove(id)?.let { workerHandler.removeCallbacks(it) }
            null
        })

        global.setProperty("__lxNativeHttpRequest", JSCallFunction { args ->
            val reqId = (args.getOrNull(0) as? Number)?.toInt() ?: return@JSCallFunction null
            val url = args.getOrNull(1)?.toString().orEmpty()
            val optsJson = args.getOrNull(2)?.toString().orEmpty()
            dispatchAsyncHttp(reqId, url, optsJson)
            null
        })

        global.setProperty("__lxNativeCancelHttp", JSCallFunction { args ->
            val reqId = (args.getOrNull(0) as? Number)?.toInt() ?: return@JSCallFunction null
            activeHttpConns.remove(reqId)?.let { conn ->
                runCatching { conn.disconnect() }
            }
            null
        })

        // Buffer & Crypto & Zlib 纯 JVM 原生实现
        global.setProperty("__lxNativeBufferFrom", JSCallFunction { args ->
            val text = args.getOrNull(0)?.toString().orEmpty()
            val enc = args.getOrNull(1)?.toString().orEmpty().lowercase()
            val bytes = decodeStringToBytes(text, enc)
            Base64.encodeToString(bytes, Base64.NO_WRAP)
        })

        global.setProperty("__lxNativeBytesJsonToB64", JSCallFunction { args ->
            val raw = args.getOrNull(0)?.toString().orEmpty()
            val arr = runCatching { JSONArray(raw) }.getOrNull() ?: JSONArray()
            val bytes = ByteArray(arr.length()) { i -> (arr.optInt(i, 0) and 0xFF).toByte() }
            Base64.encodeToString(bytes, Base64.NO_WRAP)
        })

        global.setProperty("__lxNativeBufferToString", JSCallFunction { args ->
            val b64 = args.getOrNull(0)?.toString().orEmpty()
            val enc = args.getOrNull(1)?.toString().orEmpty().lowercase()
            val bytes = runCatching { Base64.decode(b64, Base64.DEFAULT) }.getOrDefault(ByteArray(0))
            encodeBytesToString(bytes, enc)
        })

        global.setProperty("__lxNativeMd5", JSCallFunction { args ->
            val text = args.getOrNull(0)?.toString().orEmpty()
            val md = MessageDigest.getInstance("MD5").digest(text.toByteArray(StandardCharsets.UTF_8))
            md.joinToString("") { b -> "%02x".format(b) }
        })

        global.setProperty("__lxNativeRandomBytes", JSCallFunction { args ->
            val size = ((args.getOrNull(0) as? Number)?.toInt() ?: 16).coerceIn(1, 256)
            val bytes = ByteArray(size)
            secureRandom.nextBytes(bytes)
            Base64.encodeToString(bytes, Base64.NO_WRAP)
        })

        global.setProperty("__lxNativeAesEncrypt", JSCallFunction { args ->
            val dataB64 = args.getOrNull(0)?.toString().orEmpty()
            val mode = args.getOrNull(1)?.toString().orEmpty().lowercase()
            val keyB64 = args.getOrNull(2)?.toString().orEmpty()
            val ivB64 = args.getOrNull(3)?.toString().orEmpty()
            val data = Base64.decode(dataB64, Base64.DEFAULT)
            val key = Base64.decode(keyB64, Base64.DEFAULT)
            val cipherName = if (mode.contains("ecb")) "AES/ECB/PKCS5Padding" else "AES/CBC/PKCS5Padding"
            val cipher = Cipher.getInstance(cipherName)
            val keySpec = SecretKeySpec(key, "AES")
            if (mode.contains("ecb")) {
                cipher.init(Cipher.ENCRYPT_MODE, keySpec)
            } else {
                val iv = Base64.decode(ivB64, Base64.DEFAULT)
                cipher.init(Cipher.ENCRYPT_MODE, keySpec, IvParameterSpec(iv))
            }
            val encrypted = cipher.doFinal(data)
            Base64.encodeToString(encrypted, Base64.NO_WRAP)
        })

        global.setProperty("__lxNativeRsaEncrypt", JSCallFunction { args ->
            val dataB64 = args.getOrNull(0)?.toString().orEmpty()
            val pemKey = args.getOrNull(1)?.toString().orEmpty()
            val data = Base64.decode(dataB64, Base64.DEFAULT)
            val cleanPem = pemKey
                .replace("-----BEGIN PUBLIC KEY-----", "")
                .replace("-----END PUBLIC KEY-----", "")
                .replace("-----BEGIN RSA PUBLIC KEY-----", "")
                .replace("-----END RSA PUBLIC KEY-----", "")
                .replace("\\s".toRegex(), "")
            val keyBytes = Base64.decode(cleanPem, Base64.DEFAULT)
            val pubKey = KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(keyBytes))
            val cipher = Cipher.getInstance("RSA/ECB/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, pubKey)
            val encrypted = cipher.doFinal(data)
            Base64.encodeToString(encrypted, Base64.NO_WRAP)
        })

        global.setProperty("__lxNativeZlibInflate", JSCallFunction { args ->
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

        global.setProperty("__lxNativeZlibDeflate", JSCallFunction { args ->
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

    private fun handleScriptSend(eventName: String, payloadJson: String) {
        when (eventName) {
            "inited" -> {
                val parsed = runCatching { JSONObject(payloadJson) }.getOrNull()
                val sourcesObj = parsed?.optJSONObject("sources")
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
            "updateAlert" -> {
                val parsed = runCatching { JSONObject(payloadJson) }.getOrNull()
                val log = parsed?.optString("log", "").orEmpty().take(200)
                if (log.isNotBlank()) {
                    initUpdateLog = log
                    onLog("[${scriptHeader.name}] 更新提示: $log")
                }
            }
            else -> {
                onLog("[${scriptHeader.name}] 收到事件 $eventName")
            }
        }
    }

    private fun dispatchAsyncHttp(reqId: Int, urlStr: String, optsJson: String) {
        httpExecutor.execute {
            if (destroyed.get()) return@execute
            var conn: HttpURLConnection? = null
            try {
                val opts = runCatching { JSONObject(optsJson) }.getOrDefault(JSONObject())
                val method = opts.optString("method", "GET").trim().uppercase().ifBlank { "GET" }
                val timeoutMs = opts.optInt("timeout", 8000).coerceIn(1500, 15000)

                val c = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                    requestMethod = method
                    connectTimeout = timeoutMs
                    readTimeout = timeoutMs
                    instanceFollowRedirects = true
                }
                conn = c
                activeHttpConns[reqId] = c

                var hasUa = false
                var hasContentType = false
                val headersObj = opts.optJSONObject("headers")
                if (headersObj != null) {
                    val keys = headersObj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val v = headersObj.optString(k, "")
                        if (k.equals("user-agent", ignoreCase = true)) hasUa = true
                        if (k.equals("content-type", ignoreCase = true)) hasContentType = true
                        c.setRequestProperty(k, v)
                    }
                }
                if (!hasUa) {
                    c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14; WearOS)")
                }

                val bodyVal = opts.opt("body")
                val formObj = opts.optJSONObject("form") ?: opts.optJSONObject("formData")
                var payloadStr: String? = null
                if (formObj != null) {
                    val pairs = ArrayList<String>()
                    val fk = formObj.keys()
                    while (fk.hasNext()) {
                        val k = fk.next()
                        val v = formObj.optString(k, "")
                        pairs.add("${URLEncoder.encode(k, "UTF-8")}=${URLEncoder.encode(v, "UTF-8")}")
                    }
                    payloadStr = pairs.joinToString("&")
                    if (!hasContentType) {
                        c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
                    }
                } else if (bodyVal != null && bodyVal != JSONObject.NULL) {
                    payloadStr = when (bodyVal) {
                        is String -> bodyVal
                        is JSONObject -> {
                            if (!hasContentType) c.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                            bodyVal.toString()
                        }
                        is JSONArray -> {
                            if (!hasContentType) c.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                            bodyVal.toString()
                        }
                        else -> bodyVal.toString()
                    }
                }

                if (payloadStr != null && method != "GET" && method != "HEAD") {
                    c.doOutput = true
                    OutputStreamWriter(c.outputStream, StandardCharsets.UTF_8).use { writer ->
                        writer.write(payloadStr)
                        writer.flush()
                    }
                }

                val statusCode = c.responseCode
                val respHeaders = JSONObject()
                var isJsonHint = false
                for ((k, list) in c.headerFields) {
                    if (k != null && !list.isNullOrEmpty()) {
                        val joined = list.joinToString(", ")
                        respHeaders.put(k.lowercase(), joined)
                        if (k.equals("content-type", ignoreCase = true) && joined.contains("json", ignoreCase = true)) {
                            isJsonHint = true
                        }
                    }
                }

                val stream = if (statusCode in 200..399) c.inputStream else (c.errorStream ?: c.inputStream)
                val rawBody = stream?.use { input ->
                    val out = ByteArrayOutputStream()
                    val buf = ByteArray(8192)
                    var total = 0
                    while (true) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        total += read
                        if (total > 2 * 1024 * 1024) break
                        out.write(buf, 0, read)
                    }
                    out.toString("UTF-8")
                }.orEmpty()

                postHttpCallback(reqId, "", statusCode, respHeaders.toString(), rawBody, isJsonHint)
            } catch (t: Throwable) {
                val msg = t.message ?: t::class.java.simpleName
                postHttpCallback(reqId, msg, 0, "{}", "", false)
            } finally {
                activeHttpConns.remove(reqId)
                runCatching { conn?.disconnect() }
            }
        }
    }

    private fun postHttpCallback(
        reqId: Int,
        errMsg: String,
        statusCode: Int,
        headersJson: String,
        rawBody: String,
        isJsonHint: Boolean,
    ) {
        if (destroyed.get()) return
        workerHandler.post {
            val ctx = jsContext ?: return@post
            if (destroyed.get()) return@post
            runCatching {
                val fn = ctx.globalObject.getJSFunction("__lxResolveHttp")
                if (fn != null) {
                    fn.call(reqId, errMsg, statusCode, headersJson, rawBody, isJsonHint)
                    fn.release()
                }
            }.onFailure { e ->
                onLog("[${scriptHeader.name}] HTTP回派异常: ${e.message}")
            }
        }
    }

    private fun decodeStringToBytes(text: String, enc: String): ByteArray {
        return when (enc) {
            "base64" -> runCatching { Base64.decode(text, Base64.DEFAULT) }.getOrDefault(ByteArray(0))
            "hex" -> hexToBytes(text)
            "latin1", "binary" -> text.toByteArray(Charset.forName("ISO-8859-1"))
            else -> text.toByteArray(StandardCharsets.UTF_8)
        }
    }

    private fun encodeBytesToString(bytes: ByteArray, enc: String): String {
        return when (enc) {
            "base64" -> Base64.encodeToString(bytes, Base64.NO_WRAP)
            "hex" -> bytes.joinToString("") { b -> "%02x".format(b) }
            "latin1", "binary" -> String(bytes, Charset.forName("ISO-8859-1"))
            else -> String(bytes, StandardCharsets.UTF_8)
        }
    }

    private fun hexToBytes(hex: String): ByteArray {
        val clean = hex.trim().replace(" ", "")
        val len = clean.length / 2
        val out = ByteArray(len)
        for (i in 0 until len) {
            val hi = Character.digit(clean[i * 2], 16)
            val lo = Character.digit(clean[i * 2 + 1], 16)
            out[i] = (((hi.coerceAtLeast(0) shl 4) or lo.coerceAtLeast(0)) and 0xFF).toByte()
        }
        return out
    }
}
