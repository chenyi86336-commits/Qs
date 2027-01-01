package com.qishui.watch.ui.components

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.os.BatteryManager
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnState
import androidx.wear.compose.foundation.rotary.RotaryScrollableDefaults
import androidx.wear.compose.foundation.rotary.rotaryScrollable
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.Icon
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
import com.qishui.watch.state.AppearanceSettingsStore
import com.qishui.watch.ui.util.rememberCoverBitmap
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.launch

val LocalSharedCoverBackdrop = compositionLocalOf<Bitmap?> { null }
val LocalOverlayBlockingFocus = compositionLocalOf { false }

/**
 * 统一列表表圈/表冠滚动与 Wear OS 三档语义震动接入器：
 * - 自动接入 RotaryScrollableDefaults.behavior（原生 scrollTick / scrollItemFocus / scrollLimit + Watch7 触摸表圈快滚抽稀）。
 * - 实时感知 LocalOverlayBlockingFocus，当播放浮层或微光层覆盖在上方时自动让出焦点，关闭后立即恢复。
 */
@Composable
fun rememberWearRotaryListModifier(
    listState: TransformingLazyColumnState,
    isActive: Boolean = true,
): Modifier {
    val appearance by AppearanceSettingsStore.state.collectAsState()
    val overlayBlocked = LocalOverlayBlockingFocus.current
    val focusRequester = remember { FocusRequester() }
    val lifecycleOwner = LocalLifecycleOwner.current
    val effectiveActive = isActive && !overlayBlocked

    LaunchedEffect(lifecycleOwner, effectiveActive) {
        if (!effectiveActive) return@LaunchedEffect
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            runCatching { focusRequester.requestFocus() }
        }
    }

    val behavior = RotaryScrollableDefaults.behavior(
        scrollableState = listState,
        hapticFeedbackEnabled = appearance.hapticsEnabled,
    )
    return Modifier.rotaryScrollable(
        behavior = behavior,
        focusRequester = focusRequester,
    )
}

@Composable
fun WearCurvedTimeText(
    showBatteryPercent: Boolean = false,
    transparentBackground: Boolean = false,
) {
    val timeSource = TimeTextDefaults.rememberTimeSource(TimeTextDefaults.timeFormat())
    val percent = if (showBatteryPercent) rememberWatchBatteryPercent() else null
    val batteryText = percent?.let { "$it%" }
    val bg = if (transparentBackground) Color.Transparent else MaterialTheme.colorScheme.background.copy(alpha = 0.92f)
    val textColor = if (transparentBackground) Color(0xFF9EA5B2) else MaterialTheme.colorScheme.onSurfaceVariant
    val isRound = LocalConfiguration.current.isScreenRound

    if (isRound) {
        val style = TimeTextDefaults.timeTextStyle(color = textColor)
        if (batteryText == null) {
            TimeText(timeSource = timeSource, backgroundColor = bg) { time -> timeTextCurvedText(time, style) }
        } else {
            TimeText(timeSource = timeSource, backgroundColor = bg) { time ->
                timeTextCurvedText(time, style)
                timeTextSeparator(style)
                timeTextCurvedText(batteryText, style)
            }
        }
    } else {
        Box(modifier = Modifier.fillMaxWidth().padding(top = 3.dp), contentAlignment = Alignment.TopCenter) {
            val time = timeSource.currentTime()
            Text(
                text = if (batteryText == null) time else "$time · $batteryText",
                style = MaterialTheme.typography.labelSmall,
                color = textColor,
                maxLines = 1,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(bg).padding(horizontal = 6.dp, vertical = 1.dp),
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
            if (level >= 0 && scale > 0) percent = ((level * 100f) / scale).roundToInt().coerceIn(0, 100)
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) = readIntent(intent)
        }
        val sticky = runCatching { context.registerReceiver(receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) }.getOrNull()
        readIntent(sticky)
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }
    return percent
}

@Composable
fun WearPageSurfaceBackdrop(modifier: Modifier = Modifier) {
    val sharedBmp = LocalSharedCoverBackdrop.current
    if (sharedBmp != null) {
        WearArtworkBackdrop(bitmap = sharedBmp, scrimAlpha = 0.88f, modifier = modifier)
    } else {
        Box(modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))
    }
}

