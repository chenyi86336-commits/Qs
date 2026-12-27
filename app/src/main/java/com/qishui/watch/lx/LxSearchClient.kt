package com.qishui.watch.lx

import android.util.Base64
import java.io.ByteArrayOutputStream
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.json.JSONArray
import org.json.JSONObject

/**
 * 落雪 5 平台（TX / WY / KW / KG / MG）轻量直搜、聚合去重与歌词抓取客户端：
 * - 零额外第三方网络库依赖，纯标准 HttpURLConnection + org.json
 * - 严格按落雪 v2.x 协议填充每个平台所需的 songmid / strMediaMid / hash / copyrightId / albumMid
 */
object LxSearchClient {
    private val searchPool = Executors.newFixedThreadPool(4)

    fun searchAggregated(
        keyword: String,
        platforms: List<String> = LxPlatform.DEFAULT_PRIORITY,
        perPlatformLimit: Int = 8,
    ): List<LxTrackMeta> {
        val kw = keyword.trim()
        if (kw.isEmpty()) return emptyList()
        val effectivePlatforms = platforms
            .map { it.trim().lowercase() }
            .filter { LxPlatform.fromCode(it) != null }
            .distinct()
            .ifEmpty { LxPlatform.DEFAULT_PRIORITY }

        val futures = effectivePlatforms.map { code ->
            code to searchPool.submit(Callable {
                runCatching { searchPlatform(code, kw, perPlatformLimit) }.getOrDefault(emptyList())
            })
        }

        val buckets = ArrayList<List<LxTrackMeta>>()
        for ((_, fut) in futures) {
            val list = runCatching { fut.get(4200L, TimeUnit.MILLISECONDS) }.getOrDefault(emptyList())
            if (list.isNotEmpty()) buckets.add(list)
        }

        // 轮询交错合并 + 按「归一化歌名 + 首位歌手」去重，保证多平台结果均衡
        val merged = ArrayList<LxTrackMeta>()
        val seenKeys = HashSet<String>()
        val maxLen = buckets.maxOfOrNull { it.size } ?: 0
        for (i in 0 until maxLen) {
            for (bucket in buckets) {
                val item = bucket.getOrNull(i) ?: continue
                val dedupKey = "${normalizeKey(item.name)}|${normalizeKey(item.singer.substringBefore('/').substringBefore('、'))}"
                if (seenKeys.add(dedupKey)) {
                    merged.add(item)
                }
            }
        }
        return merged.take(40)
    }

    fun searchPlatform(platformCode: String, keyword: String, limit: Int = 20): List<LxTrackMeta> {
        val kw = keyword.trim()
        if (kw.isEmpty()) return emptyList()
        return when (platformCode.trim().lowercase()) {
            "tx" -> searchTx(kw, limit)
            "wy" -> searchWy(kw, limit)
            "kw" -> searchKw(kw, limit)
            "kg" -> searchKg(kw, limit)
            "mg" -> searchMg(kw, limit)
            else -> emptyList()
        }
    }

    fun fetchPlatformLyrics(meta: LxTrackMeta): String {
        return runCatching {
            when (meta.platform.lowercase()) {
                "tx" -> fetchTxLyrics(meta.songmid)
                "wy" -> fetchWyLyrics(meta.songmid.ifBlank { meta.id })
                "kw" -> fetchKwLyrics(meta.songmid.ifBlank { meta.id })
                "kg" -> fetchKgLyrics(meta.hash.ifBlank { meta.songmid })
                else -> ""
            }
        }.getOrDefault("")
    }

