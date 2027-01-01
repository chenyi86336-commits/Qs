package com.qishui.watch.state

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

data class RankedStatItem(
    val title: String,
    val subtitle: String = "",
    val playCount: Int = 0,
    val listenSeconds: Long = 0L,
)

data class DailyStatPoint(
    val dateKey: String,
    val dayLabel: String,
    val seconds: Long,
)

data class ListeningStatsSnapshot(
    val totalListenSeconds: Long = 0L,
    val todayListenSeconds: Long = 0L,
    val totalPlays: Int = 0,
    val topTracks: List<RankedStatItem> = emptyList(),
    val topArtists: List<RankedStatItem> = emptyList(),
    val last7Days: List<DailyStatPoint> = emptyList(),
)

object ListeningStatsStore {
    private const val PREF_NAME = "qishui_listening_stats_v1"
    private const val KEY_JSON = "stats_payload"

    private val _state = MutableStateFlow(ListeningStatsSnapshot())
    val state: StateFlow<ListeningStatsSnapshot> = _state.asStateFlow()

    @Volatile
    private var appContext: Context? = null

    private var totalSeconds: Long = 0L
    private var totalPlays: Int = 0
    private val dailySeconds = LinkedHashMap<String, Long>()
    private val trackMap = LinkedHashMap<String, RankedStatItem>()
    private val artistMap = LinkedHashMap<String, RankedStatItem>()
    private var lastPersistMs: Long = 0L

    private fun formatDateKey(date: Date): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(date)
    private fun todayKey(): String = formatDateKey(Date())

    private fun buildLast7Days(): List<DailyStatPoint> {
        val cal = Calendar.getInstance()
        val weekLabels = arrayOf("日", "一", "二", "三", "四", "五", "六")
        val list = ArrayList<DailyStatPoint>(7)
        cal.add(Calendar.DAY_OF_YEAR, -6)
        for (i in 0 until 7) {
            val key = formatDateKey(cal.time)
            val label = if (i == 6) "今" else weekLabels[(cal.get(Calendar.DAY_OF_WEEK) - 1).coerceIn(0, 6)]
            list.add(DailyStatPoint(key, label, dailySeconds[key] ?: 0L))
            cal.add(Calendar.DAY_OF_YEAR, 1)
        }
        return list
    }