@Composable
fun WearInfoCard(
    title: String,
    subtitle: String? = null,
    highlighted: Boolean = false,
    modifier: Modifier = Modifier,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val bg = if (highlighted) scheme.primaryContainer.copy(alpha = 0.72f) else scheme.surfaceContainerLow
    val titleColor = if (highlighted) scheme.onPrimaryContainer else scheme.onSurface
    val subColor = if (highlighted) scheme.onPrimaryContainer.copy(alpha = 0.78f) else scheme.onSurfaceVariant

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(bg)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) {
            Box(contentAlignment = Alignment.Center) { leading() }
            Spacer(modifier = Modifier.width(9.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, color = titleColor, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!subtitle.isNullOrBlank()) {
                Text(text = subtitle, color = subColor, fontSize = 10.5.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        if (trailing != null) {
            Spacer(modifier = Modifier.width(6.dp))
            trailing()
        }
    }
}

@Composable
fun WearSegmentedTabRow(
    leftLabel: String,
    rightLabel: String,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val view = LocalView.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(RoundedCornerShape(50))
            .background(scheme.surfaceContainerLow)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        listOf(leftLabel, rightLabel).forEachIndexed { idx, label ->
            val active = selectedIndex == idx
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(50))
                    .background(if (active) scheme.primaryContainer else Color.Transparent)
                    .clickable {
                        if (!active) WearHaptics.focus(view)
                        onSelect(idx)
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    color = if (active) scheme.primary else scheme.onSurfaceVariant,
                    fontSize = 12.sp,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
fun WearM3ListButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    secondaryLabel: String? = null,
    highlighted: Boolean = false,
    destructive: Boolean = false,
    enabled: Boolean = true,
    showChevron: Boolean = false,
    leadingSlotSize: Dp = 22.dp,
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
        else -> ButtonDefaults.filledTonalButtonColors(
            containerColor = scheme.surfaceContainer,
            contentColor = scheme.onSurface,
            secondaryContentColor = scheme.onSurfaceVariant,
            iconColor = scheme.primary,
        )
    }

    val effectiveTrailing: (@Composable () -> Unit)? = trailingContent ?: if (showChevron) {
        { VectorChevronRightIcon(color = scheme.onSurfaceVariant.copy(alpha = 0.65f), size = 16.dp) }
    } else null

    val useLargeLeadPadding = leadingSlotSize >= 30.dp

    if (effectiveTrailing == null && !useLargeLeadPadding) {
        FilledTonalButton(
            onClick = onClick,
            enabled = enabled,
            modifier = modifier.fillMaxWidth(),
            colors = colors,
            transformation = transformation,
            icon = leadingIcon?.let { iconSlot ->
                {
                    Box(modifier = Modifier.size(leadingSlotSize), contentAlignment = Alignment.Center) { iconSlot() }
                }
            },
            label = { Text(text = label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            secondaryLabel = secondaryLabel?.takeIf { it.isNotBlank() }?.let { sub ->
                { Text(text = sub, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            },
        )
    } else {
        Button(
            onClick = onClick,
            enabled = enabled,
            modifier = modifier.fillMaxWidth(),
            colors = colors,
            contentPadding = if (useLargeLeadPadding) {
                PaddingValues(start = 8.dp, top = 7.dp, end = 10.dp, bottom = 7.dp)
            } else {
                PaddingValues(start = 12.dp, top = 9.dp, end = 10.dp, bottom = 9.dp)
            },
            transformation = transformation,
        ) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (leadingIcon != null) {
                    Box(modifier = Modifier.size(leadingSlotSize), contentAlignment = Alignment.Center) { leadingIcon() }
                    Spacer(modifier = Modifier.width(9.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = label,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!secondaryLabel.isNullOrBlank()) {
                        Text(
                            text = secondaryLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (highlighted) scheme.onPrimaryContainer.copy(alpha = 0.80f) else scheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (effectiveTrailing != null) {
                    Spacer(modifier = Modifier.width(4.dp))
                    effectiveTrailing()
                }
            }
        }
    }
}

/**
 * 曲目行（同步登记封面 Root 坐标以驱动列表 <-> 播放页封面共享元素飞入/飞出动画）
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
    var coverBounds by remember(track.id) { mutableStateOf<Rect?>(null) }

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

    val artistText = track.artist.ifBlank {
        if (isCurrent) (if (isPlaying) "播放中" else "已暂停") else "未知歌手"
    }

    val primaryTag: Triple<String, Color, Color>? = when {
        !sourceBadge.isNullOrBlank() -> Triple(sourceBadge, scheme.secondaryContainer, scheme.onSecondaryContainer)
        isOffline -> Triple("离线", scheme.secondary, scheme.onSecondary)
        track.isVip && !track.isLxTrack() && !track.id.startsWith("local_uri:") && !track.id.startsWith("cue_track:") ->
            Triple("VIP", scheme.surfaceContainerHigh, scheme.primary)
        else -> null
    }

    Button(
        onClick = {
            SharedCoverFlightHost.captureTapOrigin(track.id, coverBounds, coverBmp)
            onClick()
        },
        modifier = modifier.fillMaxWidth(),
        colors = colors,
        contentPadding = PaddingValues(start = 8.dp, top = 6.dp, end = 12.dp, bottom = 6.dp),
        transformation = transformation,
        icon = {
            WearTrackCover(
                bitmap = coverBmp,
                size = 36.dp,
                isCurrent = isCurrent,
                isPlaying = isPlaying,
                modifier = Modifier.onGloballyPositioned { coords ->
                    val rect = coords.boundsInRoot()
                    coverBounds = rect
                    SharedCoverFlightHost.registerRowCoverBounds(track.id, rect)
                },
            )
        },
        label = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = track.name,
                    fontWeight = if (isCurrent) FontWeight.SemiBold else null,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .then(if (isCurrent) Modifier.basicMarquee(iterations = Int.MAX_VALUE, initialDelayMillis = 1200, repeatDelayMillis = 1800) else Modifier),
                )
            }
        },
        secondaryLabel = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (isCurrent) WearStatusDot(isPlaying = isPlaying)
                if (primaryTag != null) WearCompactBadge(primaryTag.first, primaryTag.second, primaryTag.third)
                Text(text = artistText, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        },
    )
}

@Composable
fun WearSelectableTrackRow(
    track: TrackItem,
    selected: Boolean,
    disabledTag: String? = null,
    subtitleOverride: String? = null,
    destructiveSelection: Boolean = false,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    transformation: SurfaceTransformation? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val view = LocalView.current
    val isDisabled = !disabledTag.isNullOrBlank()
    val colors = when {
        selected && destructiveSelection -> ButtonDefaults.filledTonalButtonColors(scheme.errorContainer, scheme.onErrorContainer)
        selected -> ButtonDefaults.filledTonalButtonColors(scheme.primaryContainer, scheme.onPrimaryContainer)
        else -> ButtonDefaults.filledTonalButtonColors()
    }

    Button(
        onClick = {
            if (!isDisabled) {
                if (selected) WearHaptics.toggleOff(view) else WearHaptics.toggleOn(view)
                onToggle()
            }
        },
        enabled = !isDisabled,
        modifier = modifier.fillMaxWidth(),
        colors = colors,
        contentPadding = PaddingValues(start = 10.dp, top = 7.dp, end = 12.dp, bottom = 7.dp),
        transformation = transformation,
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            val checkFill = when {
                isDisabled -> scheme.surfaceContainerHigh
                selected && destructiveSelection -> scheme.error
                selected -> scheme.primary
                else -> Color.Transparent
            }
            val checkBorder = when {
                isDisabled -> scheme.outlineVariant
                selected -> checkFill
                else -> scheme.outline
            }
            Box(
                modifier = Modifier.size(20.dp).clip(CircleShape).background(checkFill).border(1.5.dp, checkBorder, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                if (selected || isDisabled) {
                    VectorCheckIcon(
                        color = when {
                            isDisabled -> scheme.onSurfaceVariant
                            destructiveSelection -> scheme.onError
                            else -> scheme.onPrimary
                        },
                        size = 13.dp,
                    )
                }
            }
            Spacer(modifier = Modifier.width(9.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(text = track.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = if (selected) FontWeight.SemiBold else null)
                val sub = subtitleOverride ?: track.artist.ifBlank { "未知歌手" }
                Text(
                    text = if (isDisabled) "$disabledTag · $sub" else sub,
                    style = MaterialTheme.typography.labelSmall,
                    color = when {
                        selected && destructiveSelection -> scheme.onErrorContainer.copy(alpha = 0.82f)
                        selected -> scheme.onPrimaryContainer.copy(alpha = 0.82f)
                        else -> scheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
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
        modifier = modifier.size(size).clip(RoundedCornerShape(10.dp)).background(fallbackBg),
        contentAlignment = Alignment.Center,
    ) {
        if (bitmap != null) {
            Image(bitmap = bitmap.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            VectorMusicNoteIcon(color = fallbackTint, size = (size.value * 0.48f).dp.coerceIn(16.dp, 24.dp))
        }
        if (isCurrent) {
            Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.50f)), contentAlignment = Alignment.Center) {
                if (isPlaying) WearEqualizerBars(color = scheme.primary) else VectorPauseIcon(color = scheme.primary, size = 17.dp)
            }
        }
    }
}

@Composable
fun WearEqualizerBars(color: Color = MaterialTheme.colorScheme.primary) {
    val transition = rememberInfiniteTransition(label = "wear_eq_bars")
    val bar1 by transition.animateFloat(0.35f, 0.95f, infiniteRepeatable(tween(MotionTokens.EQ_BAR_1_MS, easing = LinearEasing), RepeatMode.Reverse), label = "eq_b1")
    val bar2 by transition.animateFloat(0.92f, 0.30f, infiniteRepeatable(tween(MotionTokens.EQ_BAR_2_MS, easing = LinearEasing), RepeatMode.Reverse), label = "eq_b2")
    val bar3 by transition.animateFloat(0.45f, 0.85f, infiniteRepeatable(tween(MotionTokens.EQ_BAR_3_MS, easing = LinearEasing), RepeatMode.Reverse), label = "eq_b3")
    Row(modifier = Modifier.height(14.dp), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom) {
        listOf(bar1, bar2, bar3).forEach { fraction ->
            Box(modifier = Modifier.width(3.dp).fillMaxHeight(fraction.coerceIn(0.25f, 1f)).clip(RoundedCornerShape(1.5.dp)).background(color))
        }
    }
}

@Composable
fun WearStatusDot(isPlaying: Boolean) {
    val accent = MaterialTheme.colorScheme.primary
    Box(
        modifier = Modifier.size(6.dp).clip(CircleShape).then(
            if (isPlaying) Modifier.background(accent) else Modifier.border(1.2.dp, accent.copy(alpha = 0.85f), CircleShape)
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
        modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(containerColor).padding(horizontal = 4.dp),
    )
}

@Composable
fun WearM3SwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    secondaryLabel: String? = null,
    transformation: SurfaceTransformation? = null,
) {
    val view = LocalView.current
    SwitchButton(
        checked = checked,
        onCheckedChange = { next ->
            if (next) WearHaptics.toggleOn(view) else WearHaptics.toggleOff(view)
            onCheckedChange(next)
        },
        modifier = modifier.fillMaxWidth(),
        transformation = transformation,
        label = { Text(text = label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        secondaryLabel = secondaryLabel?.takeIf { it.isNotBlank() }?.let { sub ->
            { Text(text = sub, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        },
    )
}

@Composable
fun WearM3RadioRow(
    label: String,
    selected: Boolean,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
    secondaryLabel: String? = null,
    transformation: SurfaceTransformation? = null,
) {
    val view = LocalView.current
    RadioButton(
        selected = selected,
        onSelect = {
            WearHaptics.focus(view)
            onSelect()
        },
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
    ListSubHeader(modifier = modifier.fillMaxWidth(), transformation = transformation) {
        Text(text = title, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun WearTextInputOverlay(
    visible: Boolean,
    title: String,
    placeholder: String,
    initialText: String = "",
    confirmLabel: String = "确定",
    showPasteButton: Boolean = true,
    showVoiceButton: Boolean = true,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    if (!visible) return
    val context = LocalContext.current
    val view = LocalView.current
    val scheme = MaterialTheme.colorScheme
    var text by remember(visible, initialText) { mutableStateOf(initialText) }

    val voiceLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            val spoken = res.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.trim()
            if (!spoken.isNullOrBlank()) {
                WearHaptics.confirm(view)
                text = spoken
                onConfirm(spoken)
            }
        }
    }

    fun launchVoice() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PROMPT, title)
        }
        runCatching { voiceLauncher.launch(intent) }.onFailure {
            WearHaptics.reject(view)
            WearToastHost.show("手表未启用语音听写", isError = true)
        }
    }

    fun pasteFromClipboard() {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val clip = cm?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()?.trim()
        if (!clip.isNullOrBlank()) {
            WearHaptics.confirm(view)
            text = clip
            WearToastHost.show("已粘贴")
        } else {
            WearToastHost.show("剪贴板为空")
        }
    }

    Box(
        modifier = Modifier.fillMaxSize().background(scheme.background).padding(horizontal = 16.dp, vertical = 22.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall, color = scheme.onSurface, textAlign = TextAlign.Center, maxLines = 1)
            Box(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(scheme.surfaceContainerHigh).padding(horizontal = 12.dp, vertical = 10.dp)) {
                if (text.isEmpty()) Text(text = placeholder, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant.copy(alpha = 0.70f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                BasicTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    textStyle = TextStyle(color = scheme.onSurface, fontSize = 12.5.sp, fontWeight = FontWeight.Medium),
                    cursorBrush = SolidColor(scheme.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { if (text.isNotBlank()) onConfirm(text.trim()) }),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (showVoiceButton || showPasteButton) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (showVoiceButton) {
                        FilledTonalButton(
                            onClick = ::launchVoice,
                            modifier = Modifier.weight(1f).height(40.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            icon = { VectorMicIcon(scheme.primary, 16.dp) },
                            label = { Text("语音", fontSize = 11.5.sp, maxLines = 1) },
                        )
                    }
                    if (showPasteButton) {
                        FilledTonalButton(
                            onClick = ::pasteFromClipboard,
                            modifier = Modifier.weight(1f).height(40.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            label = { Text("粘贴", fontSize = 11.5.sp, maxLines = 1) },
                        )
                    }
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilledTonalButton(onClick = onDismiss, modifier = Modifier.weight(1f).height(40.dp), contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp), label = { Text("取消", fontSize = 12.sp, maxLines = 1) })
                Button(onClick = { if (text.isNotBlank()) onConfirm(text.trim()) }, enabled = text.isNotBlank(), modifier = Modifier.weight(1f).height(40.dp), contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp), label = { Text(confirmLabel, fontSize = 12.sp, maxLines = 1) })
            }
        }
    }
}

@Composable
fun WearSwipeActionRow(
    actionLabel: String,
    actionContainerColor: Color,
    actionContentColor: Color,
    onAction: () -> Unit,
    modifier: Modifier = Modifier,
    actionWidthDp: Dp = 64.dp,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val maxRevealPx = with(density) { actionWidthDp.toPx() }
    val offsetX = remember { Animatable(0f) }

    Box(modifier = modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp))) {
        if (offsetX.value < -4f) {
            Box(
                modifier = Modifier.align(Alignment.CenterEnd).width(actionWidthDp).height(48.dp).clip(RoundedCornerShape(24.dp)).background(actionContainerColor).clickable {
                    WearHaptics.click(view)
                    scope.launch { offsetX.animateTo(0f, MotionTokens.swipeActionSpring()) }
                    onAction()
                },
                contentAlignment = Alignment.Center,
            ) {
                Text(text = actionLabel, color = actionContentColor, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            }
        }
        Box(
            modifier = Modifier.fillMaxWidth().offset { IntOffset(offsetX.value.roundToInt(), 0) }.pointerInput(maxRevealPx) {
                var thresholdFired = false
                detectHorizontalDragGestures(
                    onDragStart = { thresholdFired = offsetX.value < -maxRevealPx * 0.45f },
                    onHorizontalDrag = { _, dragAmount ->
                        val target = (offsetX.value + dragAmount).coerceIn(-maxRevealPx, 0f)
                        val crossed = target < -maxRevealPx * 0.45f
                        if (crossed && !thresholdFired) {
                            thresholdFired = true
                            WearHaptics.gestureThreshold(view)
                        } else if (!crossed && thresholdFired) {
                            thresholdFired = false
                        }
                        scope.launch { offsetX.snapTo(target) }
                    },
                    onDragEnd = {
                        scope.launch {
                            if (offsetX.value < -maxRevealPx * 0.45f) offsetX.animateTo(-maxRevealPx, MotionTokens.swipeActionSpring())
                            else offsetX.animateTo(0f, MotionTokens.swipeActionSpring())
                        }
                    },
                    onDragCancel = { scope.launch { offsetX.animateTo(0f, MotionTokens.swipeActionSpring()) } },
                )
            },
        ) { content() }
    }
}

@Composable
fun AmbientBackdropCanvas(accentColor: Color = MaterialTheme.colorScheme.primary, secondaryColor: Color = MaterialTheme.colorScheme.secondary, intensity: Float = 0f, modifier: Modifier = Modifier) {
    WearPageSurfaceBackdrop(modifier = modifier)
}

@Composable
fun ObsidianGlassCard(onClick: () -> Unit, modifier: Modifier = Modifier, cornerRadius: Dp = 24.dp, highlighted: Boolean = false, accentGlow: Color = MaterialTheme.colorScheme.primary, contentPadding: PaddingValues = PaddingValues(horizontal = 12.dp, vertical = 10.dp), content: @Composable ColumnScope.() -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = modifier.fillMaxWidth().clip(RoundedCornerShape(cornerRadius)).background(if (highlighted) scheme.primaryContainer else scheme.surfaceContainer).clickable(onClick = onClick).padding(contentPadding),
        content = content,
    )
}

@Composable
fun QishuiLoadingRing(modifier: Modifier = Modifier, size: Dp = 24.dp, strokeWidth: Dp = 3.dp, color: Color = MaterialTheme.colorScheme.primary, trackColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh) {
    CircularProgressIndicator(modifier = modifier.size(size), strokeWidth = strokeWidth)
}

@Composable
fun AccentBadge(label: String, containerColor: Color = MaterialTheme.colorScheme.secondaryContainer, contentColor: Color = MaterialTheme.colorScheme.onSecondaryContainer) {
    WearCompactBadge(label = label, containerColor = containerColor, contentColor = contentColor)
}

@Composable
fun MiniEqualizerBars(isPlaying: Boolean, color: Color = MaterialTheme.colorScheme.primary, width: Dp = 14.dp, height: Dp = 12.dp) {
    val phase = if (isPlaying) {
        val transition = rememberInfiniteTransition(label = "mini_eq")
        val value by transition.animateFloat(0f, (2.0 * PI).toFloat(), infiniteRepeatable(tween(MotionTokens.MINI_EQ_CYCLE_MS, easing = LinearEasing), RepeatMode.Restart), label = "mini_eq_phase")
        value
    } else 0f
    Canvas(modifier = Modifier.size(width = width, height = height)) {
        val barCount = 3
        val gap = size.width * 0.14f
        val barW = (size.width - gap * (barCount - 1)) / barCount
        val phases = floatArrayOf(0f, 1.9f, 3.6f)
        for (i in 0 until barCount) {
            val amp = if (isPlaying) 0.28f + 0.72f * abs(sin(phase + phases[i])) else 0.28f + 0.14f * i
            val barH = size.height * amp
            drawRoundRect(color = color, topLeft = Offset(i * (barW + gap), size.height - barH), size = Size(barW, barH), cornerRadius = CornerRadius(barW / 2f, barW / 2f))
        }
    }
}

fun formatMillis(ms: Long): String {
    if (ms <= 0L) return "0:00"
    val totalSec = ms / 1000L
    return "%d:%02d".format(totalSec / 60L, totalSec % 60L)
}

fun formatTrackDuration(durationMs: Long): String = if (durationMs <= 0L) "" else formatMillis(durationMs)

private object MaterialSymbolVectors {
    private fun vec(name: String, pathData: String): ImageVector = ImageVector.Builder(
        name = name, defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f,
    ).addPath(pathData = PathParser().parsePathString(pathData).toNodes(), fill = SolidColor(Color.White)).build()

    val Plus by lazy { vec("Plus", "M11 13H5q-.425 0-.712-.288T4 12t.288-.712T5 11h6V5q0-.425.288-.712T12 4t.713.288T13 5v6h6q.425 0 .713.288T20 12t-.288.713T19 13h-6v6q0 .425-.288.713T12 20t-.712-.288T11 19z") }
    val MusicNote by lazy { vec("MusicNote", "M10 21q-1.65 0-2.825-1.175T6 17t1.175-2.825T10 13q.575 0 1.063.138t.937.412V4q0-.425.288-.712T13 3h4q.425 0 .713.288T18 4v2q0 .425-.288.713T17 7h-3v10q0 1.65-1.175 2.825T10 21") }
    val Search by lazy { vec("Search", "M9.5 16q-2.725 0-4.612-1.888T3 9.5t1.888-4.612T9.5 3t4.613 1.888T16 9.5q0 1.1-.35 2.075T14.7 13.3l5.6 5.6q.275.275.275.7t-.275.7t-.7.275t-.7-.275l-5.6-5.6q-.75.6-1.725.95T9.5 16m0-2q1.875 0 3.188-1.312T14 9.5t-1.312-3.187T9.5 5T6.313 6.313T5 9.5t1.313 3.188T9.5 14") }
    val Mic by lazy { vec("Mic", "M12 14q-1.25 0-2.125-.875T9 11V5q0-1.25.875-2.125T12 2t2.125.875T15 5v6q0 1.25-.875 2.125T12 14m-1 7v-3.075q-2.6-.35-4.3-2.325T5 11h2q0 2.075 1.463 3.538T12 16t3.538-1.463T17 11h2q0 2.625-1.7 4.6t-4.3 2.325V21z") }
    val Sort by lazy { vec("Sort", "M4 18q-.425 0-.712-.288T3 17t.288-.712T4 16h4q.425 0 .713.288T9 17t-.288.713T8 18zm0-5q-.425 0-.712-.288T3 12t.288-.712T4 11h10q.425 0 .713.288T15 12t-.288.713T14 13zm0-5q-.425 0-.712-.288T3 7t.288-.712T4 6h16q.425 0 .713.288T21 7t-.288.713T20 8z") }
    val Album by lazy { vec("Album", "M12 20q-3.35 0-5.675-2.325T4 12t2.325-5.675T12 4t5.675 2.325T20 12t-2.325 5.675T12 20m0-5.5q1.05 0 1.775-.725T14.5 12t-.725-1.775T12 9.5t-1.775.725T9.5 12t.725 1.775T12 14.5m0-1.5q-.425 0-.712-.288T11 12t.288-.712T12 11t.713.288T13 12t-.288.713T12 13") }
    val LibraryMusic by lazy { vec("LibraryMusic", "M8 18q-.825 0-1.412-.587T6 16V4q0-.825.588-1.412T8 2h12q.825 0 1.413.588T22 4v12q0 .825-.587 1.413T20 18zm-4 4q-.825 0-1.412-.587T2 20V6h2v14h14v2zm9.5-7q1.05 0 1.775-.725T16 12.5V7h3V5h-4v5.5q-.325-.25-.7-.375T13.5 10q-1.05 0-1.775.725T11 12.5t.725 1.775T13.5 15") }
    val Queue by lazy { vec("Queue", "M4 10q-.425 0-.712-.288T3 9t.288-.712T4 8h12q.425 0 .713.288T17 9t-.288.713T16 10zm0-4q-.425 0-.712-.288T3 5t.288-.712T4 4h12q.425 0 .713.288T17 5t-.288.713T16 6zm0 8q-.425 0-.712-.288T3 13t.288-.712T4 12h8q.425 0 .713.288T13 13t-.288.713T12 14zm11 5.125v-5.25q0-.35.3-.525t.625.025l4.15 2.625q.3.2.3.5t-.3.5l-4.15 2.625q-.325.2-.625.025t-.3-.525") }
    val Radio by lazy { vec("Radio", "M12 14q-.825 0-1.412-.587T10 12t.588-1.412T12 10t1.413.588T14 12t-.587 1.413T12 14m-4.25 4.25q-.275.275-.7.275t-.7-.275Q5.1 17 4.425 15.425T3.75 12t.675-3.425T6.35 5.75q.275-.275.7-.275t.7.275t.275.7t-.275.7q-.95.95-1.475 2.188T5.75 12t.525 2.663T7.75 16.85q.275.275.275.7t-.275.7m8.5 0q-.275-.275-.275-.7t.275-.7q.95-.95 1.475-2.187T18.25 12t-.525-2.662T16.25 7.15q-.275-.275-.275-.7t.275-.7t.7-.275t.7.275q1.25 1.25 1.925 2.825T20.25 12t-.675 3.425T17.65 18.25q-.275.275-.7.275t-.7-.275m-6.375-2.125q-.3-.275-.3-.7t.275-.7q.55-.55.85-1.263T11 12t-.3-1.462t-.85-1.263q-.275-.275-.275-.7t.3-.7t.7-.275t.7.3q.85.85 1.288 1.963T13 12t-.437 2.138T11.275 16.1q-.275.3-.7.3t-.7-.275") }
    val Download by lazy { vec("Download", "M12 15.575q-.2 0-.375-.062T11.3 15.3l-3.6-3.6q-.3-.3-.288-.7t.288-.7q.3-.3.713-.312t.712.287L11 12.15V5q0-.425.288-.712T12 4t.713.288T13 5v7.15l1.875-1.875q.3-.3.713-.288t.712.313q.275.3.288.7t-.288.7l-3.6 3.6q-.15.15-.325.213t-.375.062M6 20q-.825 0-1.412-.587T4 18v-2q0-.425.288-.712T5 15t.713.288T6 16v2h12v-2q0-.425.288-.712T19 15t.713.288T20 16v2q0 .825-.587 1.413T18 20z") }
    val Check by lazy { vec("Check", "M9.55 15.15l8.475-8.475q.3-.3.7-.3t.7.3t.3.713t-.3.712l-9.175 9.2q-.3.3-.7.3t-.7-.3L4.55 13q-.3-.3-.288-.712t.313-.713t.713-.3t.712.3z") }
    val Checklist by lazy { vec("Checklist", "M5.55 19l-2.8-2.8q-.275-.275-.275-.7t.275-.7t.7-.275t.7.275l1.4 1.4l3.55-3.55q.275-.275.7-.275t.7.275t.275.7t-.275.7zm0-8L2.75 8.2q-.275-.275-.275-.7t.275-.7t.7-.275t.7.275l1.4 1.4l3.55-3.55q.275-.275.7-.275t.7.275t.275.7t-.275.7zM14 17q-.425 0-.712-.288T13 16t.288-.712T14 15h6q.425 0 .713.288T21 16t-.288.713T20 17zm0-8q-.425 0-.712-.288T13 8t.288-.712T14 7h6q.425 0 .713.288T21 8t-.288.713T20 9z") }
    val Settings by lazy { vec("Settings", "M10.825 22q-.675 0-1.162-.45t-.588-1.1L8.85 18.8q-.325-.125-.612-.3t-.563-.375l-1.55.65q-.625.275-1.25.05t-.975-.8l-1.175-2.05q-.35-.575-.2-1.225t.675-1.075l1.325-1Q4.5 12.5 4.5 12.337v-.675q0-.162.025-.337l-1.325-1Q2.675 9.9 2.525 9.25t.2-1.225L3.9 5.975q.35-.575.975-.8t1.25.05l1.55.65q.275-.2.575-.375t.6-.3l.225-1.65q.1-.65.588-1.1T10.825 2h2.35q.675 0 1.163.45t.587 1.1l.225 1.65q.325.125.613.3t.562.375l1.55-.65q.625-.275 1.25-.05t.975.8l1.175 2.05q.35.575.2 1.225t-.675 1.075l-1.325 1q.025.175.025.338v.674q0 .163-.05.338l1.325 1q.525.425.675 1.075t-.2 1.225l-1.2 2.05q-.35.575-.975.8t-1.25-.05l-1.5-.65q-.275.2-.575.375t-.6.3l-.225 1.65q-.1.65-.587 1.1t-1.163.45zm1.225-6.5q1.45 0 2.475-1.025T15.55 12t-1.025-2.475T12.05 8.5q-1.475 0-2.488 1.025T8.55 12t1.013 2.475T12.05 15.5") }
    val Equalizer by lazy { vec("Equalizer", "M4 20v-7q0-.425.288-.712T5 12h2q.425 0 .713.288T8 13v7zm6 0V5q0-.425.288-.712T11 4h2q.425 0 .713.288T14 5v15zm6 0v-10q0-.425.288-.712T17 9h2q.425 0 .713.288T20 10v10z") }
    val HqBadge by lazy { vec("HqBadge", "M5 20q-.825 0-1.412-.587T3 18V6q0-.825.588-1.412T5 4h14q.825 0 1.413.588T21 6v12q0 .825-.587 1.413T19 20zm1.5-5h1.25v-2h2v2H11V9H9.75v2.5h-2V9H6.5zm7.5 0h.75v1h1.5v-1h.75q.425 0 .713-.288T18 14v-4q0-.425-.288-.712T17 9h-3q-.425 0-.712.288T13 10v4q0 .425.288.713T14 15m.5-1.5v-3h2v3z") }
    val Sparkles by lazy { vec("Sparkles", "M10 19l-2.15-4.85L3 12l4.85-2.15L10 5l2.15 4.85L17 12l-4.85 2.15zm8 2l-1.05-2.45L14.5 17.5l2.45-1.05L18 14l1.05 2.45l2.45 1.05l-2.45 1.05zm0-12l-1.05-2.45L14.5 5.5l2.45-1.05L18 2l1.05 2.45l2.45 1.05l-2.45 1.05z") }
    val Blur by lazy { vec("Blur", "M12 14q-.825 0-1.412-.587T10 12t.588-1.412T12 10t1.413.588T14 12t-.587 1.413T12 14m0-6q-.625 0-1.062-.437T10.5 6.5t.438-1.062T12 5t1.063.438T13.5 6.5t-.437 1.063T12 8m0 11q-.625 0-1.062-.437T10.5 17.5t.438-1.062T12 16t1.063.438t.437 1.062t-.437 1.063T12 19m-5.5-5.5q-.625 0-1.062-.437T5 12t.438-1.062T6.5 10.5t1.063.438T8 12t-.437 1.063T6.5 13.5m11 0q-.625 0-1.062-.437T16 12t.438-1.062t1.062-.438t1.063.438T19 12t-.437 1.063T17.5 13.5m-9.5-4q-.425 0-.712-.288T7 8.5t.288-.712T8 7.5t.713.288T9 8.5t-.288.713T8 9.5m8 0q-.425 0-.712-.288T15 8.5t.288-.712T16 7.5t.713.288T17 8.5t-.288.713T16 9.5m-8 7q-.425 0-.712-.288T7 15.5t.288-.712T8 14.5t.713.288T9 15.5t-.288.713T8 16.5m8 0q-.425 0-.712-.288T15 15.5t.288-.712T16 14.5t.713.288T17 15.5t-.288.713T16 16.5") }
    val Flip3d by lazy { vec("Flip3d", "M15 20q-2.5 0-4.25-1.75T9 14t1.75-4.25T15 8t4.25 1.75T21 14t-1.75 4.25T15 20m0-2q1.65 0 2.825-1.175T19 14t-1.175-2.825T15 10t-2.825 1.175T11 14t1.175 2.825T15 18M7.5 16.75q-1.575-.75-2.537-2.212T4 11.25q0-2.5 1.75-4.25T10 5.25q1.825 0 3.288.963T15.5 8.75h-2.325q-.55-.725-1.375-1.112T10 7.25q-1.65 0-2.825 1.175T6 11.25q0 .975.388 1.8t1.112 1.375z") }
    val FontBox by lazy { vec("FontBox", "M5 21q-.825 0-1.412-.587T3 19V5q0-.825.588-1.412T5 3h14q.825 0 1.413.588T21 5v14q0 .825-.587 1.413T19 21zm2.95-4h1.7l.9-2.4h2.9l.9 2.4h1.7L12.9 7h-1.8zm3.15-3.8l.9-2.5l.9 2.5z") }
    val Photo by lazy { vec("Photo", "M5 21q-.825 0-1.412-.587T3 19V5q0-.825.588-1.412T5 3h14q.825 0 1.413.588T21 5v14q0 .825-.587 1.413T19 21zm1-4h12l-3.75-5l-3 4L9 13z") }
    val Moon by lazy { vec("Moon", "M12 21q-3.75 0-6.375-2.625T3 12t2.625-6.375T12 3q.35 0 .688.025t.662.075q-1.025.725-1.638 1.888T11.1 7.5q0 2.25 1.575 3.825T16.5 12.9q1.375 0 2.525-.613T20.9 10.65q.05.325.075.662T21 12q0 3.75-2.625 6.375T12 21") }
    val BatterySaver by lazy { vec("BatterySaver", "M8 22q-.425 0-.712-.288T7 21V5q0-.425.288-.712T8 4h2V2h4v2h2q.425 0 .713.288T17 5v16q0 .425-.288.713T16 22zm3.5-4l3.5-6h-2.5V8L9 14h2.5z") }
    val ListView by lazy { vec("ListView", "M4 18q-.425 0-.712-.288T3 17t.288-.712T4 16h16q.425 0 .713.288T21 17t-.288.713T20 18zm0-5q-.425 0-.712-.288T3 12t.288-.712T4 11h16q.425 0 .713.288T21 12t-.288.713T20 13zm0-5q-.425 0-.712-.288T3 7t.288-.712T4 6h16q.425 0 .713.288T21 7t-.288.713T20 8z") }
    val CoverFlow by lazy { vec("CoverFlow", "M7 19q-.825 0-1.412-.587T5 17V7q0-.825.588-1.412T7 5h10q.825 0 1.413.588T19 7v10q0 .825-.587 1.413T17 19zM2 17V7h2v10zm18 0V7h2v10z") }
    val Folder by lazy { vec("Folder", "M4 20q-.825 0-1.412-.587T2 18V6q0-.825.588-1.412T4 4h5.175q.4 0 .763.15t.637.425L12 6h8q.825 0 1.413.588T22 8v10q0 .825-.587 1.413T20 20z") }
    val FileJs by lazy { vec("FileJs", "M6 22q-.825 0-1.412-.587T4 20V4q0-.825.588-1.412T6 2h7.175q.4 0 .763.15t.637.425l4.85 4.85q.275.275.425.638t.15.762V20q0 .825-.587 1.413T18 22zm7-14h5l-5-5zm-4 9h6q.425 0 .713-.288T16 16t-.288-.712T15 15H9q-.425 0-.712.288T8 16t.288.713T9 17m0-4h6q.425 0 .713-.288T16 12t-.288-.712T15 11H9q-.425 0-.712.288T8 12t.288.713T9 13") }
    val Plugin by lazy { vec("Plugin", "M11 20.5q-.425 0-.712-.288T10 19.5V17q-1.725-.35-2.862-1.713T6 12V9q0-.825.588-1.412T8 7V4q0-.425.288-.712T9 3t.713.288T10 4v3h4V4q0-.425.288-.712T15 3t.713.288T16 4v3q.825 0 1.413.588T18 9v3q0 1.925-1.137 3.288T14 17v2.5q0 .425-.288.713T13 20.5z") }
    val Qr by lazy { vec("Qr", "M3 11V3h8v8zm2-2h4V5H5zm-2 12v-8h8v8zm2-2h4v-4H5zm8-8V3h8v8zm2-2h4V5h-4zm4 12v-2h2v2zm-6-6v-2h2v2zm2 2v-2h2v2zm-2 2v-2h2v2zm2 2v-2h2v2zm2-2v-2h2v2zm0-4v-2h2v2zm2 2v-2h2v2z") }
    val Link by lazy { vec("Link", "M11 17H7q-2.075 0-3.537-1.463T2 12t1.463-3.537T7 7h4q.425 0 .713.288T12 8t-.288.713T11 9H7q-1.25 0-2.125.875T4 12t.875 2.125T7 15h4q.425 0 .713.288T12 16t-.288.713T11 17m-2-4q-.425 0-.712-.288T8 12t.288-.712T9 11h6q.425 0 .713.288T16 12t-.288.713T15 13zm4 4q-.425 0-.712-.288T12 16t.288-.712T13 15h4q1.25 0 2.125-.875T20 12t-.875-2.125T17 9h-4q-.425 0-.712-.288T12 8t.288-.712T13 7h4q2.075 0 3.538 1.463T22 12t-1.463 3.538T17 17z") }
    val Palette by lazy { vec("Palette", "M12 22q-2.05 0-3.875-.788t-3.187-2.15t-2.15-3.187T2 12q0-2.075.813-3.9t2.2-3.175T8.25 2.788T12.2 2q2 0 3.775.688t3.113 1.9t2.125 2.875T22 11.05q0 2.875-1.75 4.413T16 17h-1.85q-.225 0-.312.125t-.088.275q0 .3.375.863t.375 1.287q0 1.25-.687 1.85T12 22m-5.5-9q.65 0 1.075-.425T8 11.5t-.425-1.075T6.5 10t-1.075.425T5 11.5t.425 1.075T6.5 13m3-4q.65 0 1.075-.425T11 7.5t-.425-1.075T9.5 6t-1.075.425T8 7.5t.425 1.075T9.5 9m5 0q.65 0 1.075-.425T16 7.5t-.425-1.075T14.5 6t-1.075.425T13 7.5t.425 1.075T14.5 9m3 4q.65 0 1.075-.425T19 11.5t-.425-1.075T17.5 10t-1.075.425T16 11.5t.425 1.075T17.5 13") }
    val HeartFilled by lazy { vec("HeartFilled", "M12 20.325q-.35 0-.712-.125t-.638-.4l-1.725-1.575q-2.65-2.425-4.788-4.812T2 8.15Q2 5.8 3.575 4.225T7.5 2.65q1.325 0 2.5.562t2 1.538q.825-.975 2-1.537t2.5-.563q2.35 0 3.925 1.575T22 8.15q0 2.875-2.125 5.275T15.05 18.25l-1.7 1.55q-.275.275-.637.4t-.713.125") }
    val HeartOutline by lazy { vec("HeartOutline", "M12 20.325q-.35 0-.712-.125t-.638-.4l-1.725-1.575q-2.65-2.425-4.788-4.812T2 8.15Q2 5.8 3.575 4.225T7.5 2.65q1.325 0 2.5.562t2 1.538q.825-.975 2-1.537t2.5-.563q2.35 0 3.925 1.575T22 8.15q0 2.875-2.125 5.275T15.05 18.25l-1.7 1.55q-.275.275-.637.4t-.713.125M11.075 6.85q-.525-.975-1.45-1.587T7.5 4.65q-1.5 0-2.5 1t-1 2.5q0 1.3.925 2.763t2.213 2.837t2.65 2.575T12 18.3q.85-.775 2.213-1.975t2.65-2.575t2.212-2.837T20 8.15q0-1.5-1-2.5t-2.5-1q-1.2 0-2.125.613t-1.45 1.587q-.175.3-.437.425t-.588.125t-.575-.125t-.45-.425") }
    val Timer by lazy { vec("Timer", "M10 3q-.425 0-.712-.288T9 2t.288-.712T10 1h4q.425 0 .713.288T15 2t-.288.713T14 3zm2 11q.425 0 .713-.288T13 13V9q0-.425-.288-.712T12 8t-.712.288T11 9v4q0 .425.288.713T12 14m0 8q-1.85 0-3.488-.712T5.65 19.35t-1.937-2.863T3 13t.713-3.488T5.65 6.65t2.863-1.937T12 4q1.55 0 2.975.5t2.675 1.45l.7-.7q.275-.275.7-.275t.7.275t.275.7t-.275.7l-.7.7q.95 1.25 1.45 2.675T21 13q0 1.85-.713 3.488T18.35 19.35t-2.863 1.938T12 22m0-2q2.9 0 4.95-2.05T19 13t-2.05-4.95T12 6T7.05 8.05T5 13t2.05 4.95T12 20") }
    val Speed by lazy { vec("Speed", "M12 15.5q-.825 0-1.412-.587T10 13.5q0-.55.288-1.025T11.1 11.7l5.2-3.4q.35-.225.725-.038t.275.613l-3.4 5.2q-.3.475-.787.95T12 15.5m-8.15 2.75q-.325-.1-.537-.375t-.363-.625q-.475-1.025-.712-2.1T2 12.9q0-2.075.788-3.887t2.15-3.175t3.175-2.15T12 2.9q1.775 0 3.388.588t2.937 1.662q.325.25.338.688t-.288.737t-.712.288t-.713-.263q-1.075-.8-2.35-1.25T12 4.9q-3.325 0-5.663 2.338T4 12.9q0 .95.2 1.838t.6 1.687q.175.375.05.788t-.5.587q-.225.1-.5.05m16.3 0q-.275.05-.5-.05q-.375-.175-.5-.587t.05-.788q.4-.8.6-1.687T20 12.9q0-1.225-.35-2.35t-.975-2.1q-.225-.35-.113-.762t.488-.613t.775-.087t.575.462q.8 1.225 1.2 2.613T22 12.9q0 1.175-.237 2.25t-.713 2.1q-.15.35-.362.625t-.538.375") }
    val History by lazy { vec("History", "M12 21q-3.45 0-6.012-2.287T3.05 13H5.1q.35 2.6 2.313 4.3T12 19q2.925 0 4.963-2.037T19 12t-2.037-4.962T12 5q-1.725 0-3.225.8T6.25 8H8q.425 0 .713.288T9 9t-.288.713T8 10H4q-.425 0-.712-.288T3 9V5q0-.425.288-.712T4 4t.713.288T5 5v1.35q1.275-1.6 3.113-2.475T12 3q1.875 0 3.513.713t2.85 1.924t1.925 2.85T21 12t-.712 3.513t-1.925 2.85t-2.85 1.925T12 21m2.1-6.2l-2.8-2.8q-.15-.15-.225-.337T11 11.25V8q0-.425.288-.712T12 7t.713.288T13 8v3.075l2.5 2.5q.3.3.3.713t-.3.712t-.7.3t-.7-.3") }
    val Waveform by lazy { vec("Waveform", "M12 20q-.425 0-.712-.288T11 19V5q0-.425.288-.712T12 4t.713.288T13 5v14q0 .425-.288.713T12 20m-4-3q-.425 0-.712-.288T7 16V8q0-.425.288-.712T8 7t.713.288T9 8v8q0 .425-.288.713T8 17m8 0q-.425 0-.712-.288T15 16V8q0-.425.288-.712T16 7t.713.288T17 8v8q0 .425-.288.713T16 17M4 14q-.425 0-.712-.288T3 13v-2q0-.425.288-.712T4 10t.713.288T5 11v2q0 .425-.288.713T4 14m16 0q-.425 0-.712-.288T19 13v-2q0-.425.288-.712T20 10t.713.288T21 11v2q0 .425-.288.713T20 14") }
    val Swap by lazy { vec("Swap", "M7.85 17H19q.425 0 .713.288T20 18t-.288.713T19 19H7.85l1.45 1.45q.3.3.288.7t-.313.7q-.3.275-.7.288t-.7-.288l-3.15-3.15q-.3-.3-.3-.7t.3-.7l3.15-3.15q.3-.3.7-.288t.7.288q.3.3.313.713t-.288.712zM16.15 7H5q-.425 0-.712-.288T4 6t.288-.712T5 5h11.15L14.7 3.55q-.3-.3-.288-.7t.313-.7q.3-.275.7-.288t.7.288l3.15 3.15q.3.3.3.7t-.3.7l-3.15 3.15q-.3.3-.7.288t-.7-.288q-.3-.3-.313-.713t.288-.712z") }
    val Refresh by lazy { vec("Refresh", "M12 20q-3.35 0-5.675-2.325T4 12t2.325-5.675T12 4q1.725 0 3.3.712T18 6.75V5q0-.425.288-.712T19 4t.713.288T20 5v5q0 .425-.288.713T19 11h-5q-.425 0-.712-.288T13 10t.288-.712T14 9h3.2q-.8-1.4-2.187-2.2T12 6Q9.5 6 7.75 7.75T6 12t1.75 4.25T12 18q1.7 0 3.113-.862t2.187-2.313q.2-.35.563-.487t.737-.013q.4.125.575.525t-.025.75q-1.025 2-2.925 3.2T12 20") }
    val Trash by lazy { vec("Trash", "M7 21q-.825 0-1.412-.587T5 19V6q-.425 0-.712-.288T4 5t.288-.712T5 4h4q0-.425.288-.712T10 3h4q.425 0 .713.288T15 4h4q.425 0 .713.288T20 5t-.288.713T19 6v13q0 .825-.587 1.413T17 21zm3-4q.425 0 .713-.288T11 16V9q0-.425-.288-.712T10 8t-.712.288T9 9v7q0 .425.288.713T10 17m4 0q.425 0 .713-.288T15 16V9q0-.425-.288-.712T14 8t-.712.288T13 9v7q0 .425.288.713T14 17") }
    val ArrowBack by lazy { vec("ArrowBack", "M7.825 13l4.9 4.9q.3.3.288.7t-.313.7q-.3.275-.7.288t-.7-.288l-6.6-6.6q-.15-.15-.213-.325T4.425 12t.063-.375t.212-.325l6.6-6.6q.275-.275.688-.275t.712.275q.3.3.3.713t-.3.712L7.825 11H19q.425 0 .713.288T20 12t-.288.713T19 13z") }
    val Lock by lazy { vec("Lock", "M6 22q-.825 0-1.412-.587T4 20V10q0-.825.588-1.412T6 8h1V6q0-2.075 1.463-3.537T12 1t3.538 1.463T17 6v2h1q.825 0 1.413.588T20 10v10q0 .825-.587 1.413T18 22zm6-5q.825 0 1.413-.587T14 15t-.587-1.412T12 13t-1.412.588T10 15t.588 1.413T12 17M9 8h6V6q0-1.25-.875-2.125T12 3t-2.125.875T9 6z") }
    val Memory by lazy { vec("Memory", "M9 15V9h6v6zm2-2h2v-2h-2zm-2 8q-.425 0-.712-.288T8 20v-1H7q-.825 0-1.412-.587T5 17v-1H4q-.425 0-.712-.288T3 15t.288-.712T4 14h1v-4H4q-.425 0-.712-.288T3 9t.288-.712T4 8h1V7q0-.825.588-1.412T7 5h1V4q0-.425.288-.712T9 3t.713.288T10 4v1h4V4q0-.425.288-.712T15 3t.713.288T16 4v1h1q.825 0 1.413.588T19 7v1h1q.425 0 .713.288T21 9t-.288.713T20 10h-1v4h1q.425 0 .713.288T21 15t-.288.713T20 16h-1v1q0 .825-.587 1.413T17 19h-1v1q0 .425-.288.713T15 21t-.712-.288T14 20v-1h-4v1q0 .425-.288.713T9 21m8-4V7H7v10z") }
    val Person by lazy { vec("Person", "M12 12q-1.65 0-2.825-1.175T8 8t1.175-2.825T12 4t2.825 1.175T16 8t-1.175 2.825T12 12m-8 6v-.8q0-.85.438-1.562T5.6 14.55q1.55-.775 3.15-1.162T12 13t3.25.388t3.15 1.162q.725.375 1.163 1.088T20 17.2v.8q0 .825-.587 1.413T18 20H6q-.825 0-1.412-.587T4 18") }
    val Close by lazy { vec("Close", "M12 13.4l-4.9 4.9q-.275.275-.7.275t-.7-.275t-.275-.7t.275-.7l4.9-4.9l-4.9-4.9q-.275-.275-.275-.7t.275-.7t.7-.275t.7.275l4.9 4.9l4.9-4.9q.275-.275.7-.275t.7.275t.275.7t-.275.7L13.4 12l4.9 4.9q.275.275.275.7t-.275.7t-.7.275t-.7-.275z") }
    val ChevronRight by lazy { vec("ChevronRight", "M12.6 12L8.7 8.1q-.275-.275-.275-.7t.275-.7t.7-.275t.7.275l4.6 4.6q.15.15.213.325t.062.375t-.062.375t-.213.325l-4.6 4.6q-.275.275-.7.275t-.7-.275t-.275-.7t.275-.7z") }
    val VolumeHigh by lazy { vec("VolumeHigh", "M14 20.725v-2.05q2.25-.65 3.625-2.5t1.375-4.2t-1.375-4.2T14 5.275v-2.05q3.1.7 5.05 3.138T21 11.975t-1.95 5.613T14 20.725M3 14v-4q0-.425.288-.712T4 9h3l3.3-3.3q.475-.475 1.088-.213t.612.938v11.15q0 .675-.612.938T10.3 18.3L7 15H4q-.425 0-.712-.288T3 14m11 2V7.95q1.175.55 1.838 1.65T16.5 12q0 1.275-.663 2.363T14 16") }
    val VolumeLow by lazy { vec("VolumeLow", "M5 14v-4q0-.425.288-.712T6 9h3l3.3-3.3q.475-.475 1.088-.213t.612.938v11.15q0 .675-.612.938T12.3 18.3L9 15H6q-.425 0-.712-.288T5 14m11 2V7.95q1.175.55 1.838 1.65T18.5 12q0 1.275-.663 2.363T16 16") }
    val Headphones by lazy { vec("Headphones", "M9 21H6q-.825 0-1.412-.587T4 19v-7q0-1.875.713-3.512t1.924-2.85t2.85-1.925T12 3t3.513.713t2.85 1.925t1.925 2.85T21 12v7q0 .825-.587 1.413T19 21h-3q-.825 0-1.412-.587T14 19v-4q0-.825.588-1.412T16 13h3v-1q0-2.925-2.037-4.962T12 5T7.038 7.038T5 12v1h3q.825 0 1.413.588T10 15v4q0 .825-.587 1.413T9 21") }
    val Watch by lazy { vec("Watch", "M9 22q-.725 0-1.262-.462T7.05 20.35l-.45-2.7q-1.2-.95-1.9-2.363T4 12t.7-3.288T6.6 6.35l.45-2.7q.15-.725.688-1.187T9 2h6q.725 0 1.263.463t.687 1.187l.45 2.7q1.2.95 1.9 2.363T20 12t-.7 3.288t-1.9 2.362l-.45 2.7q-.15.725-.687 1.188T15 22zm3-5q2.075 0 3.538-1.463T17 12t-1.463-3.537T12 7T8.463 8.463T7 12t1.463 3.538T12 17") }
    val Repeat by lazy { vec("Repeat", "M7 22l-3.6-3.6q-.3-.3-.3-.7t.3-.7L7 13.4q.3-.3.7-.288t.7.288q.3.3.313.713t-.288.712L7.25 16H17v-3q0-.425.288-.712T18 12t.713.288T19 13v4q0 .425-.288.713T18 18H7.25l1.175 1.175q.3.3.288.713t-.313.712q-.3.275-.7.288t-.7-.288M6 12q-.425 0-.712-.288T5 11V7q0-.425.288-.712T6 6h10.75l-1.175-1.175q-.3-.3-.288-.712t.313-.713q.3-.275.7-.288t.7.288L20.6 7q.3.3.3.7t-.3.7L17 12q-.3.3-.7.288t-.7-.288q-.3-.3-.312-.712t.287-.713L16.75 8H7v3q0 .425-.288.713T6 12") }
    val RepeatOne by lazy { vec("RepeatOne", "M7 22l-3.6-3.6q-.3-.3-.3-.7t.3-.7L7 13.4q.3-.3.7-.288t.7.288q.3.3.313.713t-.288.712L7.25 16H17v-3q0-.425.288-.712T18 12t.713.288T19 13v4q0 .425-.288.713T18 18H7.25l1.175 1.175q.3.3.288.713t-.313.712q-.3.275-.7.288t-.7-.288M6 12q-.425 0-.712-.288T5 11V7q0-.425.288-.712T6 6h10.75l-1.175-1.175q-.3-.3-.288-.712t.313-.713q.3-.275.7-.288t.7.288L20.6 7q.3.3.3.7t-.3.7L17 12q-.3.3-.7.288t-.7-.288q-.3-.3-.312-.712t.287-.713L16.75 8H7v3q0 .425-.288.713T6 12m6 3q-.425 0-.712-.288T11 14v-3.5h-.25q-.325 0-.537-.212T10 9.75t.213-.537T10.75 9h1.5q.325 0 .538.213T13 9.75V14q0 .425-.288.713T12 15") }
    val Shuffle by lazy { vec("Shuffle", "M14.7 19.3q-.3-.3-.3-.712t.3-.713l.875-.875h-1.35q-.325 0-.625-.125t-.525-.35l-2.025-2.025l1.425-1.425L14.5 15.1h1.075l-.875-.875q-.3-.3-.288-.712t.313-.713t.7-.288t.7.288l2.575 2.575q.3.3.3.713t-.3.712l-2.575 2.575q-.275.275-.7.275t-.725-.275M4.7 19.3q-.3-.3-.3-.7t.3-.7L15.575 7.025H14.5q-.425 0-.712-.288T13.5 6t.288-.712T14.5 5h3.5q.425 0 .713.288T19 6v3.5q0 .425-.288.713T18 10.5t-.712-.288T17 9.5V8.425L6.1 19.3q-.3.3-.7.3t-.7-.3m4.175-8.925L4.7 6.2q-.3-.3-.3-.712t.3-.713t.7-.275t.7.275l4.2 4.175z") }
    val MoreHoriz by lazy { vec("MoreHoriz", "M6 14q-.825 0-1.412-.587T4 12t.588-1.412T6 10t1.413.588T8 12t-.587 1.413T6 14m6 0q-.825 0-1.412-.587T10 12t.588-1.412T12 10t1.413.588T14 12t-.587 1.413T12 14m6 0q-.825 0-1.412-.587T16 12t.588-1.412T18 10t1.413.588T20 12t-.587 1.413T18 14") }
    val SkipPrevious by lazy { vec("SkipPrevious", "M6.5 18q-.425 0-.712-.288T5.5 17V7q0-.425.288-.712T6.5 6t.713.288T7.5 7v10q0 .425-.288.713T6.5 18m10.7-.625L10.45 12.8q-.275-.2-.412-.45T9.9 11.8t.138-.55t.412-.45l6.75-4.575q.5-.35 1.05-.062t.55.887v9.5q0 .6-.55.888t-1.05-.063") }
    val SkipNext by lazy { vec("SkipNext", "M17.5 18q-.425 0-.712-.288T16.5 17V7q0-.425.288-.712T17.5 6t.713.288T18.5 7v10q0 .425-.288.713T17.5 18M6.8 17.375q-.5.35-1.05.063T5.2 16.55v-9.5q0-.6.55-.887t1.05.062l6.75 4.575q.275.2.413.45t.137.55t-.137.55t-.413.45z") }
    val PlayArrow by lazy { vec("PlayArrow", "M8 17.175V6.825q0-.625.438-1.062T9.5 5.325q.225 0 .45.063t.425.212l8.15 5.175q.45.3.663.725t.212.9t-.212.9t-.663.725l-8.15 5.175q-.2.15-.425.213t-.45.062q-.625 0-1.062-.437T8 17.175") }
    val Pause by lazy { vec("Pause", "M15 19q-.825 0-1.412-.587T13 17V7q0-.825.588-1.412T15 5h1q.825 0 1.413.588T18 7v10q0 .825-.587 1.413T16 19zm-7 0q-.825 0-1.412-.587T6 17V7q0-.825.588-1.412T8 5h1q.825 0 1.413.588T11 7v10q0 .825-.587 1.413T9 19z") }
    val Decoder by lazy { vec("Decoder", "M7 22q-.825 0-1.412-.587T5 20V4q0-.825.588-1.412T7 2h10q.825 0 1.413.588T19 4v16q0 .825-.587 1.413T17 22zm5-14q.625 0 1.063-.437T13.5 6.5t-.437-1.062T12 5t-1.062.438T10.5 6.5t.438 1.063T12 8m0 11q1.65 0 2.825-1.175T16 15t-1.175-2.825T12 11t-2.825 1.175T8 15t1.175 2.825T12 19m0-2q-.825 0-1.412-.587T10 15t.588-1.412T12 13t1.413.588T14 15t-.587 1.413T12 17") }
    val Lyrics by lazy { vec("Lyrics", "M4 20q-.425 0-.712-.288T3 19t.288-.712T4 18h10q.425 0 .713.288T15 19t-.288.713T14 20zm0-4q-.425 0-.712-.288T3 15t.288-.712T4 14h16q.425 0 .713.288T21 15t-.288.713T20 16zm0-4q-.425 0-.712-.288T3 11t.288-.712T4 10h16q.425 0 .713.288T21 11t-.288.713T20 12zm0-4q-.425 0-.712-.288T3 7t.288-.712T4 6h12q.425 0 .713.288T17 7t-.288.713T16 8z") }
    val Disc by lazy { vec("Disc", "M12 22q-2.075 0-3.9-.788t-3.175-2.137T2.788 15.9T2 12t.788-3.9t2.137-3.175T8.1 2.788T12 2t3.9.788t3.175 2.137T21.213 8.1T22 12t-.788 3.9t-2.137 3.175t-3.175 2.138T12 22m0-7q1.25 0 2.125-.875T15 12t-.875-2.125T12 9t-2.125.875T9 12t.875 2.125T12 15m0-2q-.425 0-.712-.288T11 12t.288-.712T12 11t.713.288T13 12t-.288.713T12 13") }
    val Verified by lazy { vec("Verified", "M8.6 22.5L6.7 19.3l-3.6-.8l.35-3.7L1 12l2.45-2.8l-.35-3.7l3.6-.8l1.9-3.2L12 2.95l3.4-1.45l1.9 3.2l3.6.8l-.35 3.7L23 12l-2.45 2.8l.35 3.7l-3.6.8l-1.9 3.2L12 21.05zm2.35-6.95L16.6 9.9l-1.4-1.45l-4.25 4.25l-2.15-2.1L7.4 12z") }
}

@Composable
private fun SymbolIcon(vector: ImageVector, color: Color, size: Dp) {
    Icon(imageVector = vector, contentDescription = null, tint = color, modifier = Modifier.size(size))
}

@Composable fun VectorPlusIcon(color: Color, size: Dp = 18.dp) = SymbolIcon(MaterialSymbolVectors.Plus, color, size)
@Composable fun VectorMusicNoteIcon(color: Color, size: Dp = 18.dp) = SymbolIcon(MaterialSymbolVectors.MusicNote, color, size)
@Composable fun VectorSearchIcon(color: Color, size: Dp = 18.dp) = SymbolIcon(MaterialSymbolVectors.Search, color, size)
@Composable fun VectorMicIcon(color: Color, size: Dp = 18.dp) = SymbolIcon(MaterialSymbolVectors.Mic, color, size)
@Composable fun VectorSortIcon(color: Color, size: Dp = 18.dp) = SymbolIcon(MaterialSymbolVectors.Sort, color, size)
@Composable fun VectorAlbumIcon(color: Color, size: Dp = 18.dp) = SymbolIcon(MaterialSymbolVectors.Album, color, size)
@Composable fun VectorPlaylistIcon(color: Color, size: Dp = 19.dp) = SymbolIcon(MaterialSymbolVectors.LibraryMusic, color, size)
@Composable fun VectorQueueIcon(color: Color, size: Dp = 18.dp) = SymbolIcon(MaterialSymbolVectors.Queue, color, size)
@Composable fun VectorRadioIcon(color: Color, size: Dp = 18.dp) = SymbolIcon(MaterialSymbolVectors.Radio, color, size)
@Composable fun VectorDownloadIcon(color: Color, size: Dp = 18.dp) = SymbolIcon(MaterialSymbolVectors.Download, color, size)
@Composable fun VectorCheckIcon(color: Color, size: Dp = 16.dp) = SymbolIcon(MaterialSymbolVectors.Check, color, size)
@Composable fun VectorChecklistIcon(color: Color, size: Dp = 18.dp) = SymbolIcon(MaterialSymbolVectors.Checklist, color, size)
@Composable fun VectorSettingsIcon(color: Color, size: Dp = 18.dp) = SymbolIcon(MaterialSymbolVectors.Settings, color, size)
@Composable fun VectorTuneIcon(color: Color, size: Dp = 18.dp) = SymbolIcon(MaterialSymbolVectors.Equalizer, color, size)
@Composable fun VectorHqBadgeIcon(color: Color, size: Dp = 19.dp) = SymbolIcon(MaterialSymbolVectors.HqBadge, color, size)
@Composable fun VectorSparklesIcon(color: Color, size: Dp = 18.dp) = SymbolIcon(MaterialSymbolVectors.Sparkles, color, size)
@Composable fun VectorBlurIcon(color: Color, size: Dp = 18.dp) = SymbolIcon(MaterialSymbolVectors.Blur, color, size)
@Composable fun VectorFlip3dIcon(color: Color, size: Dp = 18.dp) = SymbolIcon(MaterialSymbolVectors.Flip3d, color, size)
@Composable fun VectorFontIcon(color: Color, size: Dp = 18.dp) = SymbolIcon(MaterialSymbolVectors.FontBox, color, size)
@Composable fun VectorPhotoIcon(color: Color, size: Dp = 18.dp) = SymbolIcon(MaterialSymbolVectors.Photo, color, size)
@Composable fun VectorMoonIcon(color: Color, size: Dp = 18.dp) = SymbolIcon(MaterialSymbolVectors.Moon, color, size)
@Composable fun VectorBatterySaverIcon(color: Color, size: Dp = 18.dp) = SymbolIcon(MaterialSymbolVectors.BatterySaver, color, size)
@Composable fun VectorListViewIcon(color: Color, size: Dp = 18.dp) = SymbolIcon(MaterialSymbolVectors.ListView, color, size)
@Composable fun VectorCoverFlowIcon(color: Color, size: Dp = 18.dp) = SymbolIcon(MaterialSymbolVectors.CoverFlow, color, size)
@Composable fun VectorStatsIcon(color: Color, size: Dp = 18.dp) = SymbolIcon(MaterialSymbolVectors.Equalizer, color, size)
@Composable fun VectorFolderIcon(color: Color, size: Dp = 18.dp) = SymbolIcon(MaterialSymbolVectors.Folder, color, size)
@Composable fun VectorFileJsIcon(color: Color, size: Dp = 18.dp) = SymbolIcon(MaterialSymbolVectors.FileJs, color, size)
@Composable fun VectorPluginIcon(color: Color, size: Dp = 18.dp) = SymbolIcon(MaterialSymbolVectors.Plugin, color, size)
@Composable fun VectorQrIcon(color: Color, size: Dp = 18.dp) = SymbolIcon(MaterialSymbolVectors.Qr, color, size)
@Composable fun VectorLinkIcon(color: Color, size: Dp = 18.dp) = SymbolIcon(MaterialSymbolVectors.Link, color, size)
@Composable fun VectorPaletteIcon(color: Color, size: Dp = 18.dp) = SymbolIcon(MaterialSymbolVectors.Palette, color, size)
@Composable fun VectorHeartIcon(color: Color, filled: Boolean, size: Dp = 18.dp) = SymbolIcon(if (filled) MaterialSymbolVectors.HeartFilled else MaterialSymbolVectors.HeartOutline, color, size)
@Composable fun VectorTimerIcon(color: Color, size: Dp = 18.dp) = SymbolIcon(MaterialSymbolVectors.Timer, color, size)
@Composable fun VectorSpeedIcon(color: Color, size: Dp = 18.dp) = SymbolIcon(MaterialSymbolVectors.Speed, color, size)
@Composable fun VectorHistoryIcon(color: Color, size: Dp = 17.dp) = SymbolIcon(MaterialSymbolVectors.History, color, size)
@Composable fun VectorWaveformIcon(color: Color, size: Dp = 18.dp) = SymbolIcon(MaterialSymbolVectors.Waveform, color, size)
@Composable fun VectorSwapIcon(color: Color, size: Dp = 18.dp) = SymbolIcon(MaterialSymbolVectors.Swap, color, size)
@Composable fun VectorRefreshIcon(color: Color, size: Dp = 18.dp) = SymbolIcon(MaterialSymbolVectors.Refresh, color, size)
@Composable fun VectorTrashIcon(color: Color, size: Dp = 17.dp) = SymbolIcon(MaterialSymbolVectors.Trash, color, size)
@Composable fun VectorArrowBackIcon(color: Color, size: Dp = 18.dp) = SymbolIcon(MaterialSymbolVectors.ArrowBack, color, size)
@Composable fun VectorLockIcon(color: Color, size: Dp = 17.dp) = SymbolIcon(MaterialSymbolVectors.Lock, color, size)
@Composable fun VectorMemoryIcon(color: Color, size: Dp = 17.dp) = SymbolIcon(MaterialSymbolVectors.Memory, color, size)
@Composable fun VectorPersonIcon(color: Color, size: Dp = 18.dp) = SymbolIcon(MaterialSymbolVectors.Person, color, size)
@Composable fun VectorCloseIcon(color: Color, size: Dp = 16.dp) = SymbolIcon(MaterialSymbolVectors.Close, color, size)
@Composable fun VectorChevronRightIcon(color: Color, size: Dp = 16.dp) = SymbolIcon(MaterialSymbolVectors.ChevronRight, color, size)
@Composable fun VectorVolumeIcon(color: Color, loud: Boolean, size: Dp = 20.dp) = SymbolIcon(if (loud) MaterialSymbolVectors.VolumeHigh else MaterialSymbolVectors.VolumeLow, color, size)
@Composable fun VectorWatchDeviceIcon(color: Color, isBluetooth: Boolean, size: Dp = 20.dp) = SymbolIcon(if (isBluetooth) MaterialSymbolVectors.Headphones else MaterialSymbolVectors.Watch, color, size)
@Composable fun VectorLoopIcon(color: Color, isSingle: Boolean = false, isShuffle: Boolean = false, size: Dp = 19.dp) = SymbolIcon(when { isShuffle -> MaterialSymbolVectors.Shuffle; isSingle -> MaterialSymbolVectors.RepeatOne; else -> MaterialSymbolVectors.Repeat }, color, size)
@Composable fun VectorMoreDotsIcon(color: Color, size: Dp = 20.dp) = SymbolIcon(MaterialSymbolVectors.MoreHoriz, color, size)
@Composable fun VectorPrevOutlineIcon(color: Color, size: Dp = 21.dp) = SymbolIcon(MaterialSymbolVectors.SkipPrevious, color, size)
@Composable fun VectorNextOutlineIcon(color: Color, size: Dp = 21.dp) = SymbolIcon(MaterialSymbolVectors.SkipNext, color, size)
@Composable fun VectorPlayIcon(color: Color, size: Dp = 20.dp) = SymbolIcon(MaterialSymbolVectors.PlayArrow, color, size)
@Composable fun VectorPauseIcon(color: Color, size: Dp = 20.dp) = SymbolIcon(MaterialSymbolVectors.Pause, color, size)
@Composable fun VectorDecoderIcon(color: Color, size: Dp = 16.dp) = SymbolIcon(MaterialSymbolVectors.Decoder, color, size)
@Composable fun VectorLyricsIcon(color: Color, size: Dp = 18.dp) = SymbolIcon(MaterialSymbolVectors.Lyrics, color, size)
@Composable fun VectorDiscIcon(color: Color, size: Dp = 16.dp) = SymbolIcon(MaterialSymbolVectors.Disc, color, size)
@Composable fun VectorVerifiedBadgeIcon(color: Color, size: Dp = 16.dp) = SymbolIcon(MaterialSymbolVectors.Verified, color, size)
