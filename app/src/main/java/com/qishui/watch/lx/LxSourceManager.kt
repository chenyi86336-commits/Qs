package com.qishui.watch.lx

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.URI
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

object LxSourceManager {
    private const val PREF_NAME = "qishui_lx_prefs"
    private const val KEY_ROUTE_POLICY = "audio_route_policy"
    private const val INDEX_FILE = "index.json"
    private const val COOLDOWN_DURATION_MS = 5 * 60_000L
    private const val IDLE_ENGINE_RELEASE_MS = 90_000L

    private val _state = MutableStateFlow(LxManagerState())
    val state: StateFlow<LxManagerState> = _state.asStateFlow()

    @Volatile
    private var appContext: Context? = null
    private val runtimeCache = ConcurrentHashMap<String, LxScriptRuntime>()
    private val sourceCooldownUntilMs = ConcurrentHashMap<String, Long>()
    private val sourceCooldownReason = ConcurrentHashMap<String, String>()
    private val logLock = Any()
    private val logRing = ArrayDeque<String>()
    private val idleHandler = Handler(Looper.getMainLooper())
    private val idleReleaseRunnable = Runnable { releaseAllRuntimes(isIdle = true) }

    private val importOkHttp = OkHttpClient.Builder()
        .followRedirects(true)
        .followSslRedirects(true)
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    fun init(context: Context) {
        val ctx = context.applicationContext
        if (appContext != null) return
        appContext = ctx
        getSourcesDir(ctx).mkdirs()
        getAppImportDir(ctx).mkdirs()
        getMediaImportDir(ctx)?.mkdirs()
        val prefs = ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val policy = LxRoutePolicy.fromKey(prefs.getString(KEY_ROUTE_POLICY, LxRoutePolicy.AUTO_FALLBACK.key))
        val records = loadIndexLocked(ctx)
        _state.value = LxManagerState(
            sources = records,
            routePolicy = policy,
            recentLogs = snapshotLogs(),
            engineLoaded = false,
        )
    }

    fun getAppImportDir(context: Context): File {
        val base = context.getExternalFilesDir(null) ?: context.filesDir
        return File(base, "import_sources").apply { mkdirs() }
    }

    @Suppress("DEPRECATION")
    fun getMediaImportDir(context: Context): File? {
        return runCatching {
            val base = context.externalMediaDirs?.firstOrNull { it != null } ?: return@runCatching null
            File(base, "lx_sources").apply { mkdirs() }
        }.getOrNull()
    }

    private fun getSourcesDir(context: Context): File =
        File(context.filesDir, "lx_sources").apply { mkdirs() }

    /**
     * 对齐 lx-music-compose Wear 端省内存策略：90 秒无取链操作后自动卸载 QuickJS 实例释放手表 RAM
     */
    fun scheduleIdleRelease() {
        idleHandler.removeCallbacks(idleReleaseRunnable)
        idleHandler.postDelayed(idleReleaseRunnable, IDLE_ENGINE_RELEASE_MS)
    }

    fun releaseAllRuntimes(isIdle: Boolean = false) {
        idleHandler.removeCallbacks(idleReleaseRunnable)
        if (runtimeCache.isEmpty()) {
            _state.update { it.copy(engineLoaded = false) }
            return
        }
        val toDestroy = runtimeCache.values.toList()
        runtimeCache.clear()
        for (rt in toDestroy) {
            runCatching { rt.destroy() }
        }
        _state.update { it.copy(engineLoaded = false) }
        appendLog(if (isIdle) "JS 引擎空闲 90s 已自动释放内存" else "已手动释放 JS 引擎内存")
    }

    fun clearCooldowns() {
        sourceCooldownUntilMs.clear()
        sourceCooldownReason.clear()
    }

    fun isInCooldown(sourceId: String): Boolean {
        val until = sourceCooldownUntilMs[sourceId] ?: return false
        if (System.currentTimeMillis() >= until) {
            sourceCooldownUntilMs.remove(sourceId)
            sourceCooldownReason.remove(sourceId)
            return false
        }
        return true
    }

    fun reportPlaybackFailure(sourceId: String, reason: String) {
        if (sourceId.isBlank()) return
        val rec = _state.value.sources.firstOrNull { it.id == sourceId } ?: return
        if (isHostLevelOutageError(reason)) {
            tripCircuitBreaker(rec, reason)
        } else {
            appendLog("[${rec.name}] 播放失败: $reason")
        }
    }

