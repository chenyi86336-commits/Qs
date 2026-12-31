package com.qishui.watch.ui.components

import android.content.BroadcastReceiver
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.os.BatteryManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.ListSubHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.RadioButton
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.SwitchButton
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TimeText
import androidx.wear.compose.material3.TimeTextDefaults
import androidx.wear.compose.material3.timeTextCurvedText
import androidx.wear.compose.material3.timeTextSeparator
import com.qishui.watch.bridge.TrackItem
import com.qishui.watch.ui.util.rememberCoverBitmap
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.launch

/** 全局共享封面背景开关提供给所有二级页面 */
val LocalSharedCoverBackdrop = compositionLocalOf<Bitmap?> { null }

/**
 * 1:1 复刻 lx-music-compose `WearTimeText`：
 * - 圆屏采用原生贴边弯曲 `TimeText`（支持可选电量 %）
 * - 方屏自动降级顶部圆角胶囊时钟
 */
@Composable
fun WearCurvedTimeText(
    showBatteryPercent: Boolean = false,
    transparentBackground: Boolean = false,
) {
    val timeSource = TimeTextDefaults.rememberTimeSource(TimeTextDefaults.timeFormat())
    val percent = if (showBatteryPercent) rememberWatchBatteryPercent() else null
    val batteryText = percent?.let { "$it%" }
    val bg = if (transparentBackground) Color.Transparent else MaterialTheme.colorScheme.background.copy(alpha = 0.92f)
    val isRound = LocalConfiguration.current.isScreenRound

    if (isRound) {
        val style = TimeTextDefaults.timeTextStyle(color = MaterialTheme.colorScheme.onBackground)
        if (batteryText == null) {
            TimeText(timeSource = timeSource, backgroundColor = bg) { time ->
                timeTextCurvedText(time, style)
            }
        } else {
            TimeText(timeSource = timeSource, backgroundColor = bg) { time ->
                timeTextCurvedText(time, style)
                timeTextSeparator(style)
                timeTextCurvedText(batteryText, style)
            }
        }
    } else {
        Box(
            modifier = Modifier.fillMaxWidth().padding(top = 3.dp),
            contentAlignment = Alignment.TopCenter,
        ) {
            val time = timeSource.currentTime()
            Text(
                text = if (batteryText == null) time else "$time · $batteryText",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(bg)
                    .padding(horizontal = 6.dp, vertical = 1.dp),
            )
        }
    }
}

@Composable
private fun rememberWatchBatteryPercent(): Int? {
    val context = LocalContext.current.applicationContext
    var percent by remember { mutableStateOf<Int?>(null) }
    DisposableEffect(context) {
        fun readIntent(intent: Intent?) {
            if (intent == null) return
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
            if (level >= 0 && scale > 0) {
                percent = ((level * 100f) / scale).roundToInt().coerceIn(0, 100)
            }
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) = readIntent(intent)
        }
        val sticky = runCatching { context.registerReceiver(receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) }.getOrNull()
        readIntent(sticky)
        onDispose {
            runCatching { context.unregisterReceiver(receiver) }
        }
    }
    return percent
}

/**
 * 1:1 复刻 lx-music-compose `WearPageBackground`：
 * 默认纯 OLED 极黑（零杂乱渐变）；若用户在「外观设置」开启了「全站共享封面背景」，则透出 88% 压暗的模糊专辑封面。
 */
@Composable
fun WearPageSurfaceBackdrop(modifier: Modifier = Modifier) {
    val sharedBmp = LocalSharedCoverBackdrop.current
    if (sharedBmp != null) {
        WearArtworkBackdrop(bitmap = sharedBmp, scrimAlpha = 0.88f, modifier = modifier)
    } else {
        Box(modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))
    }
}

/**
 * 1:1 对齐 lx-music-compose 原生 Wear Compose Material3 `FilledTonalButton`（完全零玻璃！）
 */
