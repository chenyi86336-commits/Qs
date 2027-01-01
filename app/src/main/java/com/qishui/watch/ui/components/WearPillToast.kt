package com.qishui.watch.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class PillToastMessage(
    val id: Long = 0L,
    val text: String = "",
    val isError: Boolean = false,
    val actionLabel: String? = null,
    val onAction: (() -> Unit)? = null,
    val durationMs: Long = MotionTokens.TOAST_HOLD_MS,
)

object WearToastHost {
    private val _current = MutableStateFlow<PillToastMessage?>(null)
    val current: StateFlow<PillToastMessage?> = _current.asStateFlow()

    fun show(text: String, isError: Boolean = false, durationMs: Long = MotionTokens.TOAST_HOLD_MS) {
        if (text.isBlank()) return
        _current.value = PillToastMessage(
            id = System.nanoTime(),
            text = text,
            isError = isError,
            durationMs = durationMs,
        )
    }

    fun showWithUndo(text: String, actionLabel: String = "撤销", onAction: () -> Unit) {
        _current.value = PillToastMessage(
            id = System.nanoTime(),
            text = text,
            actionLabel = actionLabel,
            onAction = onAction,
            durationMs = MotionTokens.UNDO_HOLD_MS,
        )
    }

    fun dismiss() {
        _current.value = null
    }
}

@Composable
fun WearPillToastOverlay(modifier: Modifier = Modifier) {
    val msg by WearToastHost.current.collectAsState()
    val scheme = MaterialTheme.colorScheme

    LaunchedEffect(msg?.id) {
        val active = msg ?: return@LaunchedEffect
        delay(active.durationMs)
        if (WearToastHost.current.value?.id == active.id) {
            WearToastHost.dismiss()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(bottom = 14.dp, start = 20.dp, end = 20.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        AnimatedVisibility(
            visible = msg != null,
            enter = fadeIn(tween(MotionTokens.TOAST_ENTER_MS)) +
                slideInVertically(tween(MotionTokens.TOAST_ENTER_MS, easing = MotionTokens.StandardDecel)) { it / 2 },
            exit = fadeOut(tween(MotionTokens.TOAST_EXIT_MS)) +
                slideOutVertically(tween(MotionTokens.TOAST_EXIT_MS)) { it / 2 },
        ) {
            val active = msg ?: return@AnimatedVisibility
            val bg = if (active.isError) scheme.errorContainer else scheme.surfaceContainerHigh
            val fg = if (active.isError) scheme.onErrorContainer else scheme.onSurface
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(bg.copy(alpha = 0.96f))
                    .clickable { WearToastHost.dismiss() }
                    .padding(horizontal = 14.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = active.text,
                    color = fg,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!active.actionLabel.isNullOrBlank() && active.onAction != null) {
                    Text(
                        text = active.actionLabel,
                        color = scheme.primary,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable {
                            active.onAction.invoke()
                            WearToastHost.dismiss()
                        },
                    )
                }
            }
        }
    }
}
