package com.qishui.watch.ui.components

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween

/**
 * 全站统一动效参数层（MotionTokens）：
 * 全站所有页面与组件的时长、缓动、弹簧全部由此处统一引用，零裸写 tween(数字)。
 */
object MotionTokens {
    val StandardDecel = CubicBezierEasing(0.18f, 0.0f, 0.0f, 1.0f)
    val EmphasizedDecel = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f)

    // 1. 微交互与淡入淡出
    const val MICRO_MS = 180
    const val FAST_FADE_MS = 140
    const val QUICK_EXIT_MS = 70
    const val PRESS_SCALE_SPRING_DAMPING = 0.68f
    const val PRESS_SCALE_SPRING_STIFFNESS = 680f

    // 2. 花瓣三通道形变（形状+颜色+图标 ~380ms 弹簧阻尼 0.80）与切歌箭头动态 (~480ms)
    const val PETAL_SPRING_DAMPING = 0.80f
    const val PETAL_SPRING_STIFFNESS = 320f
    const val ICON_MORPH_MS = 340
    const val SKIP_ICON_OUT_MS = 210
    const val SKIP_ICON_IN_MS = 270
    const val PROGRESS_SMOOTH_MS = 220
    const val LOADING_SPIN_MS = 950

    // 3. 封面共享元素飞入/飞出（380ms 先快后慢轻微弹性）
    const val SHARED_COVER_FLIGHT_MS = 380
    const val SHARED_COVER_EXIT_MS = 340
    const val SHARED_COVER_FADE_MS = 120

    // 4. 页面进出转场
    const val NAV_PUSH_MS = 320
    const val NAV_PUSH_OUT_MS = 240
    const val NAV_PUSH_STD_OUT_MS = 220
    const val NAV_POP_MS = 280
    const val NAV_POP_OUT_MS = 220
    const val NAV_FADE_IN_MS = 200
    const val NAV_FADE_OUT_MS = 160
    const val NAV_POP_FADE_IN_MS = 190
    const val NAV_POP_FADE_OUT_MS = 150
    const val NAV_SWIPE_SETTLE_MS = 190
    const val NAV_FADE_MS = 200

    // 5. 切歌标题、音量 HUD、页名指示器、提示胶囊
    const val TITLE_OUT_MS = 150
    const val TITLE_FADE_OUT_MS = 130
    const val HUD_VALUE_MS = 120
    const val HUD_ENTER_MS = 140
    const val HUD_EXIT_MS = 260
    const val PAGE_IND_IN_MS = 120
    const val PAGE_IND_OUT_MS = 300
    const val HINT_ENTER_MS = 240
    const val HINT_EXIT_MS = 200

    // 6. 背景流体（780ms）、主题取色、微光常亮层
    const val TRACK_BG_TRANSITION_MS = 780
    const val FLUID_BRIGHTNESS_MS = 420
    const val BG_CROSSFADE_MS = 360
    const val THEME_COLOR_MS = 460
    const val AMBIENT_ENTER_MS = 420
    const val AMBIENT_EXIT_MS = 180
    const val AMBIENT_DRIFT_MS = 900

    // 7. 歌词与均衡器动画
    const val LYRIC_FADE_MS = 240
    const val LYRIC_ALPHA_MS = 260
    const val LYRIC_DOTS_CYCLE_MS = 1500
    const val EQ_BAR_1_MS = 520
    const val EQ_BAR_2_MS = 420
    const val EQ_BAR_3_MS = 600
    const val MINI_EQ_CYCLE_MS = 1050

    // 8. Toast 与撤销条
    const val TOAST_ENTER_MS = 200
    const val TOAST_EXIT_MS = 200
    const val TOAST_HOLD_MS = 2600L
    const val UNDO_HOLD_MS = 3000L

    fun <T> microTween(scale: Float = 1f): FiniteAnimationSpec<T> =
        tween(durationMillis = (MICRO_MS * scale).toInt().coerceAtLeast(80), easing = StandardDecel)

    fun <T> linearTween(durationMs: Int): FiniteAnimationSpec<T> =
        tween(durationMillis = durationMs, easing = LinearEasing)

    fun <T> decelTween(durationMs: Int): FiniteAnimationSpec<T> =
        tween(durationMillis = durationMs, easing = StandardDecel)

    fun <T> emphasizedTween(durationMs: Int): FiniteAnimationSpec<T> =
        tween(durationMillis = durationMs, easing = EmphasizedDecel)

    fun petalSpring(): FiniteAnimationSpec<Float> =
        spring(dampingRatio = PETAL_SPRING_DAMPING, stiffness = PETAL_SPRING_STIFFNESS)

    fun pressSpring(): FiniteAnimationSpec<Float> =
        spring(dampingRatio = PRESS_SCALE_SPRING_DAMPING, stiffness = PRESS_SCALE_SPRING_STIFFNESS)

    fun coverFlowSnapSpring(): FiniteAnimationSpec<Float> =
        spring(dampingRatio = 0.78f, stiffness = 360f)

    fun sharedFlightSpring(): FiniteAnimationSpec<Float> =
        spring(dampingRatio = 0.82f, stiffness = 340f)

    fun dismissReboundSpring(): FiniteAnimationSpec<Float> =
        spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow)

    fun swipeActionSpring(): FiniteAnimationSpec<Float> =
        spring(stiffness = Spring.StiffnessMedium)

    fun lyricScaleSpring(): FiniteAnimationSpec<Float> =
        spring(dampingRatio = 0.74f, stiffness = Spring.StiffnessLow)
}
