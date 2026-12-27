package com.qishui.watch.bridge

import org.json.JSONArray
import org.json.JSONObject

object NativeBridge {
    private var loadError: String? = null

    init {
        try {
            System.loadLibrary("qishui_bridge")
        } catch (t: Throwable) {
            loadError = "${t::class.java.simpleName}: ${t.message}"
        }
    }

    @JvmStatic private external fun nativeHandshake(dataDir: String): String
    @JvmStatic private external fun nativeInitEngine(dataDir: String): String
    @JvmStatic private external fun nativeCreateQr(): String
    @JvmStatic private external fun nativePollQr(token: String): String
    @JvmStatic private external fun nativeGetAccountInfo(): String
    @JvmStatic private external fun nativeLogout(): String
    @JvmStatic private external fun nativeGetMyPlaylists(cursor: String, count: Int): String
    @JvmStatic private external fun nativeGetRecommendPlaylists(): String
    @JvmStatic private external fun nativeGetDiscoverRadios(): String
    @JvmStatic private external fun nativeSearchTracks(keyword: String): String
    @JvmStatic private external fun nativeGetPlaylistTracks(
        playlistId: String,
        offset: Int,
        limit: Int,
        forceRefresh: Boolean,
    ): String
    @JvmStatic private external fun nativeGetLikedTrackIds(syncRemote: Boolean): String
    @JvmStatic private external fun nativeMergeLocalLikedIds(idsJson: String): String
    @JvmStatic private external fun nativeSetTrackLiked(trackId: String, liked: Boolean): String
    @JvmStatic private external fun nativeGetFeedModes(): String
    @JvmStatic private external fun nativeFetchRoamingTracks(
        sceneModeId: Long,
        subQueueType: String,
        playedJson: String,
    ): String
    @JvmStatic private external fun nativePrepareTrackAudio(trackId: String): String
    @JvmStatic private external fun nativePrefetchTrack(trackId: String): String
    @JvmStatic private external fun nativeGetLyrics(trackId: String): String
    @JvmStatic private external fun nativeSetPreferences(quality: String, signerMode: String): String
    @JvmStatic private external fun nativeGetCacheStats(): String
    @JvmStatic private external fun nativeClearAudioCache(): String
    @JvmStatic private external fun nativeGetDownloadedTracks(): String
    @JvmStatic private external fun nativeDownloadTrack(trackJson: String): String
    @JvmStatic private external fun nativeDeleteDownload(trackId: String): String
    @JvmStatic private external fun nativeStartProxyUrl(
        cacheKey: String,
        url: String,
        headersJson: String,
        ext: String,
    ): String
    @JvmStatic private external fun nativeDownloadDirectTrack(payloadJson: String): String
    @JvmStatic private external fun nativeParseLyricsText(rawText: String): String
    @JvmStatic private external fun nativeInvalidateTrackCache(prefix: String): String

    fun handshake(dataDir: String): HandshakeInfo {
        loadError?.let { err ->
            return HandshakeInfo(false, "unknown", 0, "-", false, "SO 加载失败: $err")
        }
        return runCatching {
            val json = JSONObject(nativeHandshake(dataDir))
            HandshakeInfo(
                ok = json.optBoolean("ok", false),
                arch = json.optString("arch", "unknown"),
                pointerBits = json.optInt("pointer_bits", 0),
                engineVersion = json.optString("engine_version", "-"),
                dataDirReady = json.optString("data_dir", "").isNotBlank(),
                message = json.optString("message", "未知状态"),
            )
        }.getOrElse { t ->
            HandshakeInfo(false, "unknown", 0, "-", false, "JNI 异常: ${t.message}")
        }
    }

    fun initEngine(dataDir: String): EngineInitResult {
        loadError?.let { err ->
            return EngineInitResult(false, false, false, "unknown", 0, "-", error = "SO 加载失败: $err")
        }
        return runCatching {
            val json = JSONObject(nativeInitEngine(dataDir))
            EngineInitResult(
                ok = json.optBoolean("ok", false),
                loggedIn = json.optBoolean("logged_in", false),
                hasDevice = json.optBoolean("has_device", false),
                arch = json.optString("arch", "unknown"),
                pointerBits = json.optInt("pointer_bits", 0),
                engineVersion = json.optString("engine_version", "-"),
                quality = json.optString("quality", "high"),
                signerMode = json.optString("signer_mode", "dual"),
                error = json.optString("error", ""),
            )
        }.getOrElse { t ->
            EngineInitResult(false, false, false, "unknown", 0, "-", error = "初始化异常: ${t.message}")
        }
    }