@Composable
fun WearM3ListButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    secondaryLabel: String? = null,
    highlighted: Boolean = false,
    destructive: Boolean = false,
    enabled: Boolean = true,
    transformation: SurfaceTransformation? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val colors = when {
        destructive -> ButtonDefaults.filledTonalButtonColors(
            containerColor = scheme.errorContainer,
            contentColor = scheme.onErrorContainer,
            secondaryContentColor = scheme.onErrorContainer.copy(alpha = 0.84f),
            iconColor = scheme.onErrorContainer,
        )
        highlighted -> ButtonDefaults.filledTonalButtonColors(
            containerColor = scheme.primaryContainer,
            contentColor = scheme.onPrimaryContainer,
            secondaryContentColor = scheme.onPrimaryContainer.copy(alpha = 0.84f),
            iconColor = scheme.primary,
        )
        else -> ButtonDefaults.filledTonalButtonColors()
    }

    if (trailingContent == null) {
        FilledTonalButton(
            onClick = onClick,
            enabled = enabled,
            modifier = modifier.fillMaxWidth(),
            colors = colors,
            transformation = transformation,
            icon = leadingIcon?.let { iconSlot ->
                {
                    Box(modifier = Modifier.size(22.dp), contentAlignment = Alignment.Center) {
                        iconSlot()
                    }
                }
            },
            label = {
                Text(
                    text = label,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            secondaryLabel = secondaryLabel?.takeIf { it.isNotBlank() }?.let { sub ->
                {
                    Text(
                        text = sub,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            },
        )
    } else {
        Button(
            onClick = onClick,
            enabled = enabled,
            modifier = modifier.fillMaxWidth(),
            colors = colors,
            transformation = transformation,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (leadingIcon != null) {
                    Box(modifier = Modifier.size(22.dp), contentAlignment = Alignment.Center) {
                        leadingIcon()
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (!secondaryLabel.isNullOrBlank()) {
                        Text(
                            text = secondaryLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(modifier = Modifier.width(6.dp))
                trailingContent()
            }
        }
    }
}

/**
 * 1:1 复刻 lx-music-compose `WearTrackRow.kt`（原生 Wear MD3 `Button` + `icon`/`label`/`secondaryLabel` 槽位）
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun WearTrackRow(
    track: TrackItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isCurrent: Boolean = false,
    isPlaying: Boolean = false,
    isOffline: Boolean = false,
    sourceBadge: String? = null,
    transformation: SurfaceTransformation? = null,
) {
    val coverBmp = rememberCoverBitmap(track.cover, maxSizePx = 80)
    val scheme = MaterialTheme.colorScheme
    val colors = if (isCurrent) {
        ButtonDefaults.filledTonalButtonColors(
            containerColor = scheme.primaryContainer,
            contentColor = scheme.primary,
            secondaryContentColor = scheme.onPrimaryContainer.copy(alpha = 0.88f),
            iconColor = scheme.primary,
        )
    } else {
        ButtonDefaults.filledTonalButtonColors()
    }

    val dur = formatTrackDuration(track.durationMs)
    val artistText = when {
        track.artist.isNotBlank() && dur.isNotBlank() -> "${track.artist} · $dur"
        track.artist.isNotBlank() -> track.artist
        else -> if (isCurrent) (if (isPlaying) "播放中" else "已暂停") else "未知歌手"
    }

    Button(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        colors = colors,
        contentPadding = PaddingValues(start = 8.dp, top = 6.dp, end = 14.dp, bottom = 6.dp),
        transformation = transformation,
        icon = {
            WearTrackCover(
                bitmap = coverBmp,
                size = 36.dp,
                isCurrent = isCurrent,
                isPlaying = isPlaying,
            )
        },
        label = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = track.name,
                    fontWeight = if (isCurrent) FontWeight.SemiBold else null,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .then(
                            if (isCurrent) {
                                Modifier.basicMarquee(
                                    iterations = Int.MAX_VALUE,
                                    initialDelayMillis = 1200,
                                    repeatDelayMillis = 1800,
                                )
                            } else {
                                Modifier
                            }
                        ),
                )
                if (isOffline) {
                    WearCompactBadge(
                        label = "离线",
                        containerColor = scheme.secondary,
                        contentColor = scheme.onSecondary,
                    )
                } else if (track.isVip && !track.isLxTrack() && !track.id.startsWith("local_uri:")) {
                    WearCompactBadge(
                        label = "VIP",
                        containerColor = scheme.surfaceContainerHigh,
                        contentColor = scheme.primary,
                    )
                }
            }
        },
        secondaryLabel = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (isCurrent) {
                    WearStatusDot(isPlaying = isPlaying)
                }
                if (!sourceBadge.isNullOrBlank()) {
                    WearCompactBadge(
                        label = sourceBadge,
                        containerColor = scheme.secondaryContainer,
                        contentColor = scheme.onSecondaryContainer,
                    )
                }
                Text(
                    text = artistText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
    )
}

@Composable
fun WearTrackCover(
    bitmap: Bitmap?,
    size: Dp = 36.dp,
    isCurrent: Boolean = false,
    isPlaying: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val fallbackBg = if (isCurrent) scheme.primary.copy(alpha = 0.22f) else scheme.surfaceContainerHigh
    val fallbackTint = if (isCurrent) scheme.primary else scheme.onSurfaceVariant

    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(10.dp))
            .background(fallbackBg),
        contentAlignment = Alignment.Center,
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            VectorMusicNoteIcon(color = fallbackTint, size = 18.dp)
        }
        if (isCurrent) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.50f)),
                contentAlignment = Alignment.Center,
            ) {
                if (isPlaying) {
                    WearEqualizerBars(color = scheme.primary)
                } else {
                    VectorPauseIcon(color = scheme.primary, size = 17.dp)
                }
            }
        }
    }
}

@Composable
fun WearEqualizerBars(color: Color = MaterialTheme.colorScheme.primary) {
    val transition = rememberInfiniteTransition(label = "wear_eq_bars")
    val bar1 by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.95f,
        animationSpec = infiniteRepeatable(tween(520, easing = LinearEasing), RepeatMode.Reverse),
        label = "eq_b1",
    )
    val bar2 by transition.animateFloat(
        initialValue = 0.92f,
        targetValue = 0.30f,
        animationSpec = infiniteRepeatable(tween(420, easing = LinearEasing), RepeatMode.Reverse),
        label = "eq_b2",
    )
    val bar3 by transition.animateFloat(
        initialValue = 0.45f,
        targetValue = 0.85f,
        animationSpec = infiniteRepeatable(tween(600, easing = LinearEasing), RepeatMode.Reverse),
        label = "eq_b3",
    )
    Row(
        modifier = Modifier.height(14.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        listOf(bar1, bar2, bar3).forEach { fraction ->
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .fillMaxHeight(fraction.coerceIn(0.25f, 1f))
                    .clip(RoundedCornerShape(1.5.dp))
                    .background(color),
            )
        }
    }
}

@Composable
fun WearStatusDot(isPlaying: Boolean) {
    val accent = MaterialTheme.colorScheme.primary
    Box(
        modifier = Modifier
            .size(6.dp)
            .clip(CircleShape)
            .then(
                if (isPlaying) {
                    Modifier.background(accent)
                } else {
                    Modifier.border(1.2.dp, accent.copy(alpha = 0.85f), CircleShape)
                },
            ),
    )
}

@Composable
fun WearCompactBadge(
    label: String,
    containerColor: Color = MaterialTheme.colorScheme.secondaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onSecondaryContainer,
) {
    Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        fontSize = 9.sp,
        fontWeight = FontWeight.Medium,
        maxLines = 1,
        color = contentColor,
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(containerColor)
            .padding(horizontal = 4.dp),
    )
}

/**
 * 原生 Wear OS Material3 `SwitchButton` 封装（1:1 对齐 lx-music-compose）
 */
@Composable
fun WearM3SwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    secondaryLabel: String? = null,
    transformation: SurfaceTransformation? = null,
) {
    SwitchButton(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier.fillMaxWidth(),
        transformation = transformation,
        label = { Text(text = label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        secondaryLabel = secondaryLabel?.takeIf { it.isNotBlank() }?.let { sub ->
            { Text(text = sub, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        },
    )
}

/**
 * 原生 Wear OS Material3 `RadioButton` 封装（1:1 对齐 lx-music-compose）
 */
@Composable
fun WearM3RadioRow(
    label: String,
    selected: Boolean,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
    secondaryLabel: String? = null,
    transformation: SurfaceTransformation? = null,
) {
    RadioButton(
        selected = selected,
        onSelect = onSelect,
        modifier = modifier.fillMaxWidth(),
        transformation = transformation,
        label = { Text(text = label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        secondaryLabel = secondaryLabel?.takeIf { it.isNotBlank() }?.let { sub ->
            { Text(text = sub, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        },
    )
}

@Composable
fun WearM3ListSubHeader(
    title: String,
    modifier: Modifier = Modifier,
    transformation: SurfaceTransformation? = null,
) {
    ListSubHeader(
        modifier = modifier.fillMaxWidth(),
        transformation = transformation,
    ) {
        Text(text = title, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * 1:1 对齐 Wear OS 文本输入弹窗（支持「一键粘贴剪贴板」，专门解决手表粘贴 .js 链接不便的痛点！）
 */
@Composable
fun WearTextInputOverlay(
    visible: Boolean,
    title: String,
    placeholder: String,
    initialText: String = "",
    confirmLabel: String = "确定",
    showPasteButton: Boolean = true,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    if (!visible) return
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    var text by remember(visible, initialText) { mutableStateOf(initialText) }
    var pasteHint by remember(visible) { mutableStateOf("") }

    fun pasteFromClipboard() {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val clip = cm?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()?.trim()
        if (!clip.isNullOrBlank()) {
            text = clip
            pasteHint = "已粘贴剪贴板内容"
        } else {
            pasteHint = "剪贴板为空"
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(scheme.background)
            .padding(horizontal = 16.dp, vertical = 26.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = scheme.onSurface,
                textAlign = TextAlign.Center,
                maxLines = 1,
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(scheme.surfaceContainerHigh)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                if (text.isEmpty()) {
                    Text(
                        text = placeholder,
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant.copy(alpha = 0.70f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BasicTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    textStyle = TextStyle(
                        color = scheme.onSurface,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                    cursorBrush = SolidColor(scheme.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = {
                        if (text.isNotBlank()) onConfirm(text.trim())
                    }),
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            if (pasteHint.isNotBlank()) {
                Text(
                    text = pasteHint,
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.primary,
                    maxLines = 1,
                )
            }

            if (showPasteButton) {
                FilledTonalButton(
                    onClick = ::pasteFromClipboard,
                    modifier = Modifier.fillMaxWidth().height(36.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    label = { Text("一键粘贴剪贴板", fontSize = 11.5.sp, maxLines = 1) },
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                FilledTonalButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f).height(38.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    label = { Text("取消", fontSize = 12.sp, maxLines = 1) },
                )
                Button(
                    onClick = { if (text.isNotBlank()) onConfirm(text.trim()) },
                    enabled = text.isNotBlank(),
                    modifier = Modifier.weight(1f).height(38.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    label = { Text(confirmLabel, fontSize = 12.sp, maxLines = 1) },
                )
            }
        }
    }
}

/**
 * 轻量自研左滑露出操作行（与右滑返回手势零冲突）
 */
@Composable
fun WearSwipeActionRow(
    actionLabel: String,
    actionContainerColor: Color,
    actionContentColor: Color,
    onAction: () -> Unit,
    modifier: Modifier = Modifier,
    actionWidthDp: Dp = 62.dp,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val maxRevealPx = with(density) { actionWidthDp.toPx() }
    val offsetX = remember { Animatable(0f) }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(26.dp)),
    ) {
        if (offsetX.value < -4f) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .width(actionWidthDp)
                    .height(48.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(actionContainerColor)
                    .clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        scope.launch { offsetX.animateTo(0f, spring(stiffness = Spring.StiffnessMedium)) }
                        onAction()
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = actionLabel,
                    color = actionContentColor,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(offsetX.value.roundToInt(), 0) }
                .pointerInput(maxRevealPx) {
                    detectHorizontalDragGestures(
                        onHorizontalDrag = { _, dragAmount ->
                            val target = (offsetX.value + dragAmount).coerceIn(-maxRevealPx, 0f)
                            scope.launch { offsetX.snapTo(target) }
                        },
                        onDragEnd = {
                            scope.launch {
                                if (offsetX.value < -maxRevealPx * 0.45f) {
                                    offsetX.animateTo(-maxRevealPx, spring(stiffness = Spring.StiffnessMedium))
                                } else {
                                    offsetX.animateTo(0f, spring(stiffness = Spring.StiffnessMedium))
                                }
                            }
                        },
                        onDragCancel = {
                            scope.launch { offsetX.animateTo(0f, spring(stiffness = Spring.StiffnessMedium)) }
                        },
                    )
                },
        ) {
            content()
        }
    }
}

// ============================================================
// 零玻璃兼容层（确保 QrLoginScreen / LxImportQrScreen 也自动转为纯黑 OLED + 原生实心 MD3）
// ============================================================

@Composable
fun AmbientBackdropCanvas(
    accentColor: Color = MaterialTheme.colorScheme.primary,
    secondaryColor: Color = MaterialTheme.colorScheme.secondary,
    intensity: Float = 0.0f,
    modifier: Modifier = Modifier,
) {
    // 1:1 复刻 lx-music-compose：列表与常规页严守纯净 OLED 极黑（若开启共享封面则透出模糊封面暗底）
    WearPageSurfaceBackdrop(modifier = modifier)
}

@Composable
fun ObsidianGlassCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 24.dp,
    highlighted: Boolean = false,
    accentGlow: Color = MaterialTheme.colorScheme.primary,
    contentPadding: PaddingValues = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val haptic = LocalHapticFeedback.current
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.97f else 1f,
        animationSpec = spring(dampingRatio = 0.70f, stiffness = 700f),
        label = "solid_card_scale",
    )
    val shape = RoundedCornerShape(cornerRadius)
    val bgColor = when {
        highlighted -> scheme.primaryContainer
        isPressed -> scheme.surfaceContainerHigh
        else -> scheme.surfaceContainer
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(bgColor)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                },
            )
            .padding(contentPadding),
        content = content,
    )
}

@Composable
fun SectionLabelRow(
    title: String,
    trailing: String = "",
    accentColor: Color = MaterialTheme.colorScheme.primary,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 12.dp, end = 12.dp, top = 5.dp, bottom = 1.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
        if (trailing.isNotBlank()) {
            Text(
                text = trailing,
                style = MaterialTheme.typography.labelSmall,
                color = accentColor,
                maxLines = 1,
            )
        }
    }
}

fun platformBrandColor(platformCode: String): Color {
    return when (platformCode.trim().lowercase()) {
        "tx" -> Color(0xFF31D684)
        "wy" -> Color(0xFFFF5C6C)
        "kw" -> Color(0xFFFFC14D)
        "kg" -> Color(0xFF47B2FF)
        "mg" -> Color(0xFFDF7BFF)
        "soda" -> Color(0xFF47FFB8)
        else -> Color(0xFFB9C6FF)
    }
}

@Composable
fun PlatformColorBadge(platformCode: String, label: String) {
    val tint = platformBrandColor(platformCode)
    WearCompactBadge(label = label, containerColor = tint.copy(alpha = 0.20f), contentColor = tint)
}

@Composable
fun QishuiLoadingRing(
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
    strokeWidth: Dp = 3.dp,
    color: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
) {
    CircularProgressIndicator(
        modifier = modifier.size(size),
        strokeWidth = strokeWidth,
    )
}

@Composable
fun AccentBadge(
    label: String,
    containerColor: Color = MaterialTheme.colorScheme.secondaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onSecondaryContainer,
) {
    WearCompactBadge(label = label, containerColor = containerColor, contentColor = contentColor)
}

@Composable
fun CoverThumbnail(
    bitmap: Bitmap?,
    fallbackText: String = "♪",
    size: Dp = 36.dp,
    cornerRadius: Dp = 10.dp,
    isPlayingOverlay: Boolean = false,
) {
    WearTrackCover(bitmap = bitmap, size = size, isCurrent = isPlayingOverlay, isPlaying = isPlayingOverlay)
}

@Composable
fun MiniEqualizerBars(
    isPlaying: Boolean,
    color: Color = MaterialTheme.colorScheme.primary,
    width: Dp = 14.dp,
    height: Dp = 12.dp,
) {
    val phase = if (isPlaying) {
        val transition = rememberInfiniteTransition(label = "mini_eq")
        val value by transition.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(tween(1050, easing = LinearEasing), RepeatMode.Restart),
            label = "mini_eq_phase",
        )
        value
    } else {
        0f
    }

    Canvas(modifier = Modifier.size(width = width, height = height)) {
        val barCount = 3
        val gap = size.width * 0.14f
        val barW = (size.width - gap * (barCount - 1)) / barCount
        val phases = floatArrayOf(0f, 1.9f, 3.6f)
        for (i in 0 until barCount) {
            val amp = if (isPlaying) 0.28f + 0.72f * abs(sin(phase + phases[i])) else 0.28f + 0.14f * i
            val barH = size.height * amp
            val x = i * (barW + gap)
            drawRoundRect(
                color = color,
                topLeft = Offset(x, size.height - barH),
                size = Size(barW, barH),
                cornerRadius = CornerRadius(barW / 2f, barW / 2f),
            )
        }
    }
}

@Composable
fun NowPlayingMiniCard(
    track: TrackItem,
    isPlaying: Boolean,
    isPreparing: Boolean,
    isRoaming: Boolean,
    onOpenPlayer: () -> Unit,
    onTogglePlayPause: () -> Unit,
    modifier: Modifier = Modifier,
) {
    WearTrackRow(
        track = track,
        onClick = onOpenPlayer,
        isCurrent = true,
        isPlaying = isPlaying,
        sourceBadge = if (isRoaming) "漫游" else if (track.isLxTrack()) track.sourcePlatform.uppercase() else null,
        modifier = modifier,
    )
}

fun formatMillis(ms: Long): String {
    if (ms <= 0L) return "0:00"
    val totalSec = ms / 1000L
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return "%d:%02d".format(mins, secs)
}

fun formatTrackDuration(durationMs: Long): String {
    if (durationMs <= 0L) return ""
    return formatMillis(durationMs)
}

// ============================================================
// 统一精细线宽矢量图标库（免 material-icons-extended 体积膨胀）
// ============================================================

@Composable
fun VectorMusicNoteIcon(color: Color, size: Dp = 18.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = w * 0.11f
        drawCircle(color, w * 0.15f, Offset(w * 0.36f, h * 0.72f))
        drawLine(color, Offset(w * 0.48f, h * 0.70f), Offset(w * 0.48f, h * 0.22f), stroke, StrokeCap.Round)
        drawLine(color, Offset(w * 0.48f, h * 0.22f), Offset(w * 0.76f, h * 0.30f), stroke, StrokeCap.Round)
    }
}

@Composable
fun VectorTimerIcon(color: Color, size: Dp = 18.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = w * 0.10f
        drawCircle(color, w * 0.36f, Offset(w * 0.50f, h * 0.54f), style = Stroke(stroke))
        drawLine(color, Offset(w * 0.40f, h * 0.12f), Offset(w * 0.60f, h * 0.12f), stroke, StrokeCap.Round)
        drawLine(color, Offset(w * 0.50f, h * 0.54f), Offset(w * 0.50f, h * 0.34f), stroke, StrokeCap.Round)
        drawLine(color, Offset(w * 0.50f, h * 0.54f), Offset(w * 0.66f, h * 0.54f), stroke, StrokeCap.Round)
    }
}

@Composable
fun VectorSpeedIcon(color: Color, size: Dp = 18.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = w * 0.10f
        drawArc(color, 150f, 240f, false, Offset(w * 0.14f, h * 0.18f), Size(w * 0.72f, h * 0.72f), style = Stroke(stroke, cap = StrokeCap.Round))
        drawLine(color, Offset(w * 0.50f, h * 0.56f), Offset(w * 0.72f, h * 0.36f), stroke, StrokeCap.Round)
        drawCircle(color, w * 0.08f, Offset(w * 0.50f, h * 0.56f))
    }
}

@Composable
fun VectorHistoryIcon(color: Color, size: Dp = 16.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = w * 0.10f
        drawArc(color, -45f, 270f, false, Offset(w * 0.16f, h * 0.16f), Size(w * 0.68f, h * 0.68f), style = Stroke(stroke, cap = StrokeCap.Round))
        drawLine(color, Offset(w * 0.50f, h * 0.32f), Offset(w * 0.50f, h * 0.52f), stroke, StrokeCap.Round)
        drawLine(color, Offset(w * 0.50f, h * 0.52f), Offset(w * 0.66f, h * 0.62f), stroke, StrokeCap.Round)
    }
}

@Composable
fun VectorWaveformIcon(color: Color, size: Dp = 18.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = w * 0.11f
        drawLine(color, Offset(w * 0.18f, h * 0.38f), Offset(w * 0.18f, h * 0.62f), stroke, StrokeCap.Round)
        drawLine(color, Offset(w * 0.39f, h * 0.20f), Offset(w * 0.39f, h * 0.80f), stroke, StrokeCap.Round)
        drawLine(color, Offset(w * 0.61f, h * 0.30f), Offset(w * 0.61f, h * 0.70f), stroke, StrokeCap.Round)
        drawLine(color, Offset(w * 0.82f, h * 0.42f), Offset(w * 0.82f, h * 0.58f), stroke, StrokeCap.Round)
    }
}

@Composable
fun VectorPlaylistIcon(color: Color, size: Dp = 18.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = w * 0.10f
        drawLine(color, Offset(w * 0.16f, h * 0.28f), Offset(w * 0.76f, h * 0.28f), stroke, StrokeCap.Round)
        drawLine(color, Offset(w * 0.16f, h * 0.50f), Offset(w * 0.76f, h * 0.50f), stroke, StrokeCap.Round)
        drawLine(color, Offset(w * 0.16f, h * 0.72f), Offset(w * 0.52f, h * 0.72f), stroke, StrokeCap.Round)
        drawCircle(color, w * 0.10f, Offset(w * 0.74f, h * 0.72f))
    }
}

@Composable
fun VectorQueueIcon(color: Color, size: Dp = 18.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = w * 0.10f
        drawLine(color, Offset(w * 0.16f, h * 0.26f), Offset(w * 0.84f, h * 0.26f), stroke, StrokeCap.Round)
        drawLine(color, Offset(w * 0.16f, h * 0.50f), Offset(w * 0.84f, h * 0.50f), stroke, StrokeCap.Round)
        drawLine(color, Offset(w * 0.16f, h * 0.74f), Offset(w * 0.60f, h * 0.74f), stroke, StrokeCap.Round)
    }
}

@Composable
fun VectorArrowBackIcon(color: Color, size: Dp = 16.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = w * 0.11f
        drawLine(color, Offset(w * 0.22f, h * 0.50f), Offset(w * 0.80f, h * 0.50f), stroke, StrokeCap.Round)
        drawLine(color, Offset(w * 0.46f, h * 0.24f), Offset(w * 0.22f, h * 0.50f), stroke, StrokeCap.Round)
        drawLine(color, Offset(w * 0.46f, h * 0.76f), Offset(w * 0.22f, h * 0.50f), stroke, StrokeCap.Round)
    }
}

@Composable
fun VectorLockIcon(color: Color, size: Dp = 16.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = w * 0.10f
        drawArc(
            color = color,
            startAngle = 180f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = Offset(w * 0.30f, h * 0.16f),
            size = Size(w * 0.40f, h * 0.40f),
            style = Stroke(width = stroke, cap = StrokeCap.Round),
        )
        drawRoundRect(
            color = color,
            topLeft = Offset(w * 0.22f, h * 0.44f),
            size = Size(w * 0.56f, h * 0.42f),
            cornerRadius = CornerRadius(w * 0.10f, w * 0.10f),
            style = Stroke(width = stroke),
        )
    }
}

@Composable
fun VectorLinkIcon(color: Color, size: Dp = 16.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = w * 0.11f
        drawRoundRect(color, Offset(w * 0.12f, h * 0.34f), Size(w * 0.36f, h * 0.32f), CornerRadius(w * 0.16f, w * 0.16f), Stroke(stroke))
        drawRoundRect(color, Offset(w * 0.52f, h * 0.34f), Size(w * 0.36f, h * 0.32f), CornerRadius(w * 0.16f, w * 0.16f), Stroke(stroke))
        drawLine(color, Offset(w * 0.36f, h * 0.50f), Offset(w * 0.64f, h * 0.50f), stroke, StrokeCap.Round)
    }
}

@Composable
fun VectorMemoryIcon(color: Color, size: Dp = 16.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = w * 0.10f
        drawRoundRect(color, Offset(w * 0.26f, h * 0.26f), Size(w * 0.48f, h * 0.48f), CornerRadius(w * 0.08f, w * 0.08f), Stroke(stroke))
        drawLine(color, Offset(w * 0.40f, h * 0.12f), Offset(w * 0.40f, h * 0.24f), stroke, StrokeCap.Round)
        drawLine(color, Offset(w * 0.60f, h * 0.12f), Offset(w * 0.60f, h * 0.24f), stroke, StrokeCap.Round)
        drawLine(color, Offset(w * 0.40f, h * 0.76f), Offset(w * 0.40f, h * 0.88f), stroke, StrokeCap.Round)
        drawLine(color, Offset(w * 0.60f, h * 0.76f), Offset(w * 0.60f, h * 0.88f), stroke, StrokeCap.Round)
    }
}

@Composable
fun VectorRefreshIcon(color: Color, size: Dp = 16.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = w * 0.11f
        drawArc(
            color = color,
            startAngle = -40f,
            sweepAngle = 290f,
            useCenter = false,
            topLeft = Offset(w * 0.18f, h * 0.18f),
            size = Size(w * 0.64f, h * 0.64f),
            style = Stroke(width = stroke, cap = StrokeCap.Round),
        )
        drawLine(color, Offset(w * 0.76f, h * 0.18f), Offset(w * 0.76f, h * 0.40f), stroke, StrokeCap.Round)
        drawLine(color, Offset(w * 0.56f, h * 0.40f), Offset(w * 0.76f, h * 0.40f), stroke, StrokeCap.Round)
    }
}

@Composable
fun VectorSwapIcon(color: Color, size: Dp = 16.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = w * 0.11f
        drawLine(color, Offset(w * 0.18f, h * 0.36f), Offset(w * 0.82f, h * 0.36f), stroke, StrokeCap.Round)
        drawLine(color, Offset(w * 0.64f, h * 0.20f), Offset(w * 0.82f, h * 0.36f), stroke, StrokeCap.Round)
        drawLine(color, Offset(w * 0.82f, h * 0.64f), Offset(w * 0.18f, h * 0.64f), stroke, StrokeCap.Round)
        drawLine(color, Offset(w * 0.36f, h * 0.80f), Offset(w * 0.18f, h * 0.64f), stroke, StrokeCap.Round)
    }
}

@Composable
fun VectorChevronRightIcon(color: Color, size: Dp = 14.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val path = Path().apply {
            moveTo(w * 0.36f, h * 0.22f)
            lineTo(w * 0.66f, h * 0.50f)
            lineTo(w * 0.36f, h * 0.78f)
        }
        drawPath(path, color = color, style = Stroke(width = w * 0.12f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
fun VectorCloseIcon(color: Color, size: Dp = 14.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = w * 0.13f
        drawLine(color, Offset(w * 0.26f, h * 0.26f), Offset(w * 0.74f, h * 0.74f), stroke, StrokeCap.Round)
        drawLine(color, Offset(w * 0.74f, h * 0.26f), Offset(w * 0.26f, h * 0.74f), stroke, StrokeCap.Round)
    }
}

@Composable
fun VectorPaletteIcon(color: Color, size: Dp = 16.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        drawCircle(color = color, radius = w * 0.38f, center = Offset(w * 0.50f, h * 0.50f), style = Stroke(width = w * 0.10f))
        drawCircle(color = color, radius = w * 0.08f, center = Offset(w * 0.36f, h * 0.40f))
        drawCircle(color = color, radius = w * 0.08f, center = Offset(w * 0.56f, h * 0.34f))
        drawCircle(color = color, radius = w * 0.08f, center = Offset(w * 0.66f, h * 0.54f))
    }
}

@Composable
fun VectorHeartIcon(color: Color, filled: Boolean, size: Dp = 18.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val path = Path().apply {
            moveTo(w * 0.50f, h * 0.86f)
            cubicTo(w * 0.14f, h * 0.62f, w * 0.08f, h * 0.34f, w * 0.24f, h * 0.20f)
            cubicTo(w * 0.35f, h * 0.11f, w * 0.46f, h * 0.18f, w * 0.50f, h * 0.29f)
            cubicTo(w * 0.54f, h * 0.18f, w * 0.65f, h * 0.11f, w * 0.76f, h * 0.20f)
            cubicTo(w * 0.92f, h * 0.34f, w * 0.86f, h * 0.62f, w * 0.50f, h * 0.86f)
            close()
        }
        if (filled) {
            drawPath(path = path, color = color, style = Fill)
        } else {
            drawPath(path = path, color = color, style = Stroke(width = w * 0.11f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

@Composable
fun VectorRadioIcon(color: Color, size: Dp = 18.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = w * 0.10f
        drawCircle(color = color, radius = w * 0.12f, center = Offset(w * 0.50f, h * 0.54f))
        drawArc(color, -150f, 120f, false, Offset(w * 0.26f, h * 0.30f), Size(w * 0.48f, h * 0.48f), style = Stroke(stroke, cap = StrokeCap.Round))
        drawArc(color.copy(alpha = 0.72f), -150f, 120f, false, Offset(w * 0.10f, h * 0.14f), Size(w * 0.80f, h * 0.80f), style = Stroke(stroke, cap = StrokeCap.Round))
    }
}

@Composable
fun VectorDownloadIcon(color: Color, size: Dp = 16.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = w * 0.11f
        drawLine(color, Offset(w * 0.50f, h * 0.16f), Offset(w * 0.50f, h * 0.66f), stroke, StrokeCap.Round)
        drawLine(color, Offset(w * 0.28f, h * 0.46f), Offset(w * 0.50f, h * 0.68f), stroke, StrokeCap.Round)
        drawLine(color, Offset(w * 0.72f, h * 0.46f), Offset(w * 0.50f, h * 0.68f), stroke, StrokeCap.Round)
        drawLine(color, Offset(w * 0.20f, h * 0.84f), Offset(w * 0.80f, h * 0.84f), stroke, StrokeCap.Round)
    }
}

@Composable
fun VectorCheckIcon(color: Color, size: Dp = 16.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val path = Path().apply {
            moveTo(w * 0.20f, h * 0.52f)
            lineTo(w * 0.42f, h * 0.74f)
            lineTo(w * 0.82f, h * 0.28f)
        }
        drawPath(path, color = color, style = Stroke(width = w * 0.12f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
fun VectorSearchIcon(color: Color, size: Dp = 16.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = w * 0.11f
        drawCircle(color, w * 0.28f, Offset(w * 0.44f, h * 0.44f), style = Stroke(width = stroke))
        drawLine(color, Offset(w * 0.65f, h * 0.65f), Offset(w * 0.84f, h * 0.84f), stroke, StrokeCap.Round)
    }
}

@Composable
fun VectorTuneIcon(color: Color, size: Dp = 16.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = w * 0.10f
        drawLine(color, Offset(w * 0.16f, h * 0.30f), Offset(w * 0.84f, h * 0.30f), stroke, StrokeCap.Round)
        drawCircle(color, w * 0.10f, Offset(w * 0.36f, h * 0.30f))
        drawLine(color, Offset(w * 0.16f, h * 0.70f), Offset(w * 0.84f, h * 0.70f), stroke, StrokeCap.Round)
        drawCircle(color, w * 0.10f, Offset(w * 0.64f, h * 0.70f))
    }
}

@Composable
fun VectorTrashIcon(color: Color, size: Dp = 15.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = w * 0.10f
        drawLine(color, Offset(w * 0.20f, h * 0.26f), Offset(w * 0.80f, h * 0.26f), stroke, StrokeCap.Round)
        drawLine(color, Offset(w * 0.38f, h * 0.16f), Offset(w * 0.62f, h * 0.16f), stroke, StrokeCap.Round)
        drawRoundRect(color, Offset(w * 0.26f, h * 0.26f), Size(w * 0.48f, h * 0.58f), CornerRadius(w * 0.08f, w * 0.08f), Stroke(stroke))
        drawLine(color, Offset(w * 0.42f, h * 0.42f), Offset(w * 0.42f, h * 0.68f), stroke * 0.85f, StrokeCap.Round)
        drawLine(color, Offset(w * 0.58f, h * 0.42f), Offset(w * 0.58f, h * 0.68f), stroke * 0.85f, StrokeCap.Round)
    }
}

@Composable
fun VectorFolderIcon(color: Color, size: Dp = 16.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val path = Path().apply {
            moveTo(w * 0.12f, h * 0.26f)
            lineTo(w * 0.42f, h * 0.26f)
            lineTo(w * 0.52f, h * 0.36f)
            lineTo(w * 0.88f, h * 0.36f)
            lineTo(w * 0.88f, h * 0.78f)
            lineTo(w * 0.12f, h * 0.78f)
            close()
        }
        drawPath(path, color = color, style = Stroke(width = w * 0.10f, join = StrokeJoin.Round, cap = StrokeCap.Round))
    }
}

@Composable
fun VectorFileJsIcon(color: Color, size: Dp = 16.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = w * 0.10f
        drawRoundRect(color, Offset(w * 0.18f, h * 0.12f), Size(w * 0.64f, h * 0.76f), CornerRadius(w * 0.12f, w * 0.12f), Stroke(stroke))
        drawLine(color, Offset(w * 0.34f, h * 0.42f), Offset(w * 0.66f, h * 0.42f), stroke * 0.9f, StrokeCap.Round)
        drawLine(color, Offset(w * 0.34f, h * 0.62f), Offset(w * 0.58f, h * 0.62f), stroke * 0.9f, StrokeCap.Round)
    }
}

@Composable
fun VectorPluginIcon(color: Color, size: Dp = 16.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = w * 0.11f
        drawLine(color, Offset(w * 0.36f, h * 0.16f), Offset(w * 0.36f, h * 0.38f), stroke, StrokeCap.Round)
        drawLine(color, Offset(w * 0.64f, h * 0.16f), Offset(w * 0.64f, h * 0.38f), stroke, StrokeCap.Round)
        drawRoundRect(color, Offset(w * 0.24f, h * 0.38f), Size(w * 0.52f, h * 0.30f), CornerRadius(w * 0.14f, w * 0.14f), Stroke(stroke))
        drawLine(color, Offset(w * 0.50f, h * 0.68f), Offset(w * 0.50f, h * 0.86f), stroke, StrokeCap.Round)
    }
}

@Composable
fun VectorQrIcon(color: Color, size: Dp = 16.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = w * 0.09f
        drawRoundRect(color, Offset(w * 0.14f, h * 0.14f), Size(w * 0.28f, h * 0.28f), CornerRadius(2f, 2f), Stroke(stroke))
        drawRoundRect(color, Offset(w * 0.58f, h * 0.14f), Size(w * 0.28f, h * 0.28f), CornerRadius(2f, 2f), Stroke(stroke))
        drawRoundRect(color, Offset(w * 0.14f, h * 0.58f), Size(w * 0.28f, h * 0.28f), CornerRadius(2f, 2f), Stroke(stroke))
        drawCircle(color, w * 0.06f, Offset(w * 0.64f, h * 0.64f))
        drawCircle(color, w * 0.06f, Offset(w * 0.80f, h * 0.80f))
        drawCircle(color, w * 0.05f, Offset(w * 0.80f, h * 0.62f))
    }
}

