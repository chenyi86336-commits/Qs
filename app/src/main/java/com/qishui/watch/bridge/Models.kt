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
