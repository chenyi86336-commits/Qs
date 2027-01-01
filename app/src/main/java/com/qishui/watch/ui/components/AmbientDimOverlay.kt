package com.qishui.watch.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateIntOffsetAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.Text
import com.qishui.watch.player.PlaybackManager
import com.qishui.watch.player.PlaybackState
import com.qishui.watch.ui.findActiveLyricIndex
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/**
 * 诚实版软件微光防烧屏层（非系统硬件 Ambient）：
 * - 仅在用户主动开启「微光防烧屏常亮」且播放/歌词页闲置 15 秒后淡入。
 * - 纯 #000000 OLED 黑底 + 低亮度大号时间 + 当前歌名 + 实时单句微光歌词（无歌词时显示歌手）。
 * - 每 60 秒循环微移像素（±5dp）降低 OLED 烧屏风险；轻点任意处即刻唤醒回正常界面。
 */
@Composable
fun AmbientDimOverlay(
    visible: Boolean,
    playbackState: PlaybackState,
    onWake: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val posMs by PlaybackManager.positionMs.collectAsState()
    var clockText by remember { mutableStateOf(SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())) }
    var shiftStep by remember { mutableIntStateOf(0) }

    LaunchedEffect(visible) {
        if (!visible) return@LaunchedEffect
        val fmt = SimpleDateFormat("HH:mm", Locale.getDefault())
        while (true) {
            clockText = fmt.format(Date())
            delay(30_000L)
            clockText = fmt.format(Date())
            delay(30_000L)
            shiftStep = (shiftStep + 1) % 8
        }
    }

    val driftDp = remember(shiftStep) {
        when (shiftStep) {
            0 -> 0f to 0f
            1 -> 4f to -3f
            2 -> -4f to -2f
            3 -> 3f to 4f
            4 -> -3f to 4f
            5 -> 5f to 1f
            6 -> -5f to 0f
            else -> 0f to -4f
        }
    }
    val targetOffset = with(density) {
        IntOffset(driftDp.first.dp.toPx().roundToInt(), driftDp.second.dp.toPx().roundToInt())
    }
    val animOffset by animateIntOffsetAsState(
        targetValue = targetOffset,
        animationSpec = tween(durationMillis = 900),
        label = "ambient_burnin_drift",
    )

    val activeLyric = remember(playbackState.lyrics, posMs) {
        val idx = findActiveLyricIndex(playbackState.lyrics, posMs)
        if (idx in playbackState.lyrics.indices) playbackState.lyrics[idx].text else ""
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(420)),
        exit = fadeOut(tween(180)),
        modifier = modifier.fillMaxSize(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onWake,
                )
                .padding(horizontal = 22.dp, vertical = 20.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier.offset { animOffset },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = clockText,
                    color = Color.White.copy(alpha = 0.56f),
                    fontSize = 32.sp,
                    fontWeight = FontWeight.Light,
                    letterSpacing = 1.sp,
                    maxLines = 1,
                )
                Spacer(modifier = Modifier.height(6.dp))
                val track = playbackState.currentTrack
                Text(
                    text = track?.name ?: "汽水手表",
                    color = Color.White.copy(alpha = 0.48f),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
                val secondLine = activeLyric.ifBlank { track?.artist.orEmpty() }
                if (secondLine.isNotBlank()) {
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = secondLine,
                        color = Color.White.copy(alpha = 0.34f),
                        fontSize = 11.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "轻点唤醒",
                    color = Color.White.copy(alpha = 0.22f),
                    fontSize = 9.5.sp,
                )
            }
        }
    }
}