    // ==================== QQ 音乐 (tx) ====================
    private fun searchTx(keyword: String, limit: Int): List<LxTrackMeta> {
        val body = JSONObject().apply {
            put("comm", JSONObject().apply {
                put("ct", "19")
                put("cv", "1859")
                put("uin", "0")
            })
            put("req", JSONObject().apply {
                put("method", "DoSearchForQQMusicDesktop")
                put("module", "music.search.SearchCgiService")
                put("param", JSONObject().apply {
                    put("grp", 1)
                    put("num_per_page", limit.coerceIn(1, 30))
                    put("page_num", 1)
                    put("query", keyword)
                    put("search_type", 0)
                })
            })
        }.toString()

        val raw = httpPost(
            urlStr = "https://u.y.qq.com/cgi-bin/musicu.fcg",
            body = body,
            contentType = "application/json; charset=UTF-8",
            headers = mapOf("Referer" to "https://y.qq.com/"),
        ) ?: return emptyList()

        val root = runCatching { JSONObject(raw) }.getOrNull() ?: return emptyList()
        val list = root
            .optJSONObject("req")
            ?.optJSONObject("data")
            ?.optJSONObject("body")
            ?.optJSONObject("song")
            ?.optJSONArray("list")
            ?: return emptyList()

        val out = ArrayList<LxTrackMeta>(list.length())
        for (i in 0 until list.length()) {
            val item = list.optJSONObject(i) ?: continue
            val mid = item.optString("mid", "").trim()
            val name = item.optString("name", "").trim()
            if (mid.isEmpty() || name.isEmpty()) continue
            val singersArr = item.optJSONArray("singer")
            val singer = extractNamesFromArray(singersArr, "name").ifBlank { "未知歌手" }
            val albumObj = item.optJSONObject("album")
            val albumName = albumObj?.optString("name", "").orEmpty().trim()
            val albumMid = albumObj?.optString("mid", "").orEmpty().trim()
            val albumId = albumObj?.optLong("id", 0L)?.takeIf { it > 0L }?.toString().orEmpty()
            val fileObj = item.optJSONObject("file")
            val strMediaMid = fileObj?.optString("media_mid", "").orEmpty().trim().ifBlank { mid }
            val intervalSec = item.optLong("interval", 0L)
            val cover = if (albumMid.isNotBlank()) {
                "https://y.gtimg.cn/music/photo_new/T002R300x300M000$albumMid.jpg"
            } else {
                ""
            }
            out.add(
                LxTrackMeta(
                    platform = "tx",
                    songmid = mid,
                    id = item.optLong("id", 0L).takeIf { it > 0L }?.toString() ?: mid,
                    name = name,
                    singer = singer,
                    albumName = albumName,
                    albumMid = albumMid,
                    albumId = albumId,
                    strMediaMid = strMediaMid,
                    durationMs = intervalSec * 1000L,
                    coverUrl = cover,
                )
            )
        }
        return out
    }

    private fun fetchTxLyrics(songmid: String): String {
        if (songmid.isBlank()) return ""
        val url = "https://c.y.qq.com/lyric/fcgi-bin/fcg_query_lyric_new.fcg?songmid=${encode(songmid)}&format=json&nobase64=1&g_tk=5381"
        val raw = httpGet(
            urlStr = url,
            headers = mapOf("Referer" to "https://y.qq.com/"),
        ) ?: return ""
        val obj = runCatching { JSONObject(raw) }.getOrNull() ?: return ""
        val lrc = obj.optString("lyric", "").trim()
        if (lrc.isEmpty()) return ""
        return if (!lrc.contains("[") && lrc.length > 16) {
            runCatching { String(Base64.decode(lrc, Base64.DEFAULT), StandardCharsets.UTF_8) }.getOrDefault(lrc)
        } else {
            lrc
        }
    }