    private fun tripCircuitBreaker(source: LxSourceRecord, reason: String) {
        val until = System.currentTimeMillis() + COOLDOWN_DURATION_MS
        sourceCooldownUntilMs[source.id] = until
        sourceCooldownReason[source.id] = reason
        appendLog("[熔断] ${source.name} 源站异常($reason)，冷却5分钟")
        markSourceStatus(source.id, "error", "源站冷却中: $reason")
    }

    private fun isHostLevelOutageError(err: String): Boolean {
        val lower = err.lowercase()
        return lower.contains("http 520") ||
            lower.contains("http 521") ||
            lower.contains("http 522") ||
            lower.contains("http 523") ||
            lower.contains("http 524") ||
            lower.contains("http 525") ||
            lower.contains("http 526") ||
            lower.contains("http 502") ||
            lower.contains("http 503") ||
            lower.contains("http 504") ||
            lower.contains("超时") ||
            lower.contains("timeout") ||
            lower.contains("timed out") ||
            lower.contains("connection refused") ||
            lower.contains("failed to connect") ||
            lower.contains("unknownhost") ||
            lower.contains("dns") ||
            lower.contains("unreachable") ||
            lower.contains("econnreset") ||
            lower.contains("connection reset")
    }

    fun setRoutePolicy(policy: LxRoutePolicy) {
        val ctx = appContext ?: return
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_ROUTE_POLICY, policy.key)
            .apply()
        _state.update { it.copy(routePolicy = policy) }
        appendLog("音源路由已切换为: ${policy.label}")
    }

    fun cycleRoutePolicy(): LxRoutePolicy {
        val next = _state.value.routePolicy.next()
        setRoutePolicy(next)
        return next
    }

    fun hasActiveSources(): Boolean = _state.value.enabledSources().isNotEmpty()

    fun activePlatformCodes(): List<String> = _state.value.activePlatformCodes()

    fun importFromScript(
        rawScript: String,
        fileNameHint: String = "custom_source.js",
        skipDuplicate: Boolean = true,
    ): LxImportOneResult {
        val ctx = appContext ?: return LxImportOneResult(false, message = "引擎未初始化")
        val cleaned = rawScript.trim()
        if (cleaned.length < 32) {
            return LxImportOneResult(false, message = "脚本内容过短，不是有效的落雪音源")
        }
        val sha = sha256Hex(cleaned)
        val existing = _state.value.sources.firstOrNull { it.sha256 == sha }
        if (skipDuplicate && existing != null) {
            return LxImportOneResult(
                ok = true,
                record = existing,
                duplicate = true,
                message = "已存在相同音源: ${existing.name}",
            )
        }

        val header = LxScriptRuntime.parseHeader(cleaned, fileNameHint)
        val id = "lx_${UUID.randomUUID().toString().replace("-", "").take(10)}"
        val testRuntime = LxScriptRuntime(
            appContext = ctx,
            sourceId = id,
            scriptHeader = header,
            rawScript = cleaned,
            onLog = { appendLog(it) },
        )
        val initRes = testRuntime.initialize(timeoutMs = 8000L)
        if (!initRes.ok) {
            testRuntime.destroy()
            return LxImportOneResult(false, message = initRes.error.ifBlank { "脚本初始化失败" })
        }

        val dir = getSourcesDir(ctx)
        val fileName = "$id.js"
        val targetFile = File(dir, fileName)
        runCatching {
            targetFile.writeText(cleaned, StandardCharsets.UTF_8)
        }.onFailure { e ->
            testRuntime.destroy()
            return LxImportOneResult(false, message = "保存脚本文件失败: ${e.message}")
        }

        runtimeCache[id]?.destroy()
        runtimeCache[id] = testRuntime
        scheduleIdleRelease()
        sourceCooldownUntilMs.remove(id)
        sourceCooldownReason.remove(id)

        val currentList = _state.value.sources.toMutableList()
        val nextPriority = (currentList.maxOfOrNull { it.priority } ?: -1) + 1
        val record = LxSourceRecord(
            id = id,
            fileName = fileName,
            sha256 = sha,
            name = header.name,
            description = header.description,
            version = header.version,
            author = header.author,
            homepage = header.homepage,
            enabled = true,
            priority = nextPriority,
            capabilities = initRes.capabilities,
            status = "ready",
            lastError = "",
            updateLog = initRes.updateLog,
            importedAt = System.currentTimeMillis(),
        )
        currentList.add(0, record)
        val reindexed = reindexPriorities(currentList)
        saveIndexLocked(ctx, reindexed)
        _state.update { it.copy(sources = reindexed, recentLogs = snapshotLogs(), engineLoaded = runtimeCache.isNotEmpty()) }
        appendLog("已导入音源「${record.name}」(${record.platformBadgesSummary()})")
        return LxImportOneResult(
            ok = true,
            record = record,
            message = "导入成功: ${record.name} (${record.platformBadgesSummary()})",
        )
    }

    fun importFromUri(context: Context, uri: Uri): LxImportOneResult {
        val displayName = resolveUriDisplayName(context, uri).ifBlank { "picked_source.js" }
        val text = runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(8192)
                var total = 0
                while (true) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    total += n
                    if (total > 2 * 1024 * 1024) throw IllegalStateException("文件超过 2MB 限制")
                    out.write(buf, 0, n)
                }
                out.toString("UTF-8")
            } ?: throw IllegalStateException("无法打开所选文件流")
        }.getOrElse { e ->
            return LxImportOneResult(false, message = "读取 $displayName 失败: ${e.message}")
        }
        return importFromScript(text, fileNameHint = displayName)
    }

    fun importFromUris(context: Context, uris: List<Uri>): LxBatchImportResult {
        if (uris.isEmpty()) return LxBatchImportResult(summary = "未选择任何文件")
        var imported = 0
        var duplicate = 0
        var failed = 0
        for (uri in uris) {
            val res = importFromUri(context, uri)
            when {
                res.ok && res.duplicate -> duplicate += 1
                res.ok -> imported += 1
                else -> failed += 1
            }
        }
        val msg = buildString {
            append("导入完成: 新增 $imported")
            if (duplicate > 0) append(" · 已有 $duplicate")
            if (failed > 0) append(" · 失败 $failed")
        }
        return LxBatchImportResult(
            importedCount = imported,
            duplicateCount = duplicate,
            failedCount = failed,
            summary = msg,
        )
    }

    private fun resolveUriDisplayName(context: Context, uri: Uri): String {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx) else ""
                } else ""
            }.orEmpty()
        }.getOrDefault("").ifBlank {
            uri.lastPathSegment?.substringAfterLast('/')?.substringAfterLast(':').orEmpty()
        }
    }

    fun importFromFile(file: File): LxImportOneResult {
        if (!file.isFile || !file.canRead()) {
            return LxImportOneResult(false, message = "无法读取文件: ${file.name}")
        }
        if (file.length() > 2 * 1024 * 1024) {
            return LxImportOneResult(false, message = "文件过大 (>2MB)，跳过: ${file.name}")
        }
        val content = runCatching { file.readText(StandardCharsets.UTF_8) }.getOrElse {
            return LxImportOneResult(false, message = "读取失败: ${it.message}")
        }
        return importFromScript(content, fileNameHint = file.name)
    }

    fun importFromUrl(urlStr: String): LxImportOneResult {
        val trimmed = urlStr.trim()
        if (!trimmed.startsWith("http://") && !trimmed.startsWith("https://")) {
            return LxImportOneResult(false, message = "请输入 http:// 或 https:// 开头的 .js 链接")
        }
        val text = runCatching {
            val req = Request.Builder()
                .url(trimmed)
                .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; WOW64) AppleWebKit/537.36")
                .build()
            importOkHttp.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}")
                val body = resp.body?.string().orEmpty()
                if (body.length > 2 * 1024 * 1024) throw IllegalStateException("脚本超过 2MB 限制")
                body
            }
        }.getOrElse { e ->
            return LxImportOneResult(false, message = "下载脚本失败: ${e.message}")
        }
        val nameHint = trimmed.substringAfterLast('/').substringBefore('?').ifBlank { "remote_source.js" }
        return importFromScript(text, fileNameHint = nameHint)
    }

    fun importDirectory(dir: File): LxBatchImportResult {
        if (!dir.isDirectory || !dir.canRead()) {
            return LxBatchImportResult(summary = "无法访问目录: ${dir.name}")
        }
        val jsFiles = dir.listFiles()
            ?.filter { it.isFile && it.name.endsWith(".js", ignoreCase = true) }
            ?.sortedBy { it.name.lowercase() }
            .orEmpty()
        if (jsFiles.isEmpty()) {
            return LxBatchImportResult(summary = "当前目录没有 .js 音源文件")
        }
        var imported = 0
        var duplicate = 0
        var failed = 0
        for (file in jsFiles) {
            val res = importFromFile(file)
            when {
                res.ok && res.duplicate -> duplicate += 1
                res.ok -> imported += 1
                else -> failed += 1
            }
        }
        val msg = buildString {
            append("导入完成: 新增 $imported")
            if (duplicate > 0) append(" · 已有 $duplicate")
            if (failed > 0) append(" · 失败 $failed")
        }
        return LxBatchImportResult(
            importedCount = imported,
            duplicateCount = duplicate,
            failedCount = failed,
            summary = msg,
        )
    }

    fun setSourceEnabled(sourceId: String, enabled: Boolean) {
        val ctx = appContext ?: return
        sourceCooldownUntilMs.remove(sourceId)
        sourceCooldownReason.remove(sourceId)
        if (!enabled) {
            runtimeCache.remove(sourceId)?.destroy()
        }
        val updated = _state.value.sources.map { rec ->
            if (rec.id == sourceId) rec.copy(enabled = enabled, lastError = if (enabled) "" else rec.lastError) else rec
        }
        saveIndexLocked(ctx, updated)
        _state.update { it.copy(sources = updated, engineLoaded = runtimeCache.isNotEmpty()) }
    }

    fun moveSourceToTop(sourceId: String) {
        val ctx = appContext ?: return
        sourceCooldownUntilMs.remove(sourceId)
        sourceCooldownReason.remove(sourceId)
        val cur = _state.value.sources
        val target = cur.firstOrNull { it.id == sourceId } ?: return
        val reordered = reindexPriorities(listOf(target.copy(lastError = "")) + cur.filterNot { it.id == sourceId })
        saveIndexLocked(ctx, reordered)
        _state.update { it.copy(sources = reordered) }
        appendLog("已置顶音源: ${target.name}")
    }

    fun deleteSource(sourceId: String) {
        val ctx = appContext ?: return
        runtimeCache.remove(sourceId)?.destroy()
        sourceCooldownUntilMs.remove(sourceId)
        sourceCooldownReason.remove(sourceId)
        val target = _state.value.sources.firstOrNull { it.id == sourceId }
        if (target != null) {
            File(getSourcesDir(ctx), target.fileName).delete()
        }
        val remaining = reindexPriorities(_state.value.sources.filterNot { it.id == sourceId })
        saveIndexLocked(ctx, remaining)
        _state.update { it.copy(sources = remaining, engineLoaded = runtimeCache.isNotEmpty()) }
        appendLog("已删除音源: ${target?.name ?: sourceId}")
    }

    /**
     * v9.0 原生直连取链（供 ExoPlayer 直接播放，不再经过 Rust ureq 代理转发）：
     * - 支持跳过已失败的 (sourceId, quality) 组合，便于 ExoPlayer 报错时无缝顺延下一档/下一源
     * - 完整记录目标域名日志（如 `[音源/tx/320k] -> host=...`）
     */
    fun resolveDirectMusicUrl(
        meta: LxTrackMeta,
        preferredQualityKey: String = "high",
        failedSourceQualities: Set<String> = emptySet(),
        deadlineMs: Long = System.currentTimeMillis() + 12_000L,
    ): LxResolvedAudio {
        var found: LxResolvedAudio? = null
        val lastErr = resolveMusicUrlValidated(
            meta = meta,
            preferredQualityKey = preferredQualityKey,
            failedSourceQualities = failedSourceQualities,
            deadlineMs = deadlineMs,
        ) { candidate ->
            found = candidate
            null
        }
        return found ?: LxResolvedAudio(ok = false, error = lastErr)
    }

    fun resolveMusicUrl(
        meta: LxTrackMeta,
        preferredQualityKey: String = "high",
    ): LxResolvedAudio = resolveDirectMusicUrl(
        meta = meta,
        preferredQualityKey = preferredQualityKey,
        deadlineMs = System.currentTimeMillis() + 12_000L,
    )

    fun resolveMusicUrlValidated(
        meta: LxTrackMeta,
        preferredQualityKey: String = "high",
        deadlineMs: Long = System.currentTimeMillis() + 12_000L,
        failedSourceQualities: Set<String> = emptySet(),
        validator: (LxResolvedAudio) -> String?,
    ): String {
        val enabled = _state.value.enabledSources()
        if (enabled.isEmpty()) {
            return "尚未导入或启用任何落雪音源"
        }

        val qualityChain = buildQualityChain(preferredQualityKey)
        val errors = ArrayList<String>()
        var skippedCooldownCount = 0

        for (source in enabled) {
            if (System.currentTimeMillis() >= deadlineMs) {
                errors.add("音源解析已达上限，快速回退")
                break
            }

            val cap = source.capabilityFor(meta.platform) ?: continue
            if (!cap.supportsMusicUrl()) continue

            if (isInCooldown(source.id)) {
                skippedCooldownCount += 1
                val reason = sourceCooldownReason[source.id].orEmpty()
                errors.add("${source.name}: 冷却跳过($reason)")
                continue
            }

            val runtime = getOrCreateRuntime(source)
            if (runtime == null) {
                errors.add("${source.name}: 初始化失败")
                continue
            }
            scheduleIdleRelease()

            val allowedQualities = if (cap.qualities.isNotEmpty()) {
                val filtered = qualityChain.filter { q -> cap.qualities.any { it.equals(q, ignoreCase = true) } }
                if (filtered.isNotEmpty()) filtered else cap.qualities
            } else {
                qualityChain
            }

            val musicInfoJson = meta.toLxMusicInfoJson(allowedQualities)
            for (q in allowedQualities) {
                val attemptKey = "${source.id}:${meta.platform}:$q"
                if (attemptKey in failedSourceQualities) continue

                val remainingMs = deadlineMs - System.currentTimeMillis()
                if (remainingMs < 1000L) {
                    errors.add("解析已达上限")
                    break
                }
                val perCallTimeout = remainingMs.coerceIn(2500L, 8000L)
                val res = runtime.requestMusicUrl(
                    platform = meta.platform,
                    quality = q,
                    musicInfoJson = musicInfoJson,
                    timeoutMs = perCallTimeout,
                )
                val url = res.getOrNull()
                if (!url.isNullOrBlank()) {
                    val host = runCatching { URI(url).host.orEmpty() }.getOrDefault("")
                    val ext = inferExtFromUrlAndQuality(url, q)
                    val candidate = LxResolvedAudio(
                        ok = true,
                        url = url,
                        headers = defaultHeadersForPlatform(meta.platform),
                        format = ext,
                        quality = q,
                        bitrate = bitrateForQuality(q),
                        isLossless = q.startsWith("flac", ignoreCase = true) || ext == "flac",
                        platform = meta.platform,
                        sourceId = source.id,
                        sourceName = source.name,
                    )
                    val rejectReason = validator(candidate)
                    if (rejectReason == null) {
                        sourceCooldownUntilMs.remove(source.id)
                        sourceCooldownReason.remove(source.id)
                        markSourceStatus(source.id, "ready", "")
                        appendLog("[${source.name}/${meta.platform}/$q] 直连 -> $host")
                        return ""
                    } else {
                        appendLog("[${source.name}/${meta.platform}/$q] ($host) 失败: $rejectReason")
                        errors.add("${source.name}($q): $rejectReason")
                        if (isHostLevelOutageError(rejectReason)) {
                            tripCircuitBreaker(source, rejectReason)
                            break
                        }
                    }
                } else {
                    val errText = res.exceptionOrNull()?.message ?: "取链失败"
                    appendLog("[${source.name}/${meta.platform}/$q] $errText")
                    errors.add("${source.name}($q): $errText")
                    if (isHostLevelOutageError(errText)) {
                        tripCircuitBreaker(source, errText)
                        break
                    }
                }
            }
        }

        if (errors.isEmpty() && skippedCooldownCount > 0) {
            return "音源源站失联冷却中，点播放可重试"
        }
        return errors.lastOrNull() ?: "当前启用音源不支持平台 ${meta.platform.uppercase()}"
    }

    private fun getOrCreateRuntime(record: LxSourceRecord): LxScriptRuntime? {
        runtimeCache[record.id]?.let { return it }
        val ctx = appContext ?: return null
        val file = File(getSourcesDir(ctx), record.fileName)
        if (!file.isFile) {
            markSourceStatus(record.id, "error", "脚本文件丢失")
            return null
        }
        val raw = runCatching { file.readText(StandardCharsets.UTF_8) }.getOrElse {
            markSourceStatus(record.id, "error", "读取脚本失败")
            return null
        }
        val header = LxScriptHeader(
            name = record.name,
            description = record.description,
            version = record.version,
            author = record.author,
            homepage = record.homepage,
        )
        val rt = LxScriptRuntime(
            appContext = ctx,
            sourceId = record.id,
            scriptHeader = header,
            rawScript = raw,
            onLog = { appendLog(it) },
        )
        val initRes = rt.initialize(timeoutMs = 7000L)
        if (!initRes.ok) {
            rt.destroy()
            markSourceStatus(record.id, "error", initRes.error)
            return null
        }
        markSourceStatus(record.id, "ready", "", initRes.capabilities)
        runtimeCache[record.id] = rt
        _state.update { it.copy(engineLoaded = true) }
        return rt
    }

    private fun markSourceStatus(
        sourceId: String,
        status: String,
        lastError: String,
        updatedCaps: List<LxPlatformCapability>? = null,
    ) {
        val ctx = appContext ?: return
        val updated = _state.value.sources.map { rec ->
            if (rec.id == sourceId) {
                rec.copy(
                    status = status,
                    lastError = lastError,
                    capabilities = updatedCaps?.takeIf { it.isNotEmpty() } ?: rec.capabilities,
                )
            } else {
                rec
            }
        }
        saveIndexLocked(ctx, updated)
        _state.update { it.copy(sources = updated, recentLogs = snapshotLogs()) }
    }

    private fun buildQualityChain(preferredKey: String): List<String> {
        return when (preferredKey.lowercase()) {
            "lossless", "auto" -> listOf("flac24bit", "flac", "320k", "128k")
            "standard" -> listOf("128k", "320k")
            else -> listOf("320k", "flac", "128k")
        }
    }

    private fun inferExtFromUrlAndQuality(url: String, quality: String): String {
        val cleanPath = url.substringBefore('?').lowercase()
        return when {
            cleanPath.endsWith(".flac") || quality.startsWith("flac", ignoreCase = true) -> "flac"
            cleanPath.endsWith(".m4a") || cleanPath.endsWith(".mp4") -> "m4a"
            cleanPath.endsWith(".aac") -> "aac"
            cleanPath.endsWith(".ogg") -> "ogg"
            cleanPath.endsWith(".wav") -> "wav"
            else -> "mp3"
        }
    }

    private fun bitrateForQuality(quality: String): Long {
        return when (quality.lowercase()) {
            "flac24bit" -> 1_800_000L
            "flac" -> 960_000L
            "320k" -> 320_000L
            else -> 128_000L
        }
    }

    private fun defaultHeadersForPlatform(platform: String): Map<String, String> {
        return when (platform.lowercase()) {
            "tx" -> mapOf("Referer" to "https://y.qq.com/")
            "wy" -> mapOf("Referer" to "https://music.163.com/")
            "kw" -> mapOf("Referer" to "https://www.kuwo.cn/")
            "kg" -> mapOf("Referer" to "https://www.kugou.com/")
            "mg" -> mapOf("Referer" to "https://music.migu.cn/")
            else -> emptyMap()
        }
    }

    private fun reindexPriorities(list: List<LxSourceRecord>): List<LxSourceRecord> =
        list.mapIndexed { idx, rec -> rec.copy(priority = idx) }

    private fun loadIndexLocked(context: Context): List<LxSourceRecord> {
        val dir = getSourcesDir(context)
        val file = File(dir, INDEX_FILE)
        if (!file.isFile) return emptyList()
        val raw = runCatching { file.readText(StandardCharsets.UTF_8) }.getOrNull() ?: return emptyList()
        val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        val list = ArrayList<LxSourceRecord>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val rec = LxSourceRecord.fromJson(obj) ?: continue
            if (File(dir, rec.fileName).isFile) {
                list.add(rec)
            }
        }
        return list.sortedBy { it.priority }
    }

    @Synchronized
    private fun saveIndexLocked(context: Context, list: List<LxSourceRecord>) {
        val dir = getSourcesDir(context)
        val arr = JSONArray()
        for (rec in list) arr.put(rec.toJson())
        val tmp = File(dir, "index.json.tmp")
        val target = File(dir, INDEX_FILE)
        runCatching {
            tmp.writeText(arr.toString(), StandardCharsets.UTF_8)
            if (!tmp.renameTo(target)) {
                target.writeText(arr.toString(), StandardCharsets.UTF_8)
                tmp.delete()
            }
        }
    }

    fun appendLog(msg: String) {
        synchronized(logLock) {
            logRing.addFirst(msg.take(200))
            while (logRing.size > 40) {
                logRing.removeLast()
            }
        }
        _state.update { it.copy(recentLogs = snapshotLogs()) }
    }

    private fun snapshotLogs(): List<String> = synchronized(logLock) { logRing.toList() }

    private fun sha256Hex(text: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(StandardCharsets.UTF_8))
        return digest.joinToString("") { b -> "%02x".format(b) }
    }
}