@Composable
fun VectorPlayIcon(color: Color, size: Dp = 20.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val path = Path().apply {
            moveTo(w * 0.28f, h * 0.20f)
            quadraticTo(w * 0.28f, h * 0.14f, w * 0.34f, h * 0.18f)
            lineTo(w * 0.80f, h * 0.46f)
            quadraticTo(w * 0.86f, h * 0.50f, w * 0.80f, h * 0.54f)
            lineTo(w * 0.34f, h * 0.82f)
            quadraticTo(w * 0.28f, h * 0.86f, w * 0.28f, h * 0.80f)
            close()
        }
        drawPath(path = path, color = color)
    }
}

@Composable
fun VectorPauseIcon(color: Color, size: Dp = 20.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val barW = w * 0.23f
        val barH = h * 0.64f
        val top = h * 0.18f
        val radius = CornerRadius(barW * 0.45f, barW * 0.45f)
        drawRoundRect(color = color, topLeft = Offset(w * 0.20f, top), size = Size(barW, barH), cornerRadius = radius)
        drawRoundRect(color = color, topLeft = Offset(w * 0.57f, top), size = Size(barW, barH), cornerRadius = radius)
    }
}

@Composable
fun VectorPrevOutlineIcon(color: Color, size: Dp = 18.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = w * 0.11f
        drawLine(color, Offset(w * 0.20f, h * 0.22f), Offset(w * 0.20f, h * 0.78f), stroke, StrokeCap.Round)
        val path = Path().apply {
            moveTo(w * 0.78f, h * 0.22f)
            lineTo(w * 0.36f, h * 0.50f)
            lineTo(w * 0.78f, h * 0.78f)
            close()
        }
        drawPath(path = path, color = color, style = Fill)
    }
}

