package com.qishui.watch.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.zIndex
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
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
 * 1:1 复刻截图（Screenshot_20270101_110826_ripple.png）的 3D 封面流组件：
 * - 纯黑 OLED 底 + 顶部居中 `≡` 切回列表模式胶囊按钮
 * - 中央圆角方正主封面 + 左右 3D 透视旋转（±44°）相邻封面 + 底部真实镜像倒影渐隐
 * - 底部深色半透标题浮层（粗体标题 + 副标题）
 * - 支持触摸横滑与表冠/表圈旋转逐张翻转，轻点居中封面立即进入/播放！
 */
@Composable
fun WearCoverFlowCarousel(
    items: List<CoverFlowEntry>,
    onSelectIndex: (Int) -> Unit,
    onSwitchToList: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (items.isEmpty()) return
    val scheme = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val focusRequester = remember { FocusRequester() }
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { items.size })
    var rotaryAccum by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .onRotaryScrollEvent { event ->
                rotaryAccum += event.verticalScrollPixels
                val threshold = 48f
                if (rotaryAccum >= threshold) {
                    rotaryAccum = 0f
                    val next = (pagerState.currentPage + 1).coerceAtMost(items.lastIndex)
                    if (next != pagerState.currentPage) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        scope.launch { pagerState.animateScrollToPage(next) }
                    }
                } else if (rotaryAccum <= -threshold) {
                    rotaryAccum = 0f
                    val prev = (pagerState.currentPage - 1).coerceAtLeast(0)
                    if (prev != pagerState.currentPage) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        scope.launch { pagerState.animateScrollToPage(prev) }
                    }
                }
                true
            }
            .focusRequester(focusRequester)
            .focusable(),
    ) {
        val cardSize = (maxWidth * 0.52f).coerceIn(104.dp, 124.dp)
        val sidePadding = ((maxWidth - cardSize) / 2f).coerceAtLeast(36.dp)
        val currentEntry = items.getOrNull(pagerState.currentPage) ?: items.first()

        // 1. 中央 3D 透视封面流 + 底部镜像倒影
        HorizontalPager(
            state = pagerState,
            pageSize = PageSize.Fixed(cardSize),
            contentPadding = PaddingValues(horizontal = sidePadding),
            pageSpacing = (-22).dp,
            beyondViewportPageCount = 2,
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.Center)
                .padding(top = 12.dp),
        ) { page ->
            val entry = items[page]
            val pageOffset = ((pagerState.currentPage - page) + pagerState.currentPageOffsetFraction).coerceIn(-2f, 2f)
            val absOffset = abs(pageOffset)
            val scale = lerp(1.0f, 0.78f, absOffset.coerceIn(0f, 1f))
            val rotY = (pageOffset * 44f).coerceIn(-52f, 52f)
            val alphaVal = lerp(1.0f, 0.55f, absOffset.coerceIn(0f, 1f))
            val bmp = rememberCoverBitmap(entry.coverUrl, maxSizePx = 180)
            val corner = RoundedCornerShape(16.dp)

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .size(width = cardSize, height = cardSize + 36.dp)
                    .zIndex(10f - absOffset)
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        rotationY = rotY
                        alpha = alphaVal
                        cameraDistance = 12f * density
                    }
                    .clickable {
                        if (page == pagerState.currentPage) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelectIndex(page)
                        } else {
                            scope.launch { pagerState.animateScrollToPage(page) }
                        }
                    },
            ) {
                // 主封面卡片
                Box(
                    modifier = Modifier
                        .size(cardSize)
                        .clip(corner)
                        .background(scheme.surfaceContainerHigh),
                    contentAlignment = Alignment.Center,
                ) {
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = entry.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        VectorPlaylistIcon(color = scheme.primary, size = 38.dp)
                    }
                }

                Spacer(modifier = Modifier.height(2.dp))

                // 3D 封面镜像倒影（垂直翻转 + 底部渐隐）
                Box(
                    modifier = Modifier
                        .size(width = cardSize, height = 34.dp)
                        .clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp))
                        .graphicsLayer {
                            scaleY = -1f
                            compositingStrategy = CompositingStrategy.Offscreen
                        }
                        .drawWithContent {
                            drawContent()
                            drawRect(
                                brush = Brush.verticalGradient(
                                    0.0f to Color.Transparent,
                                    0.55f to Color.Black.copy(alpha = 0.20f),
                                    1.0f to Color.Black.copy(alpha = 0.52f),
                                ),
                                blendMode = BlendMode.DstIn,
                            )
                        },
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Box(modifier = Modifier.fillMaxSize().background(scheme.surfaceContainer))
                    }
                }
            }
        }

        // 2. 顶部居中 `≡` 切回列表模式胶囊按钮（1:1 复刻截图位置与造型）
        TactileGlassButton(
            onClick = onSwitchToList,
            shape = RoundedCornerShape(50),
            containerColor = Color(0xFF20252E),
            pressedColor = Color(0xFF2E3542),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 24.dp)
                .size(width = 44.dp, height = 30.dp),
        ) {
            VectorListViewIcon(color = Color.White.copy(alpha = 0.92f), size = 17.dp)
        }

        // 3. 底部半透标题浮层（粗体标题 + 副标题，与截图 1:1 呼应）
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 14.dp, start = 24.dp, end = 24.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color(0x9912151C), Color(0xCC0A0C10)),
                    )
                )
                .clickable { onSelectIndex(pagerState.currentPage) }
                .padding(horizontal = 14.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = currentEntry.title,
                color = Color.White,
                fontSize = 15.5.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
            if (currentEntry.subtitle.isNotBlank()) {
                Text(
                    text = currentEntry.subtitle,
                    color = Color(0xFFC2C9D6),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}
