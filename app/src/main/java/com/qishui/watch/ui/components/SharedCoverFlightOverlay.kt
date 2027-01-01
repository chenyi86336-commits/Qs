package com.qishui.watch.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.wear.compose.material3.MaterialTheme
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class CoverFlightDirection { ENTER, EXIT }

data class CoverFlightRequest(
    val id: Long,
    val direction: CoverFlightDirection,
    val sourceRect: Rect,
    val bitmap: Bitmap?,
)

/**
 * 封面共享元素过渡控制器（对标录像 A 曲库 <-> 播放页的连续空间路径）：
 * - 列表行（WearTrackRow）与首页正在播放卡片在布局时登记自身封面的 Root 坐标。
 * - 点歌进播放页时，封面缩略图从该行原位放大并同步圆角变圆飞向中央 12 瓣花瓣位；
 * - 返回列表时，封面从中央播放位逆向缩小飞回列表行原位，视觉空间关系不断裂。
 */
object SharedCoverFlightHost {
    private val rowBoundsMap = LinkedHashMap<String, Rect>(48, 0.75f, true)
    private var lastTappedRect: Rect? = null
    private var lastTappedBitmap: Bitmap? = null
    private var lastTappedTrackId: String = ""

    private val _activeFlight = MutableStateFlow<CoverFlightRequest?>(null)
    val activeFlight: StateFlow<CoverFlightRequest?> = _activeFlight.asStateFlow()

    @Synchronized
    fun registerRowCoverBounds(trackId: String, rect: Rect) {
        if (trackId.isBlank() || rect.width <= 1f || rect.height <= 1f) return
        rowBoundsMap[trackId] = rect
        while (rowBoundsMap.size > 60) {
            val oldest = rowBoundsMap.keys.firstOrNull() ?: break
            rowBoundsMap.remove(oldest)
        }
    }

    @Synchronized
    fun captureTapOrigin(trackId: String, rect: Rect?, bitmap: Bitmap?) {
        val resolved = rect ?: rowBoundsMap[trackId]
        if (resolved != null && resolved.width > 1f) {
            rowBoundsMap[trackId] = resolved
            lastTappedRect = resolved
        }
        lastTappedTrackId = trackId
        lastTappedBitmap = bitmap
    }

    @Synchronized
    fun startEnterFlight(trackId: String, fallbackBitmap: Bitmap? = null, enabled: Boolean = true) {
        if (!enabled) return
        val rect = (if (trackId == lastTappedTrackId) lastTappedRect else null) ?: rowBoundsMap[trackId] ?: return
        val bmp = (if (trackId == lastTappedTrackId) lastTappedBitmap else null) ?: fallbackBitmap
        _activeFlight.value = CoverFlightRequest(
            id = System.nanoTime(),
            direction = CoverFlightDirection.ENTER,
            sourceRect = rect,
            bitmap = bmp,
        )
    }

    @Synchronized
    fun startExitFlight(trackId: String, currentBitmap: Bitmap?, enabled: Boolean = true) {
        if (!enabled) return
        val rect = rowBoundsMap[trackId] ?: lastTappedRect ?: return
        _activeFlight.value = CoverFlightRequest(
            id = System.nanoTime(),
            direction = CoverFlightDirection.EXIT,
            sourceRect = rect,
            bitmap = currentBitmap ?: lastTappedBitmap,
        )
    }

    @Synchronized
    fun clearIfMatches(requestId: Long) {
        if (_activeFlight.value?.id == requestId) {
            _activeFlight.value = null
        }
    }
}

@Composable
fun SharedCoverFlightOverlay(modifier: Modifier = Modifier) {
    val req by SharedCoverFlightHost.activeFlight.collectAsState()
    val active = req ?: return
    val density = LocalDensity.current
    val scheme = MaterialTheme.colorScheme
    val progress = remember(active.id) { Animatable(0f) }

    LaunchedEffect(active.id) {
        progress.snapTo(0f)
        if (active.direction == CoverFlightDirection.ENTER) {
            progress.animateTo(1f, MotionTokens.sharedFlightSpring())
        } else {
            progress.animateTo(1f, MotionTokens.emphasizedTween(MotionTokens.SHARED_COVER_EXIT_MS))
        }
        SharedCoverFlightHost.clearIfMatches(active.id)
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val rootW = with(density) { maxWidth.toPx() }
        val rootH = with(density) { maxHeight.toPx() }
        // 目标圆位与 LxExpressiveMediaControls 中央花瓣主体位置完全一致
        val compact = maxWidth < 205.dp
        val targetDiameterPx = with(density) { (if (compact) 56.dp else 62.dp).toPx() }
        val targetCenterX = rootW * 0.5f
        val targetCenterY = rootH * 0.525f
        val targetRect = Rect(
            left = targetCenterX - targetDiameterPx / 2f,
            top = targetCenterY - targetDiameterPx / 2f,
            right = targetCenterX + targetDiameterPx / 2f,
            bottom = targetCenterY + targetDiameterPx / 2f,
        )

        val p = progress.value.coerceIn(0f, 1.05f)
        val t = if (active.direction == CoverFlightDirection.ENTER) p else (1f - p)
        val clampedT = t.coerceIn(0f, 1f)

        val curLeft = lerp(active.sourceRect.left, targetRect.left, t)
        val curTop = lerp(active.sourceRect.top, targetRect.top, t)
        val curW = lerp(active.sourceRect.width, targetRect.width, t).coerceAtLeast(12f)
        val curH = lerp(active.sourceRect.height, targetRect.height, t).coerceAtLeast(12f)

        // 圆角同步变化：列表行 10dp -> 播放页正圆/花瓣 50%
        val cornerPx = lerp(with(density) { 10.dp.toPx() }, minOf(curW, curH) * 0.5f, clampedT)
        val cornerDp = with(density) { cornerPx.toDp() }
        val wDp = with(density) { curW.toDp() }
        val hDp = with(density) { curH.toDp() }

        // 末尾 15% 柔和淡入真实组件，彻底避免交接闪烁
        val overlayAlpha = when {
            p > 0.85f -> ((1f - p) / 0.15f).coerceIn(0f, 1f)
            else -> 1f
        }

        val imgBmp = remember(active.bitmap) { active.bitmap?.asImageBitmap() }

        Box(
            modifier = Modifier
                .offset { IntOffset(curLeft.roundToInt(), curTop.roundToInt()) }
                .size(width = wDp, height = hDp)
                .graphicsLayer { alpha = overlayAlpha }
                .clip(RoundedCornerShape(cornerDp))
                .background(scheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            if (imgBmp != null) {
                Image(
                    bitmap = imgBmp,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                VectorMusicNoteIcon(color = scheme.primary, size = 22.dp)
            }
        }
    }
}
