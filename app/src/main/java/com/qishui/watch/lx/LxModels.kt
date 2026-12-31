package com.qishui.watch.lx

import org.json.JSONArray
import org.json.JSONObject

enum class LxRoutePolicy(val key: String, val label: String, val shortLabel: String) {
    AUTO_FALLBACK("auto_fallback", "官方优先·试听自动换源", "自动换源"),
    LX_FIRST("lx_first", "落雪自定义源优先", "落雪优先"),
    SODA_ONLY("soda_only", "仅汽水官方源", "仅官方");

    fun next(): LxRoutePolicy {
        val list = entries
        return list[(ordinal + 1) % list.size]
    }

    companion object {
        fun fromKey(key: String?): LxRoutePolicy {
            return entries.firstOrNull { it.key == key } ?: AUTO_FALLBACK
        }
    }
}

enum class LxPlatform(val code: String, val displayName: String, val shortTag: String) {
    TX("tx", "QQ音乐", "QQ"),
    WY("wy", "网易云", "网易"),
    KW("kw", "酷我", "酷我"),
    KG("kg", "酷狗", "酷狗"),
    MG("mg", "咪咕", "咪咕");

    companion object {
        val DEFAULT_PRIORITY: List<String> = listOf("tx", "wy", "kw", "kg", "mg")

        fun fromCode(code: String?): LxPlatform? {
            val c = code?.trim()?.lowercase().orEmpty()
            return entries.firstOrNull { it.code == c }
        }

        fun labelOf(code: String?): String {
            return fromCode(code)?.shortTag ?: code?.uppercase().orEmpty()
        }
    }
}

data class LxPlatformCapability(
    val code: String,
    val name: String,
    val actions: List<String> = listOf("musicUrl"),
    val qualities: List<String> = listOf("128k", "320k"),
) {
    fun supportsMusicUrl(): Boolean = actions.isEmpty() || actions.any { it.equals("musicUrl", ignoreCase = true) }

    fun toJson(): JSONObject = JSONObject().apply {
        put("code", code)
        put("name", name)
        put("actions", JSONArray(actions))
        put("qualities", JSONArray(qualities))
    }

    companion object {
        fun fromJson(obj: JSONObject): LxPlatformCapability {
            val actions = ArrayList<String>()
            val aArr = obj.optJSONArray("actions")
            if (aArr != null) {
                for (i in 0 until aArr.length()) {
                    val v = aArr.optString(i, "").trim()
                    if (v.isNotEmpty()) actions.add(v)
                }
            }
            val qualities = ArrayList<String>()
            val qArr = obj.optJSONArray("qualities")
            if (qArr != null) {
                for (i in 0 until qArr.length()) {
                    val v = qArr.optString(i, "").trim()
                    if (v.isNotEmpty()) qualities.add(v)
                }
            }
            return LxPlatformCapability(
                code = obj.optString("code", "").trim().lowercase(),
                name = obj.optString("name", "").trim(),
                actions = if (actions.isEmpty()) listOf("musicUrl") else actions,
                qualities = qualities,
            )
        }
    }
}

data class LxScriptHeader(
    val name: String = "",
    val description: String = "",
    val version: String = "",
    val author: String = "",
    val homepage: String = "",
)