@Composable
fun VectorNextOutlineIcon(color: Color, size: Dp = 18.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = w * 0.11f
        val path = Path().apply {
            moveTo(w * 0.22f, h * 0.22f)
            lineTo(w * 0.64f, h * 0.50f)
            lineTo(w * 0.22f, h * 0.78f)
            close()
        }
        drawPath(path = path, color = color, style = Fill)
        drawLine(color, Offset(w * 0.80f, h * 0.22f), Offset(w * 0.80f, h * 0.78f), stroke, StrokeCap.Round)
    }
}

@Composable
fun VectorMoreDotsIcon(color: Color, size: Dp = 18.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val r = w * 0.10f
        drawCircle(color, r, Offset(w * 0.22f, h * 0.50f))
        drawCircle(color, r, Offset(w * 0.50f, h * 0.50f))
        drawCircle(color, r, Offset(w * 0.78f, h * 0.50f))
    }
}

@Composable
fun VectorLoopIcon(color: Color, isSingle: Boolean = false, isShuffle: Boolean = false, size: Dp = 18.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = h * 0.10f
        if (isShuffle) {
            drawLine(color, Offset(w * 0.16f, h * 0.72f), Offset(w * 0.84f, h * 0.28f), stroke, StrokeCap.Round)
            drawLine(color, Offset(w * 0.16f, h * 0.28f), Offset(w * 0.84f, h * 0.72f), stroke, StrokeCap.Round)
        } else {
            drawLine(color, Offset(w * 0.20f, h * 0.34f), Offset(w * 0.78f, h * 0.34f), stroke, StrokeCap.Round)
            drawLine(color, Offset(w * 0.65f, h * 0.22f), Offset(w * 0.78f, h * 0.34f), stroke, StrokeCap.Round)
            drawLine(color, Offset(w * 0.65f, h * 0.46f), Offset(w * 0.78f, h * 0.34f), stroke, StrokeCap.Round)
            drawLine(color, Offset(w * 0.80f, h * 0.66f), Offset(w * 0.22f, h * 0.66f), stroke, StrokeCap.Round)
            drawLine(color, Offset(w * 0.35f, h * 0.54f), Offset(w * 0.22f, h * 0.66f), stroke, StrokeCap.Round)
            drawLine(color, Offset(w * 0.35f, h * 0.78f), Offset(w * 0.22f, h * 0.66f), stroke, StrokeCap.Round)
            if (isSingle) {
                drawCircle(color = color, radius = w * 0.08f, center = Offset(w * 0.50f, h * 0.50f))
            }
        }
    }
}

