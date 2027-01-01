package com.qishui.watch.ui.components

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.View
import com.qishui.watch.state.AppearanceSettingsStore

/**
 * 统一语义化震动入口（以 Samsung Galaxy Watch7 44mm 触摸表圈为第一验收基准）：
 * - 分级节流：
 *   1) 低优滚动刻度（tick / focus）独立 30ms 节流，防止触摸表圈快滚嗡嗡震麻手；
 *   2) 高优事件（confirm / reject / limit / click / toggle / gestureThreshold / longPress）
 *      独立 15ms 防重入通道，绝不会被紧邻的 tick/focus 吞掉！
 * - 统一尊重系统 haptic_feedback_enabled 与 App 内开关。
 * - 兜底顺序：Android 语义常量 (API 30/34+) -> VibrationEffect 预定义 -> <=20ms 轻震 oneShot。
 */
object WearHaptics {
    private const val SCROLL_THROTTLE_MS = 30L
    private const val PRIORITY_THROTTLE_MS = 15L
    private var lastScrollUptimeMs: Long = 0L
    private var lastPriorityUptimeMs: Long = 0L

    private fun isHapticAllowed(context: Context): Boolean {
        if (!AppearanceSettingsStore.state.value.hapticsEnabled) return false
        return runCatching {
            Settings.System.getInt(context.contentResolver, Settings.System.HAPTIC_FEEDBACK_ENABLED, 1) == 1
        }.getOrDefault(true)
    }

    private fun canVibrateScroll(context: Context): Boolean {
        if (!isHapticAllowed(context)) return false
        val now = SystemClock.uptimeMillis()
        if (now - lastScrollUptimeMs < SCROLL_THROTTLE_MS) return false
        lastScrollUptimeMs = now
        return true
    }

    private fun canVibratePriority(context: Context): Boolean {
        if (!isHapticAllowed(context)) return false
        val now = SystemClock.uptimeMillis()
        if (now - lastPriorityUptimeMs < PRIORITY_THROTTLE_MS) return false
        lastPriorityUptimeMs = now
        return true
    }

    private fun vibratorOf(context: Context): Vibrator? {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getSystemService(VibratorManager::class.java)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
        }.getOrNull()
    }

    private fun fallbackOneShot(context: Context, durationMs: Long, amplitude: Int, predefinedEffect: Int? = null) {
        val vib = vibratorOf(context) ?: return
        if (!vib.hasVibrator()) return
        runCatching {
            if (predefinedEffect != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                vib.vibrate(VibrationEffect.createPredefined(predefinedEffect))
            } else {
                vib.vibrate(VibrationEffect.createOneShot(durationMs.coerceIn(8L, 20L), amplitude.coerceIn(40, 180)))
            }
        }
    }

    private fun performViewHaptic(view: View, constant: Int): Boolean {
        return runCatching {
            view.performHapticFeedback(constant, HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING)
        }.getOrDefault(false)
    }

    fun tick(view: View) {
        if (!canVibrateScroll(view.context)) return
        val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            HapticFeedbackConstants.SEGMENT_FREQUENT_TICK
        } else {
            HapticFeedbackConstants.CLOCK_TICK
        }
        if (!performViewHaptic(view, constant)) {
            fallbackOneShot(view.context, 8L, 80, VibrationEffect.EFFECT_TICK)
        }
    }

    fun focus(view: View) {
        if (!canVibrateScroll(view.context)) return
        val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            HapticFeedbackConstants.SEGMENT_TICK
        } else {
            HapticFeedbackConstants.CLOCK_TICK
        }
        if (!performViewHaptic(view, constant)) {
            fallbackOneShot(view.context, 10L, 105, VibrationEffect.EFFECT_TICK)
        }
    }

    fun limit(view: View) {
        if (!canVibratePriority(view.context)) return
        val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            HapticFeedbackConstants.SEGMENT_TICK
        } else {
            HapticFeedbackConstants.CONTEXT_CLICK
        }
        if (!performViewHaptic(view, constant)) {
            fallbackOneShot(view.context, 14L, 140, VibrationEffect.EFFECT_CLICK)
        }
    }

    fun click(view: View) {
        if (!canVibratePriority(view.context)) return
        if (!performViewHaptic(view, HapticFeedbackConstants.CONTEXT_CLICK)) {
            fallbackOneShot(view.context, 10L, 100, VibrationEffect.EFFECT_CLICK)
        }
    }

    fun toggleOn(view: View) {
        if (!canVibratePriority(view.context)) return
        val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            HapticFeedbackConstants.TOGGLE_ON
        } else {
            HapticFeedbackConstants.CONTEXT_CLICK
        }
        if (!performViewHaptic(view, constant)) {
            fallbackOneShot(view.context, 12L, 120, VibrationEffect.EFFECT_CLICK)
        }
    }

    fun toggleOff(view: View) {
        if (!canVibratePriority(view.context)) return
        val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            HapticFeedbackConstants.TOGGLE_OFF
        } else {
            HapticFeedbackConstants.CLOCK_TICK
        }
        if (!performViewHaptic(view, constant)) {
            fallbackOneShot(view.context, 9L, 90, VibrationEffect.EFFECT_TICK)
        }
    }

    fun confirm(view: View) {
        if (!canVibratePriority(view.context)) return
        val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.CONFIRM
        } else {
            HapticFeedbackConstants.CONTEXT_CLICK
        }
        if (!performViewHaptic(view, constant)) {
            fallbackOneShot(view.context, 15L, 150, VibrationEffect.EFFECT_CLICK)
        }
    }

    fun reject(view: View) {
        if (!canVibratePriority(view.context)) return
        val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.REJECT
        } else {
            HapticFeedbackConstants.LONG_PRESS
        }
        if (!performViewHaptic(view, constant)) {
            fallbackOneShot(view.context, 18L, 160, VibrationEffect.EFFECT_DOUBLE_CLICK)
        }
    }

    fun gestureThreshold(view: View) {
        if (!canVibratePriority(view.context)) return
        val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            HapticFeedbackConstants.GESTURE_THRESHOLD_ACTIVATE
        } else {
            HapticFeedbackConstants.CONTEXT_CLICK
        }
        if (!performViewHaptic(view, constant)) {
            fallbackOneShot(view.context, 12L, 110, VibrationEffect.EFFECT_CLICK)
        }
    }

    fun longPress(view: View) {
        if (!canVibratePriority(view.context)) return
        if (!performViewHaptic(view, HapticFeedbackConstants.LONG_PRESS)) {
            fallbackOneShot(view.context, 18L, 140, VibrationEffect.EFFECT_HEAVY_CLICK)
        }
    }
}
