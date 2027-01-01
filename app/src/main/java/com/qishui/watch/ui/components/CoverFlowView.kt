package com.qishui.watch.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerSnapDistance
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.zIndex
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import com.qishui.watch.state.AppearanceSettingsStore
import com.qishui.watch.state.PowerSaverStore
import com.qishui.watch.ui.util.rememberCoverBitmap
import kotlin.math.abs
import kotlinx.coroutines.launch

data class CoverFlowEntry(
    val id: String,
    val title: String,
    val subtitle: String,
    val coverUrl: String,
)

/**
 * 3D 封面流组件（对标录像 B 手感升级）：
 * - 惯性连翻（单次拨动最多跨越 3 张）+ 弹簧吸附（轻微过冲回弹后彻底静止）。
 * - 翻动过程中标题浮层自动淡出避免文字乱闪，接近停稳时优雅淡入。
 * - 省电模式下自动隐藏倒影并降封面分辨率，弹簧吸附手感保持一致。
 */
@Composable
fun WearCoverFlowCarousel(
    items: List<CoverFlowEntry>,
    onSelectIndex: (Int) -> Unit,
    onSwitchToList: () -> Unit,
    showReflection: Boolean = true,
    modifier: Modifier = Modifier,
) {
    if (items.isEmpty()) return
    val scheme = MaterialTheme.colorScheme
    val appearance by AppearanceSettingsStore.state.collectAsState()
    val power by PowerSaverStore.state.collectAsState()
    val overlayBlocked = LocalOverlayBlockingFocus.current
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val focusRequester = remember { FocusRequester() }
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { items.size })
    var rotaryAccum by remember { mutableFloatStateOf(0f) }
    var atBoundary by remember { mutableStateOf(false) }

    val effectivePowerSaver = power.isEffectivePowerSaver
    val effectiveReflection = showReflection && !effectivePowerSaver

    // 停稳判定：快速翻动中淡出标题，接近停稳才淡入
    val isSettled = !pagerState.isScrollInProgress && abs(pagerState.currentPageOffsetFraction) < 0.08f
    val captionAlpha by animateFloatAsState(
        targetValue = if (isSettled) 1f else 0f,
        animationSpec = tween(MotionTokens.MICRO_MS),
        label = "coverflow_caption_alpha",
    )

    val flingBehavior = PagerDefaults.flingBehavior(
        state = pagerState,
        pagerSnapDistance = PagerSnapDistance.atMost(3),
        snapAnimationSpec = MotionTokens.coverFlowSnapSpring(),
    )

    LaunchedEffect(overlayBlocked) {
        if (!overlayBlocked) runCatching { focusRequester.requestFocus() }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .onRotaryScrollEvent { event ->
                rotaryAccum += event.verticalScrollPixels
                val threshold = 48f
                if (rotaryAccum >= threshold || rotaryAccum <= -threshold) {
                    val forward = rotaryAccum >= threshold
                    rotaryAccum = 0f
                    val cur = pagerState.currentPage
                    val target = if (forward) (cur + 1).coerceAtMost(items.lastIndex) else (cur - 1).coerceAtLeast(0)
                    if (target == cur) {
                        if (!atBoundary) { atBoundary = true; WearHaptics.limit(view) }
                    } else {
                        atBoundary = false
                        WearHaptics.tick(view)
                        scope.launch { pagerState.animateScrollToPage(target, animationSpec = MotionTokens.coverFlowSnapSpring()) }
                    }
                }
                true
            }
            .focusRequester(focusRequester)
            .focusable(),
    ) {
        val cardSize = (maxWidth * 0.52f).coerceIn(100.dp, 122.dp)
        val sidePadding = ((maxWidth - cardSize) / 2f).coerceAtLeast(34.dp)
        val currentEntry = items.getOrNull(pagerState.currentPage) ?: items.first()

        HorizontalPager(
            state = pagerState,
            pageSize = PageSize.Fixed(cardSize),
            contentPadding = PaddingValues(horizontal = sidePadding),
            pageSpacing = (-22).dp,
            beyondViewportPageCount = 2,
            flingBehavior = flingBehavior,
            modifier = Modifier.fillMaxWidth().align(Alignment.Center).padding(top = 10.dp),
        ) { page ->
            val entry = items[page]
            val pageOffset = ((pagerState.currentPage - page) + pagerState.currentPageOffsetFraction).coerceIn(-2f, 2f)
            val absOffset = abs(pageOffset)
            val scale = lerp(1.0f, 0.78f, absOffset.coerceIn(0f, 1f))
            val rotY = (pageOffset * 44f).coerceIn(-52f, 52f)
            val alphaVal = lerp(1.0f, 0.52f, absOffset.coerceIn(0f, 1f))
            val targetPx = if (appearance.hdCoverCacheEnabled && !effectivePowerSaver) 180 else 96
            val bmp = rememberCoverBitmap(entry.coverUrl, maxSizePx = targetPx)
            val corner = RoundedCornerShape(16.dp)
            val reflectionH = if (effectiveReflection) 22.dp else 0.dp

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .size(width = cardSize, height = cardSize + reflectionH + 2.dp)
                    .zIndex(10f - absOffset)
                    .graphicsLayer {
                        scaleX = scale; scaleY = scale; rotationY = rotY; alpha = alphaVal; cameraDistance = 12f * density
                    }
                    .clickable {
                        if (page == pagerState.currentPage) { WearHaptics.click(view); onSelectIndex(page) }
                        else { WearHaptics.tick(view); scope.launch { pagerState.animateScrollToPage(page, animationSpec = MotionTokens.coverFlowSnapSpring()) } }
                    },
            ) {
                Box(modifier = Modifier.size(cardSize).clip(corner).background(scheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
                    if (bmp != null) Image(bitmap = bmp.asImageBitmap(), contentDescription = entry.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    else VectorPlaylistIcon(color = scheme.primary, size = 38.dp)
                }

                if (effectiveReflection) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Box(
                        modifier = Modifier
                            .size(width = cardSize, height = reflectionH)
                            .clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp))
                            .graphicsLayer { scaleY = -1f; compositingStrategy = CompositingStrategy.Offscreen }
                            .drawWithContent {
                                drawContent()
                                drawRect(
                                    brush = Brush.verticalGradient(0.0f to Color.Transparent, 0.55f to Color.Black.copy(alpha = 0.16f), 1.0f to Color.Black.copy(alpha = 0.44f)),
                                    blendMode = BlendMode.DstIn,
                                )
                            },
                        contentAlignment = Alignment.BottomCenter,
                    ) {
                        if (bmp != null) Image(bitmap = bmp.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        else Box(modifier = Modifier.fillMaxSize().background(scheme.surfaceContainer))
                    }
                }
            }
        }

        Row(
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            TactileGlassButton(
                onClick = onSwitchToList,
                contentDescriptionText = "切换到列表视图",
                shape = RoundedCornerShape(50),
                containerColor = scheme.surfaceContainerHigh.copy(alpha = 0.90f),
                pressedColor = scheme.surfaceContainerHigh,
                modifier = Modifier.height(34.dp).padding(horizontal = 2.dp),
            ) {
                Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    VectorListViewIcon(color = scheme.onSurface, size = 15.dp)
                    Text(text = "${pagerState.currentPage + 1} / ${items.size}", color = scheme.onSurfaceVariant, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // 停稳淡入标题，快速翻动中保持干净无闪烁
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 11.dp, start = 26.dp, end = 26.dp)
                .graphicsLayer { alpha = captionAlpha }
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xB80E1117))
                .clickable(enabled = isSettled) { WearHaptics.click(view); onSelectIndex(pagerState.currentPage) }
                .padding(horizontal = 12.dp, vertical = 5.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(text = currentEntry.title, color = scheme.onBackground, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            if (currentEntry.subtitle.isNotBlank()) {
                Text(text = currentEntry.subtitle, color = scheme.onSurfaceVariant, fontSize = 10.5.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            }
        }
    }
}