    fun createQr(): QrCreateInfo {
        loadError?.let { return QrCreateInfo(ok = false, error = "SO 未加载: $it") }
        return runCatching {
            val json = JSONObject(nativeCreateQr())
            QrCreateInfo(
                ok = json.optBoolean("ok", false),
                token = json.optString("token", ""),
                scanUrl = json.optString("scan_url", ""),
                qrImage = json.optString("qr_image", ""),
                expireTime = json.optLong("expire_time", 0L),
                error = json.optString("error", ""),
            )
        }.getOrElse { t ->
            QrCreateInfo(ok = false, error = "生成二维码异常: ${t.message}")
        }
    }

    fun pollQr(token: String): QrPollInfo {
        loadError?.let { return QrPollInfo(ok = false, error = "SO 未加载: $it") }
        return runCatching {
            val json = JSONObject(nativePollQr(token))
            val status = when (json.optString("status", "failed").lowercase()) {
                "waiting" -> QrPollStatus.WAITING
                "scanned" -> QrPollStatus.SCANNED
                "success" -> QrPollStatus.SUCCESS
                "expired" -> QrPollStatus.EXPIRED
                else -> QrPollStatus.FAILED
            }
            QrPollInfo(
                ok = json.optBoolean("ok", false),
                status = status,
                message = json.optString("message", ""),
                loggedIn = json.optBoolean("logged_in", false),
                verifyUrl = json.optString("verify_url", ""),
                error = json.optString("error", ""),
            )
        }.getOrElse { t ->
            QrPollInfo(ok = false, status = QrPollStatus.FAILED, error = "轮询异常: ${t.message}")
        }
    }

    fun getAccountInfo(): AccountInfo {
        loadError?.let { return AccountInfo(ok = false, error = "SO 未加载: $it") }
        return runCatching {
            val json = JSONObject(nativeGetAccountInfo())
            AccountInfo(
                ok = json.optBoolean("ok", false),
                loggedIn = json.optBoolean("logged_in", false),
                userId = json.optString("user_id", ""),
                nickname = json.optString("nickname", ""),
                avatarUrl = json.optString("avatar_url", ""),
                isVip = json.optBoolean("is_vip", false),
                vipStage = json.optString("vip_stage", ""),
                error = json.optString("error", ""),
            )
        }.getOrElse { t ->
            AccountInfo(ok = false, error = "账号查询异常: ${t.message}")
        }
    }

    fun logout(): Boolean {
        if (loadError != null) return false
        return runCatching { JSONObject(nativeLogout()).optBoolean("ok", false) }.getOrDefault(false)
    }

    fun getMyPlaylists(cursor: String = "", count: Int = 30): PlaylistsPage {
        loadError?.let { return PlaylistsPage(ok = false, error = "SO 未加载: $it") }
        return parsePlaylistsJson(runCatching { nativeGetMyPlaylists(cursor, count) }.getOrNull(), "读取歌单异常")
    }

    fun getRecommendPlaylists(): PlaylistsPage {
        loadError?.let { return PlaylistsPage(ok = false, error = "SO 未加载: $it") }
        return parsePlaylistsJson(runCatching { nativeGetRecommendPlaylists() }.getOrNull(), "读取推荐歌单异常")
    }

    fun getDiscoverRadios(): PlaylistsPage {
        loadError?.let { return PlaylistsPage(ok = false, error = "SO 未加载: $it") }
        return parsePlaylistsJson(runCatching { nativeGetDiscoverRadios() }.getOrNull(), "读取精选电台异常")
    }

    fun searchTracks(keyword: String): TracksPage {
        loadError?.let { return TracksPage(ok = false, error = "SO 未加载: $it") }
        return parseTracksJson(runCatching { nativeSearchTracks(keyword) }.getOrNull(), "search", 0, "搜索异常")
    }

    fun getPlaylistTracks(
        playlistId: String,
        offset: Int = 0,
        limit: Int = 30,
        forceRefresh: Boolean = false,
    ): TracksPage {
        loadError?.let { return TracksPage(ok = false, error = "SO 未加载: $it") }
        return parseTracksJson(
            runCatching { nativeGetPlaylistTracks(playlistId, offset, limit, forceRefresh) }.getOrNull(),
            playlistId,
            offset,
            "读取曲目异常",
        )
    }

