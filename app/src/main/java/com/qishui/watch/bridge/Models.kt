package com.qishui.watch.bridge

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
)

data class TracksPage(
    val ok: Boolean,
    val playlistId: String = "",
    val total: Int = 0,
    val offset: Int = 0,
    val hasMore: Boolean = false,
    val tracks: List<TrackItem> = emptyList(),
    val error: String = "",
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
    val note: String = "",
    val fromCache: Boolean = false,
    val error: String = "",
) {
    fun qualityBadgeLabel(): String {
        return when {
            isPreview -> "试听"
            isLossless -> "无损"
            bitrate >= 256_000L || quality.contains("high", ignoreCase = true) || quality.contains("hq", ignoreCase = true) -> "HQ"
            bitrate > 0L -> "${(bitrate / 1000L).coerceAtLeast(64)}k"
            format.isNotBlank() -> format.uppercase()
            else -> "标准"
        }
    }
}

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