    // ==================== 网易云音乐 (wy) ====================
    private fun searchWy(keyword: String, limit: Int): List<LxTrackMeta> {
        val form = "s=${encode(keyword)}&type=1&limit=${limit.coerceIn(1, 30)}&offset=0&total=true"
        val raw = httpPost(
            urlStr = "https://music.163.com/api/cloudsearch/pc",
            body = form,
            contentType = "application/x-www-form-urlencoded; charset=UTF-8",
            headers = mapOf(
                "Referer" to "https://music.163.com/",
                "Origin" to "https://music.163.com",
            ),
        ) ?: return emptyList()

        val root = runCatching { JSONObject(raw) }.getOrNull() ?: return emptyList()
        val songs = root.optJSONObject("result")?.optJSONArray("songs") ?: return emptyList()
        val out = ArrayList<LxTrackMeta>(songs.length())
        for (i in 0 until songs.length()) {
            val item = songs.optJSONObject(i) ?: continue
            val id = item.optLong("id", 0L)
            val name = item.optString("name", "").trim()
            if (id <= 0L || name.isEmpty()) continue
            val artistsArr = item.optJSONArray("ar") ?: item.optJSONArray("artists")
            val singer = extractNamesFromArray(artistsArr, "name").ifBlank { "未知歌手" }
            val al = item.optJSONObject("al") ?: item.optJSONObject("album")
            val albumName = al?.optString("name", "").orEmpty().trim()
            val albumId = al?.optLong("id", 0L)?.takeIf { it > 0L }?.toString().orEmpty()
            val picUrl = al?.optString("picUrl", "").orEmpty().trim().replace("http://", "https://")
            val dt = item.optLong("dt", item.optLong("duration", 0L))
            val idStr = id.toString()
            out.add(
                LxTrackMeta(
                    platform = "wy",
                    songmid = idStr,
                    id = idStr,
                    name = name,
                    singer = singer,
                    albumName = albumName,
                    albumId = albumId,
                    durationMs = dt,
                    coverUrl = if (picUrl.isNotBlank()) "$picUrl?param=300y300" else "",
                )
            )
        }
        return out
    }

    private fun fetchWyLyrics(songId: String): String {
        if (songId.isBlank()) return ""
        val raw = httpGet(
            urlStr = "https://music.163.com/api/song/lyric?id=${encode(songId)}&lv=1&tv=-1",
            headers = mapOf("Referer" to "https://music.163.com/"),
        ) ?: return ""
        val obj = runCatching { JSONObject(raw) }.getOrNull() ?: return ""
        return obj.optJSONObject("lrc")?.optString("lyric", "").orEmpty().trim()
    }

