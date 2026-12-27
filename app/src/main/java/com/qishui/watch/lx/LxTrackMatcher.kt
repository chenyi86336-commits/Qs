package com.qishui.watch.lx

import android.content.Context
import java.io.File
import java.nio.charset.StandardCharsets
import kotlin.math.abs
import org.json.JSONArray
import org.json.JSONObject

data class LxMatchOutcome(
    val candidates: List<LxTrackMeta> = emptyList(),
    val selectedIndex: Int = 0,
    val fromCache: Boolean = false,
) {
    val selected: LxTrackMeta?
        get() = candidates.getOrNull(selectedIndex) ?: candidates.firstOrNull()
}

/**
 * 汽水曲目 -> 落雪跨平台曲目 100 分制智能映射引擎：
 * - 歌名匹配 (40分) + 歌手交集 (30分) + 时长硬校验 (25分) + 版本词防误匹 (+5/-35分)
 * - 合格线 >= 68 分，保留 Top-3 候选持久化至 filesDir/lx_match_cache.json（LRU 500 条）
 * - 支持用户在播放页一键「换版本」切换第 2/3 候选并置顶覆盖缓存
 */
object LxTrackMatcher {
    private const val CACHE_FILE = "lx_match_cache.json"
    private const val MAX_CACHE_SIZE = 500
    private const val MIN_ACCEPT_SCORE = 68

    private val VERSION_PENALTY_KEYWORDS = listOf(
        "live", "dj", "remix", "翻唱", "伴奏", "纯音乐", "instrumental",
        "karaoke", "ktv", "慢摇", "加速", "降调", "cover", "demo", "演唱会", "现场",
    )

    @Volatile
    private var appContext: Context? = null
    private val cacheLock = Any()
    private val cacheMap = LinkedHashMap<String, List<LxTrackMeta>>(64, 0.75f, true)
    @Volatile
    private var loaded = false

    fun init(context: Context) {
        appContext = context.applicationContext
        ensureLoaded()
    }

    fun matchTrack(
        sodaTrackId: String,
        name: String,
        artist: String,
        durationMs: Long,
        allowedPlatforms: List<String>,
        candidateRank: Int = 0,
        forceRefresh: Boolean = false,
    ): LxMatchOutcome {
        ensureLoaded()
        val tid = sodaTrackId.trim()
        val cleanPlatforms = allowedPlatforms
            .map { it.trim().lowercase() }
            .filter { LxPlatform.fromCode(it) != null }
            .distinct()
        if (cleanPlatforms.isEmpty() || name.isBlank()) {
            return LxMatchOutcome()
        }

        if (!forceRefresh && tid.isNotEmpty()) {
            val cached = synchronized(cacheLock) { cacheMap[tid] }
            if (!cached.isNullOrEmpty()) {
                val usable = cached.filter { it.platform in cleanPlatforms }
                if (usable.isNotEmpty()) {
                    val idx = candidateRank.coerceIn(0, usable.lastIndex)
                    return LxMatchOutcome(candidates = usable, selectedIndex = idx, fromCache = true)
                }
            }
        }

        val primaryArtist = splitArtists(artist).firstOrNull().orEmpty()
        val query = if (primaryArtist.isNotBlank()) "$name $primaryArtist" else name
        val rawPool = LxSearchClient.searchAggregated(
            keyword = query,
            platforms = cleanPlatforms,
            perPlatformLimit = 6,
        )
        if (rawPool.isEmpty()) return LxMatchOutcome()

        val scored = rawPool
            .map { cand ->
                val sc = computeMatchScore(
                    targetName = name,
                    targetArtist = artist,
                    targetDurationMs = durationMs,
                    cand = cand,
                )
                cand.copy(score = sc)
            }
            .filter { it.score >= MIN_ACCEPT_SCORE }
            .sortedWith(
                compareByDescending<LxTrackMeta> { it.score }
                    .thenBy { cleanPlatforms.indexOf(it.platform).let { p -> if (p < 0) 99 else p } }
            )
            .take(3)

        if (scored.isEmpty()) return LxMatchOutcome()

        if (tid.isNotEmpty()) {
            synchronized(cacheLock) {
                cacheMap[tid] = scored
                while (cacheMap.size > MAX_CACHE_SIZE) {
                    val eldest = cacheMap.keys.firstOrNull() ?: break
                    cacheMap.remove(eldest)
                }
                persistLocked()
            }
        }

        val idx = candidateRank.coerceIn(0, scored.lastIndex)
        return LxMatchOutcome(candidates = scored, selectedIndex = idx, fromCache = false)
    }

    fun getCachedCandidates(sodaTrackId: String): List<LxTrackMeta> {
        ensureLoaded()
        return synchronized(cacheLock) { cacheMap[sodaTrackId.trim()].orEmpty() }
    }

    fun pinCandidate(sodaTrackId: String, selectedMeta: LxTrackMeta) {
        ensureLoaded()
        val tid = sodaTrackId.trim()
        if (tid.isEmpty()) return
        synchronized(cacheLock) {
            val existing = cacheMap[tid].orEmpty()
            val reordered = listOf(selectedMeta) + existing.filterNot {
                it.platform == selectedMeta.platform && it.songmid == selectedMeta.songmid
            }
            cacheMap[tid] = reordered.take(3)
            persistLocked()
        }
    }