@Composable
fun VectorVolumeIcon(color: Color, loud: Boolean, size: Dp = 20.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val speaker = Path().apply {
            moveTo(w * 0.16f, h * 0.38f)
            lineTo(w * 0.34f, h * 0.38f)
            lineTo(w * 0.54f, h * 0.20f)
            lineTo(w * 0.54f, h * 0.80f)
            lineTo(w * 0.34f, h * 0.62f)
            lineTo(w * 0.16f, h * 0.62f)
            close()
        }
        drawPath(speaker, color = color, style = Fill)
        val stroke = w * 0.08f
        drawArc(color, -45f, 90f, false, Offset(w * 0.52f, h * 0.34f), Size(w * 0.22f, h * 0.32f), style = Stroke(stroke, cap = StrokeCap.Round))
        if (loud) {
            drawArc(color, -50f, 100f, false, Offset(w * 0.56f, h * 0.22f), Size(w * 0.32f, h * 0.56f), style = Stroke(stroke, cap = StrokeCap.Round))
        }
    }
}

@Composable
fun VectorWatchDeviceIcon(color: Color, isBluetooth: Boolean, size: Dp = 22.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = w * 0.09f
        if (isBluetooth) {
            drawArc(color, 180f, 180f, false, Offset(w * 0.18f, h * 0.18f), Size(w * 0.64f, h * 0.58f), style = Stroke(stroke, cap = StrokeCap.Round))
            drawRoundRect(color, Offset(w * 0.14f, h * 0.50f), Size(w * 0.18f, h * 0.32f), CornerRadius(w * 0.08f, w * 0.08f))
            drawRoundRect(color, Offset(w * 0.68f, h * 0.50f), Size(w * 0.18f, h * 0.32f), CornerRadius(w * 0.08f, w * 0.08f))
        } else {
            drawRoundRect(color, Offset(w * 0.34f, h * 0.10f), Size(w * 0.32f, h * 0.18f), CornerRadius(w * 0.06f, w * 0.06f))
            drawRoundRect(color, Offset(w * 0.34f, h * 0.72f), Size(w * 0.32f, h * 0.18f), CornerRadius(w * 0.06f, w * 0.06f))
            drawCircle(color = color, radius = w * 0.27f, center = Offset(w * 0.50f, h * 0.50f))
        }
    }
}