    @Synchronized
    fun init(context: Context) {
        val ctx = context.applicationContext
        if (appContext != null) return
        appContext = ctx
        val raw = ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).getString(KEY_JSON, null)
        if (!raw.isNullOrBlank()) {
            runCatching { loadFromJson(JSONObject(raw)) }
        }
        publish()
    }

    @Synchronized
    fun recordPlayStart(trackId: String, name: String, artist: String) {
        if (name.isBlank()) return
        totalPlays += 1
        val tKey = trackId.ifBlank { "$name|$artist" }
        val prevT = trackMap[tKey]
        trackMap[tKey] = RankedStatItem(
            title = name,
            subtitle = artist.ifBlank { "未知歌手" },
            playCount = (prevT?.playCount ?: 0) + 1,
            listenSeconds = prevT?.listenSeconds ?: 0L,
        )
        val cleanArtist = artist.trim().ifBlank { "未知歌手" }
        val prevA = artistMap[cleanArtist]
        artistMap[cleanArtist] = RankedStatItem(
            title = cleanArtist,
            playCount = (prevA?.playCount ?: 0) + 1,
            listenSeconds = prevA?.listenSeconds ?: 0L,
        )
        trimMaps()
        persist(force = true)
        publish()
    }

    @Synchronized
    fun recordListenDelta(trackId: String, name: String, artist: String, deltaSec: Long) {
        if (deltaSec <= 0L || deltaSec > 120L) return
        totalSeconds += deltaSec
        val day = todayKey()
        dailySeconds[day] = (dailySeconds[day] ?: 0L) + deltaSec
        while (dailySeconds.size > 30) {
            val oldest = dailySeconds.keys.firstOrNull() ?: break
            dailySeconds.remove(oldest)
        }
        if (name.isNotBlank()) {
            val tKey = trackId.ifBlank { "$name|$artist" }
            val prevT = trackMap[tKey]
            trackMap[tKey] = RankedStatItem(
                title = name,
                subtitle = artist.ifBlank { "未知歌手" },
                playCount = prevT?.playCount ?: 1,
                listenSeconds = (prevT?.listenSeconds ?: 0L) + deltaSec,
            )
            val cleanArtist = artist.trim().ifBlank { "未知歌手" }
            val prevA = artistMap[cleanArtist]
            artistMap[cleanArtist] = RankedStatItem(
                title = cleanArtist,
                playCount = prevA?.playCount ?: 1,
                listenSeconds = (prevA?.listenSeconds ?: 0L) + deltaSec,
            )
        }
        persist(force = false)
        publish()
    }

    @Synchronized
    fun clear() {
        totalSeconds = 0L
        totalPlays = 0
        dailySeconds.clear()
        trackMap.clear()
        artistMap.clear()
        persist(force = true)
        publish()
    }

    @Synchronized
    fun exportReport(context: Context): Result<String> {
        return runCatching {
            val mediaBase = context.externalMediaDirs.firstOrNull() ?: context.getExternalFilesDir(null) ?: context.filesDir
            val outDir = File(mediaBase, "stats").apply { mkdirs() }
            val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
            val outFile = File(outDir, "qishui_stats_$stamp.json")
            outFile.writeText(buildJson().toString(2), Charsets.UTF_8)
            outFile.absolutePath
        }
    }

    private fun trimMaps() {
        if (trackMap.size > 80) {
            val keep = trackMap.entries.sortedByDescending { it.value.playCount * 60L + it.value.listenSeconds }.take(60)
            trackMap.clear()
            for ((k, v) in keep) trackMap[k] = v
        }
        if (artistMap.size > 60) {
            val keep = artistMap.entries.sortedByDescending { it.value.playCount * 60L + it.value.listenSeconds }.take(40)
            artistMap.clear()
            for ((k, v) in keep) artistMap[k] = v
        }
    }

    private fun buildJson(): JSONObject {
        val root = JSONObject()
        root.put("total_seconds", totalSeconds)
        root.put("total_plays", totalPlays)
        val daysObj = JSONObject()
        for ((k, v) in dailySeconds) daysObj.put(k, v)
        root.put("daily_seconds", daysObj)

        val tracksArr = JSONArray()
        for ((k, v) in trackMap) {
            tracksArr.put(JSONObject().apply {
                put("k", k); put("title", v.title); put("sub", v.subtitle)
                put("plays", v.playCount); put("sec", v.listenSeconds)
            })
        }
        root.put("tracks", tracksArr)

        val artistsArr = JSONArray()
        for ((k, v) in artistMap) {
            artistsArr.put(JSONObject().apply {
                put("k", k); put("title", v.title); put("plays", v.playCount); put("sec", v.listenSeconds)
            })
        }
        root.put("artists", artistsArr)
        return root
    }

    private fun loadFromJson(root: JSONObject) {
        totalSeconds = root.optLong("total_seconds", 0L).coerceAtLeast(0L)
        totalPlays = root.optInt("total_plays", 0).coerceAtLeast(0)
        dailySeconds.clear()
        root.optJSONObject("daily_seconds")?.let { daysObj ->
            val it = daysObj.keys()
            while (it.hasNext()) {
                val k = it.next()
                dailySeconds[k] = daysObj.optLong(k, 0L)
            }
        }
        trackMap.clear()
        root.optJSONArray("tracks")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val k = o.optString("k")
                if (k.isNotBlank()) {
                    trackMap[k] = RankedStatItem(o.optString("title"), o.optString("sub"), o.optInt("plays"), o.optLong("sec"))
                }
            }
        }
        artistMap.clear()
        root.optJSONArray("artists")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val k = o.optString("k")
                if (k.isNotBlank()) {
                    artistMap[k] = RankedStatItem(o.optString("title"), "", o.optInt("plays"), o.optLong("sec"))
                }
            }
        }
    }

    private fun persist(force: Boolean) {
        val now = System.currentTimeMillis()
        if (!force && now - lastPersistMs < 10_000L) return
        lastPersistMs = now
        val ctx = appContext ?: return
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_JSON, buildJson().toString())
            .apply()
    }

    private fun publish() {
        val topT = trackMap.values.sortedByDescending { it.playCount * 100L + it.listenSeconds }.take(10)
        val topA = artistMap.values.sortedByDescending { it.listenSeconds + it.playCount * 60L }.take(8)
        _state.value = ListeningStatsSnapshot(
            totalListenSeconds = totalSeconds,
            todayListenSeconds = dailySeconds[todayKey()] ?: 0L,
            totalPlays = totalPlays,
            topTracks = topT,
            topArtists = topA,
            last7Days = buildLast7Days(),
        )
    }

    fun formatDurationReadable(sec: Long): String {
        if (sec < 60L) return "${sec}秒"
        val mins = sec / 60L
        if (mins < 60L) return "${mins}分钟"
        val hrs = mins / 60L
        val remMin = mins % 60L
        return if (remMin == 0L) "${hrs}小时" else "${hrs}时${remMin}分"
    }
}