data class LxSourceRecord(
    val id: String,
    val fileName: String,
    val sha256: String,
    val name: String,
    val description: String = "",
    val version: String = "",
    val author: String = "",
    val homepage: String = "",
    val enabled: Boolean = true,
    val priority: Int = 0,
    val capabilities: List<LxPlatformCapability> = emptyList(),
    val status: String = "ready",
    val lastError: String = "",
    val updateLog: String = "",
    val importedAt: Long = 0L,
) {
    fun supportedPlatformCodes(): List<String> =
        capabilities.filter { it.supportsMusicUrl() && it.code != "local" }.map { it.code }

    fun capabilityFor(platformCode: String): LxPlatformCapability? =
        capabilities.firstOrNull { it.code.equals(platformCode, ignoreCase = true) }

    fun platformBadgesSummary(): String {
        val codes = supportedPlatformCodes()
        if (codes.isEmpty()) return "未声明平台"
        return codes.joinToString(" · ") { it.uppercase() }
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("file_name", fileName)
        put("sha256", sha256)
        put("name", name)
        put("description", description)
        put("version", version)
        put("author", author)
        put("homepage", homepage)
        put("enabled", enabled)
        put("priority", priority)
        val capArr = JSONArray()
        for (c in capabilities) capArr.put(c.toJson())
        put("capabilities", capArr)
        put("status", status)
        put("last_error", lastError)
        put("update_log", updateLog)
        put("imported_at", importedAt)
    }

    companion object {
        fun fromJson(obj: JSONObject): LxSourceRecord? {
            val id = obj.optString("id", "").trim()
            val fileName = obj.optString("file_name", "").trim()
            if (id.isEmpty() || fileName.isEmpty()) return null
            val caps = ArrayList<LxPlatformCapability>()
            val capArr = obj.optJSONArray("capabilities")
            if (capArr != null) {
                for (i in 0 until capArr.length()) {
                    val item = capArr.optJSONObject(i) ?: continue
                    val cap = LxPlatformCapability.fromJson(item)
                    if (cap.code.isNotEmpty()) caps.add(cap)
                }
            }
            return LxSourceRecord(
                id = id,
                fileName = fileName,
                sha256 = obj.optString("sha256", ""),
                name = obj.optString("name", "未命名音源"),
                description = obj.optString("description", ""),
                version = obj.optString("version", ""),
                author = obj.optString("author", ""),
                homepage = obj.optString("homepage", ""),
                enabled = obj.optBoolean("enabled", true),
                priority = obj.optInt("priority", 0),
                capabilities = caps,
                status = obj.optString("status", "idle"),
                lastError = obj.optString("last_error", ""),
                updateLog = obj.optString("update_log", ""),
                importedAt = obj.optLong("imported_at", 0L),
            )
        }
    }
}