    fun getLikedTrackIds(syncRemote: Boolean = false): TrackIdsResult {
        loadError?.let { return TrackIdsResult(ok = false, error = "SO 未加载: $it") }
        return runCatching {
            val json = JSONObject(nativeGetLikedTrackIds(syncRemote))
            val arr = json.optJSONArray("ids") ?: JSONArray()
            val set = HashSet<String>(arr.length())
            for (i in 0 until arr.length()) {
                val id = arr.optString(i, "").trim()
                if (id.isNotEmpty()) set.add(id)
            }
            TrackIdsResult(
                ok = json.optBoolean("ok", false),
                ids = set,
                error = json.optString("error", ""),
            )
        }.getOrElse { t ->
            TrackIdsResult(ok = false, error = "读取喜欢列表异常: ${t.message}")
        }
    }

    fun mergeLocalLikedIds(ids: Collection<String>) {
        if (loadError != null || ids.isEmpty()) return
        runCatching {
            val arr = JSONArray()
            for (id in ids) {
                if (id.isNotBlank()) arr.put(id.trim())
            }
            if (arr.length() > 0) {
                nativeMergeLocalLikedIds(arr.toString())
            }
        }
    }

    fun setTrackLiked(trackId: String, liked: Boolean): SimpleActionResult {
        loadError?.let { return SimpleActionResult(ok = false, error = "SO 未加载: $it") }
        return runCatching {
            val json = JSONObject(nativeSetTrackLiked(trackId, liked))
            SimpleActionResult(
                ok = json.optBoolean("ok", false),
                error = json.optString("error", ""),
            )
        }.getOrElse { t ->
            SimpleActionResult(ok = false, error = "红心同步异常: ${t.message}")
        }
    }