@Composable
fun VectorVerifiedBadgeIcon(color: Color, size: Dp = 15.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        drawCircle(color = color, radius = w * 0.44f, center = Offset(w * 0.50f, h * 0.50f))
        val check = Path().apply {
            moveTo(w * 0.30f, h * 0.51f)
            lineTo(w * 0.45f, h * 0.65f)
            lineTo(w * 0.72f, h * 0.36f)
        }
        drawPath(check, color = Color(0xFF0A141C), style = Stroke(width = w * 0.11f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
fun VectorDiscIcon(color: Color, size: Dp = 14.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        drawCircle(color = color, radius = w * 0.40f, center = Offset(w * 0.50f, h * 0.50f), style = Stroke(width = w * 0.14f))
        drawCircle(color = color, radius = w * 0.12f, center = Offset(w * 0.50f, h * 0.50f))
    }
}

@Composable
fun VectorPersonIcon(color: Color, size: Dp = 14.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        drawCircle(color = color, radius = w * 0.19f, center = Offset(w * 0.50f, h * 0.32f))
        val body = Path().apply {
            moveTo(w * 0.18f, h * 0.84f)
            cubicTo(w * 0.18f, h * 0.60f, w * 0.82f, h * 0.60f, w * 0.82f, h * 0.84f)
            close()
        }
        drawPath(body, color = color, style = Fill)
    }
}

@Composable
fun VectorDecoderIcon(color: Color, size: Dp = 14.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        drawRoundRect(color, Offset(w * 0.22f, h * 0.12f), Size(w * 0.56f, h * 0.76f), CornerRadius(w * 0.12f, w * 0.12f), Stroke(w * 0.10f))
        drawCircle(color = color, radius = w * 0.06f, center = Offset(w * 0.50f, h * 0.32f))
        drawCircle(color = color, radius = w * 0.14f, center = Offset(w * 0.50f, h * 0.62f), style = Stroke(width = w * 0.09f))
    }
}