data class LxTrackMeta(
    val platform: String,
    val songmid: String,
    val id: String = "",
    val name: String = "",
    val singer: String = "",
    val albumName: String = "",
    val albumMid: String = "",
    val albumId: String = "",
    val strMediaMid: String = "",
    val hash: String = "",
    val copyrightId: String = "",
    val durationMs: Long = 0L,
    val coverUrl: String = "",
    val score: Int = 0,
) {
    fun uniqueTrackId(): String = "lx_${platform}_${songmid.ifBlank { hash.ifBlank { id } }}"

    fun formattedInterval(): String {
        if (durationMs <= 0L) return "00:00"
        val sec = durationMs / 1000L
        return "%02d:%02d".format(sec / 60L, sec % 60L)
    }

    /**
     * 1:1 对齐 lx-music-compose `UserApiSourceBridge.buildMusicInfoJson`：
     * - meta.qualitys[] 与 meta._qualitys{} 均携带 hash 字段（众多社区落雪脚本强依赖）
     * - 顶层同时暴露 songmid / hash / strMediaMid / albumMid / copyrightId，兼顾新旧 v1/v2 脚本
     */
    fun toLxMusicInfoJson(qualities: List<String> = listOf("128k", "320k", "flac", "flac24bit")): JSONObject {
        val effectiveSongId = songmid.ifBlank { hash.ifBlank { copyrightId.ifBlank { id } } }
        val effectiveHash = hash.ifBlank { effectiveSongId }
        val effectiveQualities = if (qualities.isEmpty()) listOf("128k", "320k", "flac") else qualities

        val typesArr = JSONArray()
        val typesMap = JSONObject()
        for (q in effectiveQualities) {
            typesArr.put(JSONObject().apply {
                put("type", q)
                put("size", "")
                put("hash", effectiveHash)
            })
            typesMap.put(q, JSONObject().apply {
                put("size", "")
                put("hash", effectiveHash)
            })
        }

        val extraObj = JSONObject().apply {
            if (strMediaMid.isNotBlank()) put("strMediaMid", strMediaMid)
            if (albumMid.isNotBlank()) put("albumMid", albumMid)
            if (hash.isNotBlank()) put("hash", hash)
            if (copyrightId.isNotBlank()) put("copyrightId", copyrightId)
        }

        val metaObj = JSONObject().apply {
            put("songId", effectiveSongId)
            put("albumName", albumName)
            if (coverUrl.isNotBlank()) put("picUrl", coverUrl)
            if (albumId.isNotBlank()) put("albumId", albumId)
            put("qualitys", typesArr)
            put("_qualitys", typesMap)
            if (extraObj.length() > 0) put("extra", extraObj)
            if (strMediaMid.isNotBlank()) put("strMediaMid", strMediaMid)
            if (albumMid.isNotBlank()) put("albumMid", albumMid)
            if (hash.isNotBlank()) put("hash", hash)
            if (copyrightId.isNotBlank()) put("copyrightId", copyrightId)
        }

        return JSONObject().apply {
            put("id", id.ifBlank { "${platform}_$effectiveSongId" })
            put("name", name)
            put("singer", singer)
            put("source", platform)
            put("interval", formattedInterval())
            put("songmid", effectiveSongId)
            put("hash", effectiveHash)
            put("albumName", albumName)
            if (albumMid.isNotBlank()) put("albumMid", albumMid)
            if (albumId.isNotBlank()) put("albumId", albumId)
            if (coverUrl.isNotBlank()) put("img", coverUrl)
            if (strMediaMid.isNotBlank()) put("strMediaMid", strMediaMid)
            if (copyrightId.isNotBlank()) put("copyrightId", copyrightId)
            put("types", typesArr)
            put("_types", typesMap)
            put("meta", metaObj)
        }
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("platform", platform)
        put("songmid", songmid)
        put("id", id)
        put("name", name)
        put("singer", singer)
        put("album_name", albumName)
        put("album_mid", albumMid)
        put("album_id", albumId)
        put("str_media_mid", strMediaMid)
        put("hash", hash)
        put("copyright_id", copyrightId)
        put("duration_ms", durationMs)
        put("cover_url", coverUrl)
        put("score", score)
    }

    companion object {
        fun fromJson(obj: JSONObject): LxTrackMeta? {
            val platform = obj.optString("platform", "").trim().lowercase()
            val songmid = obj.optString("songmid", "").trim()
            val hash = obj.optString("hash", "").trim()
            val cid = obj.optString("copyright_id", "").trim()
            val id = obj.optString("id", "").trim()
            if (platform.isEmpty() || (songmid.isEmpty() && hash.isEmpty() && cid.isEmpty() && id.isEmpty())) {
                return null
            }
            return LxTrackMeta(
                platform = platform,
                songmid = songmid.ifBlank { hash.ifBlank { cid.ifBlank { id } } },
                id = id,
                name = obj.optString("name", ""),
                singer = obj.optString("singer", ""),
                albumName = obj.optString("album_name", ""),
                albumMid = obj.optString("album_mid", ""),
                albumId = obj.optString("album_id", ""),
                strMediaMid = obj.optString("str_media_mid", ""),
                hash = hash,
                copyrightId = cid,
                durationMs = obj.optLong("duration_ms", 0L),
                coverUrl = obj.optString("cover_url", ""),
                score = obj.optInt("score", 0),
            )
        }

        fun fromJsonString(raw: String): LxTrackMeta? {
            if (raw.isBlank()) return null
            return runCatching { fromJson(JSONObject(raw)) }.getOrNull()
        }
    }
}

data class LxResolvedAudio(
    val ok: Boolean,
    val url: String = "",
    val headers: Map<String, String> = emptyMap(),
    val format: String = "mp3",
    val quality: String = "320k",
    val bitrate: Long = 320_000L,
    val isLossless: Boolean = false,
    val platform: String = "",
    val sourceId: String = "",
    val sourceName: String = "",
    val error: String = "",
)

data class LxImportOneResult(
    val ok: Boolean,
    val record: LxSourceRecord? = null,
    val duplicate: Boolean = false,
    val message: String = "",
)

data class LxBatchImportResult(
    val importedCount: Int = 0,
    val duplicateCount: Int = 0,
    val failedCount: Int = 0,
    val summary: String = "",
)

data class LxManagerState(
    val sources: List<LxSourceRecord> = emptyList(),
    val routePolicy: LxRoutePolicy = LxRoutePolicy.AUTO_FALLBACK,
    val recentLogs: List<String> = emptyList(),
    val engineLoaded: Boolean = false,
) {
    fun enabledSources(): List<LxSourceRecord> =
        sources.filter { it.enabled }.sortedBy { it.priority }

    fun activePlatformCodes(): List<String> {
        val set = LinkedHashSet<String>()
        for (src in enabledSources()) {
            for (code in src.supportedPlatformCodes()) {
                set.add(code)
            }
        }
        return set.toList()
    }
}
