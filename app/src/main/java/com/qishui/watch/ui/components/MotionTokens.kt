package com.qishui.watch.ui.components

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween

/**
 * 全站统一动效参数层（MotionTokens）：
 * 所有微交互、花瓣形变、页面转场、切歌背景波浪、Toast 均从此处引用，
 * 并受全局倍率与省电状态统一约束。
 */
object MotionTokens {
    val StandardDecel = CubicBezierEasing(0.18f, 0.0f, 0.0f, 1.0f)
    val EmphasizedDecel = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f)

    // 1. 微交互（按压、开关、图标切换）
    const val MICRO_MS = 180
    const val PRESS_SCALE_SPRING_DAMPING = 0.68f
    const val PRESS_SCALE_SPRING_STIFFNESS = 680f

    // 2. 花瓣形变（弹性、阻尼 0.80 避免过冲晃眼）
    const val PETAL_SPRING_DAMPING = 0.80f
    const val PETAL_SPRING_STIFFNESS = 340f

    // 3. 图标形变（播放/暂停 ~300ms）
    const val ICON_MORPH_MS = 300

    // 4. 页面进出转场（300-360ms）
    const val NAV_PUSH_MS = 320
    const val NAV_POP_MS = 280
    const val NAV_SWIPE_SETTLE_MS = 190
    const val NAV_FADE_MS = 200

    // 5. 切歌流体背景过渡（780ms）
    const val TRACK_BG_TRANSITION_MS = 780

    // 6. Toast 与撤销条
    const val TOAST_ENTER_MS = 200
    const val TOAST_EXIT_MS = 200
    const val TOAST_HOLD_MS = 2600L
    const val UNDO_HOLD_MS = 3000L

    fun <T> microTween(scale: Float = 1f): FiniteAnimationSpec<T> =
        tween(durationMillis = (MICRO_MS * scale).toInt().coerceAtLeast(80), easing = StandardDecel)

    fun petalSpring(): FiniteAnimationSpec<Float> =
        spring(dampingRatio = PETAL_SPRING_DAMPING, stiffness = PETAL_SPRING_STIFFNESS)

    fun pressSpring(): FiniteAnimationSpec<Float> =
        spring(dampingRatio = PRESS_SCALE_SPRING_DAMPING, stiffness = PRESS_SCALE_SPRING_STIFFNESS)

    fun navPushTween(durationMs: Int = NAV_PUSH_MS): FiniteAnimationSpec<Float> =
        tween(durationMillis = durationMs, easing = StandardDecel)

    fun navPopTween(durationMs: Int = NAV_POP_MS): FiniteAnimationSpec<Float> =
        tween(durationMillis = durationMs, easing = StandardDecel)
}
