package com.qishui.watch.bridge

import com.qishui.watch.lx.LxTrackMeta

data class HandshakeInfo(
    val ok: Boolean,
    val arch: String,
    val pointerBits: Int,
    val engineVersion: String,
    val dataDirReady: Boolean,
    val message: String,
)

data class EngineInitResult(
    val ok: Boolean,
    val loggedIn: Boolean,
    val hasDevice: Boolean,
    val arch: String,
    val pointerBits: Int,
    val engineVersion: String,
    val quality: String = "high",
    val signerMode: String = "dual",
    val error: String = "",
)

data class QrCreateInfo(
    val ok: Boolean,
    val token: String = "",
    val scanUrl: String = "",
    val qrImage: String = "",
    val expireTime: Long = 0L,
    val error: String = "",
)

enum class QrPollStatus {
    WAITING,
    SCANNED,
    SUCCESS,
    EXPIRED,
    FAILED,
}

data class QrPollInfo(
    val ok: Boolean,
    val status: QrPollStatus = QrPollStatus.FAILED,
    val message: String = "",
    val loggedIn: Boolean = false,
    val verifyUrl: String = "",
    val error: String = "",
)

data class AccountInfo(
    val ok: Boolean,
    val loggedIn: Boolean = false,
    val userId: String = "",
    val nickname: String = "",
    val avatarUrl: String = "",
    val isVip: Boolean = false,
    val vipStage: String = "",
    val error: String = "",
)

data class SimpleActionResult(
    val ok: Boolean,
    val error: String = "",
)

data class PlaylistItem(
    val id: String,
    val name: String,
    val cover: String,
    val trackCount: Long,
    val playCount: Long,
    val creator: String,
    val description: String,
)

data class PlaylistsPage(
    val ok: Boolean,
    val playlists: List<PlaylistItem> = emptyList(),
    val hasMore: Boolean = false,
    val nextCursor: String = "",
    val error: String = "",
)

data class TrackItem(
    val id: String,
    val name: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val cover: String,
    val isVip: Boolean,
    val isInvalid: Boolean,
    val sourcePlatform: String = "soda",
    val lxMetaJson: String = "",
) {
    fun isLxTrack(): Boolean = sourcePlatform != "soda" && lxMetaJson.isNotBlank()

    fun parseLxMeta(): LxTrackMeta? = LxTrackMeta.fromJsonString(lxMetaJson)

    companion object {
        fun fromLxMeta(meta: LxTrackMeta): TrackItem = TrackItem(
            id = meta.uniqueTrackId(),
            name = meta.name.ifBlank { "未知曲目" },
            artist = meta.singer.ifBlank { "未知歌手" },
            album = meta.albumName,
            durationMs = meta.durationMs,
            cover = meta.coverUrl,
            isVip = false,
            isInvalid = false,
            sourcePlatform = meta.platform,
            lxMetaJson = meta.toJson().toString(),
        )
    }
}

data class TracksPage(
    val ok: Boolean,
    val playlistId: String = "",
    val total: Int = 0,
    val offset: Int = 0,
    val hasMore: Boolean = false,
    val tracks: List<TrackItem> = emptyList(),
    val error: String = "",
)

data class TrackIdsResult(
    val ok: Boolean,
    val ids: Set<String> = emptySet(),
    val error: String = "",
)

data class FeedScene(
    val blockTitle: String = "默认推荐",
    val entryType: String = "",
    val text: String = "默认漫游",
    val sceneModeId: Long = 0L,
    val subQueueType: String = "",
    val coverUrl: String = "",
) {
    companion object {
        val DEFAULT = FeedScene(
            blockTitle = "默认推荐",
            entryType = "default",
            text = "默认漫游",
            sceneModeId = 0L,
            subQueueType = "",
            coverUrl = "",
        )
    }
}

data class FeedModesResult(
    val ok: Boolean,
    val scenes: List<FeedScene> = emptyList(),
    val error: String = "",
)

data class PlayedMediaRecord(
    val mediaId: String,
    val durationSeconds: Long,
    val playedMs: Long,
)

data class PreparedAudio(
    val ok: Boolean,
    val trackId: String = "",
    val playUri: String = "",
    val format: String = "",
    val quality: String = "",
    val bitrate: Long = 0L,
    val durationSec: Double = 0.0,
    val size: Long = 0L,
    val isPreview: Boolean = false,
    val isLossless: Boolean = false,
    val isDirect: Boolean = false,
    val note: String = "",
    val fromCache: Boolean = false,
    val error: String = "",
    val sourceLabel: String = "汽水官方",
) {
    fun bitrateKbps(): Int {
        if (bitrate <= 0L) return 0
        return if (bitrate > 10_000L) (bitrate / 1000L).toInt() else bitrate.toInt()
    }

    fun qualityTier(sampleRateHz: Int = 0): String {
        val kbps = bitrateKbps()
        return when {
            isPreview -> "试听"
            isLossless && (sampleRateHz >= 88_200 || kbps > 1411 || quality.contains("24bit", ignoreCase = true)) -> "HR"
            isLossless -> "Lossless"
            kbps >= 256 || quality.contains("320", ignoreCase = true) || quality.contains("high", ignoreCase = true) || quality.contains("hq", ignoreCase = true) -> "HQ"
            kbps in 128..255 || quality.contains("128", ignoreCase = true) -> "SQ"
            kbps > 0 -> "LQ"
            else -> "HQ"
        }
    }
}

data class ProxyUrlResult(
    val ok: Boolean,
    val playUri: String = "",
    val fromCache: Boolean = false,
    val error: String = "",
)

data class LyricWord(
    val startMs: Long,
    val durationMs: Long,
    val text: String,
)

data class LyricLine(
    val timeMs: Long,
    val durationMs: Long,
    val text: String,
    val words: List<LyricWord> = emptyList(),
)

data class LyricsResult(
    val ok: Boolean,
    val trackId: String = "",
    val lines: List<LyricLine> = emptyList(),
    val error: String = "",
)

data class DownloadedTrackItem(
    val id: String,
    val name: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val coverUrl: String,
    val coverPath: String,
    val format: String,
    val quality: String,
    val bitrate: Long,
    val size: Long,
    val isLossless: Boolean,
    val isPreview: Boolean,
    val isVip: Boolean,
    val downloadedAt: Long,
) {
    fun effectiveCover(): String = coverPath.ifBlank { coverUrl }

    fun toTrackItem(): TrackItem = TrackItem(
        id = id,
        name = name,
        artist = artist,
        album = album,
        durationMs = durationMs,
        cover = effectiveCover(),
        isVip = isVip,
        isInvalid = false,
        sourcePlatform = if (id.startsWith("lx_")) "lx" else "soda",
    )

    fun formattedSize(): String {
        val mb = size / (1024.0 * 1024.0)
        return if (mb >= 1.0) "%.1f MB".format(mb) else "${(size / 1024L).coerceAtLeast(1)} KB"
    }
}

data class DownloadsListResult(
    val ok: Boolean,
    val tracks: List<DownloadedTrackItem> = emptyList(),
    val totalBytes: Long = 0L,
    val error: String = "",
)

data class DownloadOneResult(
    val ok: Boolean,
    val track: DownloadedTrackItem? = null,
    val error: String = "",
)

data class CacheStats(
    val ok: Boolean,
    val fileCount: Int = 0,
    val totalBytes: Long = 0L,
    val error: String = "",
) {
    fun formattedSize(): String {
        val mb = totalBytes / (1024.0 * 1024.0)
        return if (mb >= 1.0) "%.1f MB".format(mb) else "${totalBytes / 1024L} KB"
    }
}
