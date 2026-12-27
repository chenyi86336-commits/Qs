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

    @JvmStatic
    private external fun nativeHandshake(dataDir: String): String

    @JvmStatic
    private external fun nativeInitEngine(dataDir: String): String

    @JvmStatic
    private external fun nativeCreateQr(): String

    @JvmStatic
    private external fun nativePollQr(token: String): String

    @JvmStatic
    private external fun nativeGetAccountInfo(): String

    @JvmStatic
    private external fun nativeLogout(): String

    @JvmStatic
    private external fun nativeGetMyPlaylists(cursor: String, count: Int): String

    @JvmStatic
    private external fun nativeGetPlaylistTracks(
        playlistId: String,
        offset: Int,
        limit: Int,
        forceRefresh: Boolean,
    ): String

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
            HandshakeInfo(
                ok = false,
                arch = "unknown",
                pointerBits = 0,
                engineVersion = "-",
                dataDirReady = false,
                message = "JNI 异常: ${t.message}",
            )
        }
    }

    fun initEngine(dataDir: String): EngineInitResult {
        loadError?.let { err ->
            return EngineInitResult(
                ok = false,
                loggedIn = false,
                hasDevice = false,
                arch = "unknown",
                pointerBits = 0,
                engineVersion = "-",
                error = "SO 加载失败: $err",
            )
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
                error = json.optString("error", ""),
            )
        }.getOrElse { t ->
            EngineInitResult(
                ok = false,
                loggedIn = false,
                hasDevice = false,
                arch = "unknown",
                pointerBits = 0,
                engineVersion = "-",
                error = "初始化异常: ${t.message}",
            )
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
        return runCatching {
            val json = JSONObject(nativeLogout())
            json.optBoolean("ok", false)
        }.getOrDefault(false)
    }

    fun getMyPlaylists(cursor: String = "", count: Int = 30): PlaylistsPage {
        loadError?.let { return PlaylistsPage(ok = false, error = "SO 未加载: $it") }
        return runCatching {
            val json = JSONObject(nativeGetMyPlaylists(cursor, count))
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
            PlaylistsPage(ok = false, error = "读取歌单异常: ${t.message}")
        }
    }

    fun getPlaylistTracks(
        playlistId: String,
        offset: Int = 0,
        limit: Int = 30,
        forceRefresh: Boolean = false,
    ): TracksPage {
        loadError?.let { return TracksPage(ok = false, error = "SO 未加载: $it") }
        return runCatching {
            val json = JSONObject(nativeGetPlaylistTracks(playlistId, offset, limit, forceRefresh))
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
            TracksPage(ok = false, error = "读取曲目异常: ${t.message}")
        }
    }
}