    // ==================== 酷我音乐 (kw) ====================
    private fun searchKw(keyword: String, limit: Int): List<LxTrackMeta> {
        val url = "https://search.kuwo.cn/r.s?all=${encode(keyword)}&ft=music&itemset=web_2013&client=kt&pn=0&rn=${limit.coerceIn(1, 30)}&rformat=json&encoding=utf8&vipver=1"
        val raw = httpGet(
            urlStr = url,
            headers = mapOf("Referer" to "https://www.kuwo.cn/"),
        ) ?: return emptyList()
        val normalizedJson = raw.trim().replace("'", "\"")
        val root = runCatching { JSONObject(normalizedJson) }.getOrNull() ?: return emptyList()
        val arr = root.optJSONArray("abslist") ?: return emptyList()
        val out = ArrayList<LxTrackMeta>(arr.length())
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val rawRid = item.optString("MUSICRID", "").trim()
            val rid = rawRid.removePrefix("MUSIC_").trim()
            val name = decodeHtmlEntities(item.optString("SONGNAME", item.optString("NAME", "")).trim())
            if (rid.isEmpty() || name.isEmpty()) continue
            val artist = decodeHtmlEntities(item.optString("ARTIST", "").trim()).replace("&", " / ").ifBlank { "未知歌手" }
            val album = decodeHtmlEntities(item.optString("ALBUM", "").trim())
            val durSec = item.optString("DURATION", "0").toLongOrNull() ?: 0L
            val webPic = item.optString("web_albumpic_short", "").trim()
            val cover = when {
                webPic.startsWith("http") -> webPic.replace("http://", "https://")
                webPic.isNotBlank() -> "https://img1.kuwo.cn/star/albumcover/$webPic"
                else -> ""
            }
            out.add(
                LxTrackMeta(
                    platform = "kw",
                    songmid = rid,
                    id = rid,
                    name = name,
                    singer = artist,
                    albumName = album,
                    durationMs = durSec * 1000L,
                    coverUrl = cover,
                )
            )
        }
        return out
    }

    private fun fetchKwLyrics(rid: String): String {
        if (rid.isBlank()) return ""
        val raw = httpGet(
            urlStr = "https://m.kuwo.cn/newh5/singles/songinfoandlrc?musicId=${encode(rid)}",
            headers = mapOf("Referer" to "https://m.kuwo.cn/"),
        ) ?: return ""
        val root = runCatching { JSONObject(raw) }.getOrNull() ?: return ""
        val lrclist = root.optJSONObject("data")?.optJSONArray("lrclist") ?: return ""
        val sb = StringBuilder()
        for (i in 0 until lrclist.length()) {
            val item = lrclist.optJSONObject(i) ?: continue
            val sec = item.optString("time", "").toDoubleOrNull() ?: continue
            val text = item.optString("lineLyric", "").trim()
            if (text.isEmpty()) continue
            val totalMs = (sec * 1000.0).toLong().coerceAtLeast(0L)
            val m = totalMs / 60_000L
            val s = (totalMs % 60_000L) / 1000L
            val ms = totalMs % 1000L
            sb.append("[%02d:%02d.%03d]%s\n".format(m, s, ms, text))
        }
        return sb.toString()
    }

    // ==================== 酷狗音乐 (kg) ====================
    private fun searchKg(keyword: String, limit: Int): List<LxTrackMeta> {
        val url = "https://songsearch.kugou.com/song_search_v2?keyword=${encode(keyword)}&page=1&pagesize=${limit.coerceIn(1, 30)}&platform=WebFilter"
        val raw = httpGet(
            urlStr = url,
            headers = mapOf("Referer" to "https://www.kugou.com/"),
        ) ?: return emptyList()
        val root = runCatching { JSONObject(raw) }.getOrNull() ?: return emptyList()
        val lists = root.optJSONObject("data")?.optJSONArray("lists") ?: return emptyList()
        val out = ArrayList<LxTrackMeta>(lists.length())
        for (i in 0 until lists.length()) {
            val item = lists.optJSONObject(i) ?: continue
            val hash = item.optString("FileHash", "").trim()
            val name = decodeHtmlEntities(item.optString("SongName", "").replace("<em>", "").replace("</em>", "").trim())
            if (hash.isEmpty() || name.isEmpty()) continue
            val singer = decodeHtmlEntities(item.optString("SingerName", "").replace("<em>", "").replace("</em>", "").trim())
                .replace("、", " / ")
                .ifBlank { "未知歌手" }
            val album = decodeHtmlEntities(item.optString("AlbumName", "").replace("<em>", "").replace("</em>", "").trim())
            val albumId = item.optString("AlbumID", "").trim()
            val durSec = item.optLong("Duration", 0L)
            val img = item.optString("Image", "").replace("{size}", "400").replace("http://", "https://")
            out.add(
                LxTrackMeta(
                    platform = "kg",
                    songmid = hash,
                    id = item.optString("Audioid", "").ifBlank { hash },
                    name = name,
                    singer = singer,
                    albumName = album,
                    albumId = albumId,
                    hash = hash,
                    durationMs = durSec * 1000L,
                    coverUrl = img,
                )
            )
        }
        return out
    }

    private fun fetchKgLyrics(hash: String): String {
        if (hash.isBlank()) return ""
        val searchRaw = httpGet(
            urlStr = "https://krcs.kugou.com/search?ver=1&man=yes&client=mobi&hash=${encode(hash)}",
        ) ?: return ""
        val searchObj = runCatching { JSONObject(searchRaw) }.getOrNull() ?: return ""
        val first = searchObj.optJSONArray("candidates")?.optJSONObject(0) ?: return ""
        val id = first.optString("id", "").trim()
        val key = first.optString("accesskey", "").trim()
        if (id.isEmpty() || key.isEmpty()) return ""
        val dlRaw = httpGet(
            urlStr = "https://lyrics.kugou.com/download?ver=1&client=pc&id=${encode(id)}&accesskey=${encode(key)}&fmt=lrc&charset=utf8",
        ) ?: return ""
        val dlObj = runCatching { JSONObject(dlRaw) }.getOrNull() ?: return ""
        val b64 = dlObj.optString("content", "").trim()
        if (b64.isEmpty()) return ""
        return runCatching { String(Base64.decode(b64, Base64.DEFAULT), StandardCharsets.UTF_8) }.getOrDefault("")
    }

    // ==================== 咪咕音乐 (mg) ====================
    private fun searchMg(keyword: String, limit: Int): List<LxTrackMeta> {
        val url = "https://pd.musicapp.migu.cn/MIGUM3.0/v1.0/content/search_all.do?text=${encode(keyword)}&pageNo=1&pageSize=${limit.coerceIn(1, 30)}&searchSwitch=%7B%22song%22%3A1%7D"
        val raw = httpGet(
            urlStr = url,
            headers = mapOf("Referer" to "https://music.migu.cn/"),
        ) ?: return emptyList()
        val root = runCatching { JSONObject(raw) }.getOrNull() ?: return emptyList()
        val songs = root.optJSONObject("songResultData")?.optJSONArray("result") ?: return emptyList()
        val out = ArrayList<LxTrackMeta>(songs.length())
        for (i in 0 until songs.length()) {
            val item = songs.optJSONObject(i) ?: continue
            val cid = item.optString("copyrightId", "").trim()
            val id = item.optString("id", "").trim()
            val name = item.optString("name", "").trim()
            if ((cid.isEmpty() && id.isEmpty()) || name.isEmpty()) continue
            val singer = extractNamesFromArray(item.optJSONArray("singers"), "name").ifBlank { "未知歌手" }
            val albumsArr = item.optJSONArray("albums")
            val albumName = albumsArr?.optJSONObject(0)?.optString("name", "").orEmpty().trim()
            val imgArr = item.optJSONArray("imgItems")
            val cover = imgArr?.optJSONObject(0)?.optString("img", "").orEmpty().replace("http://", "https://")
            out.add(
                LxTrackMeta(
                    platform = "mg",
                    songmid = cid.ifBlank { id },
                    id = id.ifBlank { cid },
                    name = name,
                    singer = singer,
                    albumName = albumName,
                    copyrightId = cid,
                    coverUrl = cover,
                )
            )
        }
        return out
    }

    private fun extractNamesFromArray(arr: JSONArray?, field: String): String {
        if (arr == null || arr.length() == 0) return ""
        val names = ArrayList<String>(arr.length())
        for (i in 0 until arr.length()) {
            val n = arr.optJSONObject(i)?.optString(field, "")?.trim().orEmpty()
            if (n.isNotEmpty()) names.add(n)
        }
        return names.joinToString(" / ")
    }

    private fun decodeHtmlEntities(s: String): String {
        return s
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&nbsp;", " ")
    }

    private fun normalizeKey(s: String): String {
        return s.lowercase()
            .replace(Regex("""[\s\-_()（）\[\]【】·.,，。'"]+"""), "")
    }

    private fun encode(s: String): String = URLEncoder.encode(s, "UTF-8")

    private fun httpGet(urlStr: String, headers: Map<String, String> = emptyMap()): String? {
        return runCatching {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 3500
                readTimeout = 3500
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14; WearOS)")
                for ((k, v) in headers) setRequestProperty(k, v)
            }
            try {
                if (conn.responseCode !in 200..299) return@runCatching null
                readLimitedUtf8(conn)
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    private fun httpPost(
        urlStr: String,
        body: String,
        contentType: String,
        headers: Map<String, String> = emptyMap(),
    ): String? {
        return runCatching {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 3500
                readTimeout = 3500
                instanceFollowRedirects = true
                doOutput = true
                setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14; WearOS)")
                setRequestProperty("Content-Type", contentType)
                for ((k, v) in headers) setRequestProperty(k, v)
            }
            try {
                OutputStreamWriter(conn.outputStream, StandardCharsets.UTF_8).use { w ->
                    w.write(body)
                    w.flush()
                }
                if (conn.responseCode !in 200..299) return@runCatching null
                readLimitedUtf8(conn)
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    private fun readLimitedUtf8(conn: HttpURLConnection): String {
        return conn.inputStream.use { input ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(8192)
            var total = 0
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                total += n
                if (total > 1024 * 1024) break
                out.write(buf, 0, n)
            }
            out.toString("UTF-8")
        }
    }
}