    internal fun computeMatchScore(
        targetName: String,
        targetArtist: String,
        targetDurationMs: Long,
        cand: LxTrackMeta,
    ): Int {
        var score = 0

        // 1. 歌名匹配（40 分）
        val tClean = cleanTitle(targetName)
        val cClean = cleanTitle(cand.name)
        score += when {
            tClean.isNotEmpty() && tClean == cClean -> 40
            tClean.isNotEmpty() && (cClean.contains(tClean) || tClean.contains(cClean)) -> 28
            else -> {
                val overlap = charOverlapRatio(tClean, cClean)
                (overlap * 24f).toInt()
            }
        }

        // 2. 歌手交集（30 分）
        val tArtists = splitArtists(targetArtist)
        val cArtists = splitArtists(cand.singer)
        if (tArtists.isNotEmpty() && cArtists.isNotEmpty()) {
            var matched = 0
            for (ta in tArtists) {
                if (cArtists.any { ca -> ca == ta || ca.contains(ta) || ta.contains(ca) }) {
                    matched += 1
                }
            }
            score += ((matched.toFloat() / tArtists.size.toFloat()) * 30f).toInt().coerceIn(0, 30)
        } else {
            score += 12
        }

        // 3. 时长差硬校验（25 分）
        if (targetDurationMs > 15_000L && cand.durationMs > 15_000L) {
            val diffSec = abs(targetDurationMs - cand.durationMs) / 1000L
            score += when {
                diffSec <= 3L -> 25
                diffSec <= 6L -> 18
                diffSec <= 12L -> 8
                else -> -12
            }
        } else {
            score += 14
        }

        // 4. 版本词防误匹（+5 / -35 分）
        val targetLower = targetName.lowercase()
        val candLower = cand.name.lowercase()
        var mismatchedVersion = false
        for (kw in VERSION_PENALTY_KEYWORDS) {
            val inCand = candLower.contains(kw)
            val inTarget = targetLower.contains(kw)
            if (inCand && !inTarget) {
                mismatchedVersion = true
                break
            }
        }
        score += if (mismatchedVersion) -35 else 5

        return score.coerceIn(0, 100)
    }

    private fun cleanTitle(raw: String): String {
        val noBrackets = raw
            .replace(Regex("""\([^)]*\)"""), "")
            .replace(Regex("""（[^）]*）"""), "")
            .replace(Regex("""\[[^\]]*]"""), "")
            .replace(Regex("""【[^】]*】"""), "")
        return noBrackets.lowercase()
            .replace(Regex("""[\s\-_·.,，。'"!?！？]+"""), "")
    }

    private fun splitArtists(raw: String): List<String> {
        return raw.lowercase()
            .replace("feat.", "/")
            .replace("ft.", "/")
            .split("/", "、", "&", ",", "，", ";", "；")
            .map { it.replace(Regex("""[\s\-_]+"""), "") }
            .filter { it.isNotEmpty() }
            .distinct()
    }

    private fun charOverlapRatio(a: String, b: String): Float {
        if (a.isEmpty() || b.isEmpty()) return 0f
        val setA = a.toSet()
        val setB = b.toSet()
        val inter = setA.intersect(setB).size
        return inter.toFloat() / maxOf(setA.size, setB.size).toFloat()
    }

    private fun ensureLoaded() {
        if (loaded) return
        val ctx = appContext ?: return
        synchronized(cacheLock) {
            if (loaded) return
            loaded = true
            val file = File(ctx.filesDir, CACHE_FILE)
            if (!file.isFile) return
            val raw = runCatching { file.readText(StandardCharsets.UTF_8) }.getOrNull() ?: return
            val obj = runCatching { JSONObject(raw) }.getOrNull() ?: return
            val keys = obj.keys()
            while (keys.hasNext()) {
                val tid = keys.next()
                val arr = obj.optJSONArray(tid) ?: continue
                val list = ArrayList<LxTrackMeta>(arr.length())
                for (i in 0 until arr.length()) {
                    val itemObj = arr.optJSONObject(i) ?: continue
                    LxTrackMeta.fromJson(itemObj)?.let { list.add(it) }
                }
                if (list.isNotEmpty()) {
                    cacheMap[tid] = list
                }
            }
        }
    }

    private fun persistLocked() {
        val ctx = appContext ?: return
        val obj = JSONObject()
        for ((tid, list) in cacheMap) {
            val arr = JSONArray()
            for (item in list) arr.put(item.toJson())
            obj.put(tid, arr)
        }
        val tmp = File(ctx.filesDir, "$CACHE_FILE.tmp")
        val target = File(ctx.filesDir, CACHE_FILE)
        runCatching {
            tmp.writeText(obj.toString(), StandardCharsets.UTF_8)
            if (!tmp.renameTo(target)) {
                target.writeText(obj.toString(), StandardCharsets.UTF_8)
                tmp.delete()
            }
        }
    }
}