    fun getFeedModes(): FeedModesResult {
        loadError?.let { return FeedModesResult(ok = false, error = "SO 未加载: $it") }
        return runCatching {
            val json = JSONObject(nativeGetFeedModes())
            val arr = json.optJSONArray("scenes") ?: JSONArray()
            val list = ArrayList<FeedScene>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val text = obj.optString("text", "").trim()
                if (text.isEmpty()) continue
                list.add(
                    FeedScene(
                        blockTitle = obj.optString("block_title", ""),
                        entryType = obj.optString("entry_type", ""),
                        text = text,
                        sceneModeId = obj.optLong("scene_mode_id", 0L),
                        subQueueType = obj.optString("sub_queue_type", ""),
                        coverUrl = obj.optString("cover_url", ""),
                    )
                )
            }
            FeedModesResult(
                ok = json.optBoolean("ok", false),
                scenes = list,
                error = json.optString("error", ""),
            )
        }.getOrElse { t ->
            FeedModesResult(ok = false, error = "获取漫游场景异常: ${t.message}")
        }
    }

    fun fetchRoamingTracks(
        sceneModeId: Long,
        subQueueType: String,
        played: List<PlayedMediaRecord>,
    ): TracksPage {
        loadError?.let { return TracksPage(ok = false, error = "SO 未加载: $it") }
        val arr = JSONArray()
        for (p in played) {
            arr.put(
                JSONObject().apply {
                    put("media_id", p.mediaId)
                    put("duration_seconds", p.durationSeconds)
                    put("played_ms", p.playedMs)
                }
            )
        }
        return parseTracksJson(
            runCatching { nativeFetchRoamingTracks(sceneModeId, subQueueType, arr.toString()) }.getOrNull(),
            "roaming",
            0,
            "获取漫游曲目异常",
        )
    }

    fun prepareTrackAudio(trackId: String): PreparedAudio {
        loadError?.let { return PreparedAudio(ok = false, trackId = trackId, error = "SO 未加载: $it") }
        return runCatching {
            val json = JSONObject(nativePrepareTrackAudio(trackId))
            val note = json.optString("note", "")
            val fromCache = json.optBoolean("from_cache", false)
            val label = when {
                note.contains("本地离线") -> "本地离线"
                fromCache -> "汽水缓存"
                else -> "汽水官方"
            }
            PreparedAudio(
                ok = json.optBoolean("ok", false),
                trackId = json.optString("track_id", trackId),
                playUri = json.optString("play_uri", ""),
                format = json.optString("format", ""),
                quality = json.optString("quality", ""),
                bitrate = json.optLong("bitrate", 0L),
                durationSec = json.optDouble("duration_sec", 0.0),
                size = json.optLong("size", 0L),
                isPreview = json.optBoolean("is_preview", false),
                isLossless = json.optBoolean("is_lossless", false),
                isDirect = json.optBoolean("is_direct", false),
                note = note,
                fromCache = fromCache,
                error = json.optString("error", ""),
                sourceLabel = label,
            )
        }.getOrElse { t ->
            PreparedAudio(ok = false, trackId = trackId, error = "音频准备异常: ${t.message}")
        }
    }

    fun prefetchTrack(trackId: String): Boolean {
        if (loadError != null || trackId.isBlank()) return false
        return runCatching {
            JSONObject(nativePrefetchTrack(trackId)).optBoolean("ok", false)
        }.getOrDefault(false)
    }

    fun getLyrics(trackId: String): LyricsResult {
        loadError?.let { return LyricsResult(ok = false, trackId = trackId, error = "SO 未加载: $it") }
        return parseLyricsJson(runCatching { nativeGetLyrics(trackId) }.getOrNull(), trackId, "歌词解析异常")
    }

    fun parseLyricsText(rawText: String, trackId: String = ""): LyricsResult {
        loadError?.let { return LyricsResult(ok = false, trackId = trackId, error = "SO 未加载: $it") }
        if (rawText.isBlank()) return LyricsResult(ok = true, trackId = trackId, lines = emptyList())
        return parseLyricsJson(runCatching { nativeParseLyricsText(rawText) }.getOrNull(), trackId, "歌词解析异常")
    }

    fun startProxyUrl(
        cacheKey: String,
        url: String,
        headers: Map<String, String> = emptyMap(),
        ext: String = "mp3",
    ): ProxyUrlResult {
        loadError?.let { return ProxyUrlResult(ok = false, error = "SO 未加载: $it") }
        return runCatching {
            val hObj = JSONObject()
            for ((k, v) in headers) hObj.put(k, v)
            val json = JSONObject(nativeStartProxyUrl(cacheKey, url, hObj.toString(), ext))
            ProxyUrlResult(
                ok = json.optBoolean("ok", false),
                playUri = json.optString("play_uri", ""),
                fromCache = json.optBoolean("from_cache", false),
                error = json.optString("error", ""),
            )
        }.getOrElse { t ->
            ProxyUrlResult(ok = false, error = "本地代理验流异常: ${t.message}")
        }
    }

    fun invalidateTrackCache(prefix: String): Boolean {
        if (loadError != null || prefix.isBlank()) return false
        return runCatching {
            JSONObject(nativeInvalidateTrackCache(prefix)).optBoolean("ok", false)
        }.getOrDefault(false)
    }

    fun setPreferences(quality: String, signerMode: String): Boolean {
        if (loadError != null) return false
        return runCatching {
            JSONObject(nativeSetPreferences(quality, signerMode)).optBoolean("ok", false)
        }.getOrDefault(false)
    }

    fun getCacheStats(): CacheStats {
        loadError?.let { return CacheStats(ok = false, error = "SO 未加载: $it") }
        return runCatching {
            val json = JSONObject(nativeGetCacheStats())
            CacheStats(
                ok = json.optBoolean("ok", false),
                fileCount = json.optInt("file_count", 0),
                totalBytes = json.optLong("total_bytes", 0L),
                error = json.optString("error", ""),
            )
        }.getOrElse { t ->
            CacheStats(ok = false, error = "缓存读取异常: ${t.message}")
        }
    }

    fun clearAudioCache(): CacheStats {
        loadError?.let { return CacheStats(ok = false, error = "SO 未加载: $it") }
        return runCatching {
            val json = JSONObject(nativeClearAudioCache())
            CacheStats(
                ok = json.optBoolean("ok", false),
                fileCount = json.optInt("file_count", 0),
                totalBytes = json.optLong("total_bytes", 0L),
                error = json.optString("error", ""),
            )
        }.getOrElse { t ->
            CacheStats(ok = false, error = "缓存清理异常: ${t.message}")
        }
    }

    fun getDownloadedTracks(): DownloadsListResult {
        loadError?.let { return DownloadsListResult(ok = false, error = "SO 未加载: $it") }
        return runCatching {
            val json = JSONObject(nativeGetDownloadedTracks())
            val arr = json.optJSONArray("tracks") ?: JSONArray()
            val list = ArrayList<DownloadedTrackItem>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                parseDownloadedItem(obj)?.let { list.add(it) }
            }
            DownloadsListResult(
                ok = json.optBoolean("ok", false),
                tracks = list,
                totalBytes = json.optLong("total_bytes", 0L),
                error = json.optString("error", ""),
            )
        }.getOrElse { t ->
            DownloadsListResult(ok = false, error = "读取离线列表异常: ${t.message}")
        }
    }

    fun downloadTrack(track: TrackItem): DownloadOneResult {
        loadError?.let { return DownloadOneResult(ok = false, error = "SO 未加载: $it") }
        return runCatching {
            val payload = JSONObject().apply {
                put("id", track.id)
                put("name", track.name)
                put("artist", track.artist)
                put("album", track.album)
                put("duration_ms", track.durationMs)
                put("cover", track.cover)
                put("is_vip", track.isVip)
            }
            val json = JSONObject(nativeDownloadTrack(payload.toString()))
            DownloadOneResult(
                ok = json.optBoolean("ok", false),
                track = json.optJSONObject("track")?.let { parseDownloadedItem(it) },
                error = json.optString("error", ""),
            )
        }.getOrElse { t ->
            DownloadOneResult(ok = false, error = "下载异常: ${t.message}")
        }
    }

    fun downloadDirectTrack(
        track: TrackItem,
        audioUrl: String,
        headers: Map<String, String> = emptyMap(),
        format: String = "mp3",
        quality: String = "320k",
        bitrate: Long = 320_000L,
        isLossless: Boolean = false,
        rawLyrics: String = "",
        sodaTrackId: String = "",
    ): DownloadOneResult {
        loadError?.let { return DownloadOneResult(ok = false, error = "SO 未加载: $it") }
        return runCatching {
            val hObj = JSONObject()
            for ((k, v) in headers) hObj.put(k, v)
            val payload = JSONObject().apply {
                put("id", track.id)
                put("name", track.name)
                put("artist", track.artist)
                put("album", track.album)
                put("duration_ms", track.durationMs)
                put("cover", track.cover)
                put("is_vip", track.isVip)
                put("audio_url", audioUrl)
                put("headers", hObj)
                put("format", format)
                put("quality", quality)
                put("bitrate", bitrate)
                put("is_lossless", isLossless)
                put("raw_lyrics", rawLyrics)
                put("soda_track_id", sodaTrackId)
            }
            val json = JSONObject(nativeDownloadDirectTrack(payload.toString()))
            DownloadOneResult(
                ok = json.optBoolean("ok", false),
                track = json.optJSONObject("track")?.let { parseDownloadedItem(it) },
                error = json.optString("error", ""),
            )
        }.getOrElse { t ->
            DownloadOneResult(ok = false, error = "外部直链离线下载异常: ${t.message}")
        }
    }

    fun deleteDownload(trackId: String): SimpleActionResult {
        loadError?.let { return SimpleActionResult(ok = false, error = "SO 未加载: $it") }
        return runCatching {
            val json = JSONObject(nativeDeleteDownload(trackId))
            SimpleActionResult(
                ok = json.optBoolean("ok", false),
                error = json.optString("error", ""),
            )
        }.getOrElse { t ->
            SimpleActionResult(ok = false, error = "删除异常: ${t.message}")
        }
    }

    private fun parseLyricsJson(raw: String?, trackId: String, fallbackErr: String): LyricsResult {
        if (raw.isNullOrBlank()) return LyricsResult(ok = false, trackId = trackId, error = fallbackErr)
        return runCatching {
            val json = JSONObject(raw)
            val arr = json.optJSONArray("lines") ?: JSONArray()
            val list = ArrayList<LyricLine>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val text = obj.optString("text", "").trim()
                if (text.isEmpty()) continue
                val wordsArr = obj.optJSONArray("words")
                val words = if (wordsArr != null && wordsArr.length() > 0) {
                    ArrayList<LyricWord>(wordsArr.length()).apply {
                        for (j in 0 until wordsArr.length()) {
                            val wObj = wordsArr.optJSONObject(j) ?: continue
                            val wText = wObj.optString("text", "")
                            if (wText.isNotEmpty()) {
                                add(
                                    LyricWord(
                                        startMs = wObj.optLong("start_ms", 0L),
                                        durationMs = wObj.optLong("duration_ms", 120L).coerceAtLeast(40L),
                                        text = wText,
                                    )
                                )
                            }
                        }
                    }
                } else {
                    emptyList()
                }
                list.add(
                    LyricLine(
                        timeMs = obj.optLong("time_ms", 0L),
                        durationMs = obj.optLong("duration_ms", 3000L).coerceAtLeast(400L),
                        text = text,
                        words = words,
                    )
                )
            }
            LyricsResult(
                ok = json.optBoolean("ok", false),
                trackId = json.optString("track_id", trackId),
                lines = list,
                error = json.optString("error", ""),
            )
        }.getOrElse { t ->
            LyricsResult(ok = false, trackId = trackId, error = "$fallbackErr: ${t.message}")
        }
    }

    private fun parseDownloadedItem(obj: JSONObject): DownloadedTrackItem? {
        val id = obj.optString("id", "").trim()
        if (id.isEmpty()) return null
        return DownloadedTrackItem(
            id = id,
            name = obj.optString("name", "未知曲目"),
            artist = obj.optString("artist", "未知歌手"),
            album = obj.optString("album", ""),
            durationMs = obj.optLong("duration_ms", 0L),
            coverUrl = obj.optString("cover_url", ""),
            coverPath = obj.optString("cover_path", ""),
            format = obj.optString("format", "m4a"),
            quality = obj.optString("quality", ""),
            bitrate = obj.optLong("bitrate", 0L),
            size = obj.optLong("size", 0L),
            isLossless = obj.optBoolean("is_lossless", false),
            isPreview = obj.optBoolean("is_preview", false),
            isVip = obj.optBoolean("is_vip", false),
            downloadedAt = obj.optLong("downloaded_at", 0L),
        )
    }

    private fun parsePlaylistsJson(raw: String?, fallbackErr: String): PlaylistsPage {
        if (raw.isNullOrBlank()) return PlaylistsPage(ok = false, error = fallbackErr)
        return runCatching {
            val json = JSONObject(raw)
            val arr = json.optJSONArray("playlists") ?: JSONArray()
            val list = ArrayList<PlaylistItem>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                list.add(
                    PlaylistItem(
                        id = obj.optString("id", ""),
                        name = obj.optString("name", "未命名歌单"),
                        cover = obj.optString("cover", ""),
                        trackCount = obj.optLong("track_count", 0L),
                        playCount = obj.optLong("play_count", 0L),
                        creator = obj.optString("creator", ""),
                        description = obj.optString("description", ""),
                    )
                )
            }
            PlaylistsPage(
                ok = json.optBoolean("ok", false),
                playlists = list,
                hasMore = json.optBoolean("has_more", false),
                nextCursor = json.optString("next_cursor", ""),
                error = json.optString("error", ""),
            )
        }.getOrElse { t ->
            PlaylistsPage(ok = false, error = "$fallbackErr: ${t.message}")
        }
    }

    private fun parseTracksJson(
        raw: String?,
        playlistId: String,
        offset: Int,
        fallbackErr: String,
    ): TracksPage {
        if (raw.isNullOrBlank()) return TracksPage(ok = false, playlistId = playlistId, error = fallbackErr)
        return runCatching {
            val json = JSONObject(raw)
            val arr = json.optJSONArray("tracks") ?: JSONArray()
            val list = ArrayList<TrackItem>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                list.add(
                    TrackItem(
                        id = obj.optString("id", ""),
                        name = obj.optString("name", "未知曲目"),
                        artist = obj.optString("artist", "未知歌手"),
                        album = obj.optString("album", ""),
                        durationMs = obj.optLong("duration_ms", 0L),
                        cover = obj.optString("cover", ""),
                        isVip = obj.optBoolean("is_vip", false),
                        isInvalid = obj.optBoolean("is_invalid", false),
                    )
                )
            }
            TracksPage(
                ok = json.optBoolean("ok", false),
                playlistId = json.optString("playlist_id", playlistId),
                total = json.optInt("total", list.size),
                offset = json.optInt("offset", offset),
                hasMore = json.optBoolean("has_more", false),
                tracks = list,
                error = json.optString("error", ""),
            )
        }.getOrElse { t ->
            TracksPage(ok = false, playlistId = playlistId, error = "$fallbackErr: ${t.message}")
        }
    }
}
