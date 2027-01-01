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
 * 统一语义化震动入口（以 Samsung Galaxy Watch7 44mm 触摸表圈为基准调校）：
 * - 统一检查系统 haptic_feedback_enabled + App 内开关 + 30ms 节流，杜绝震麻手。
 * - 兜底顺序：Android 语义常量 (API 30/34+) -> VibrationEffect 预定义 -> 10ms 轻震 oneShot。
 * - 日常交互严禁超过 20ms，仅睡眠定时等闹钟级事件允许波形。
 */
object WearHaptics {
    private const val THROTTLE_MS = 30L
    private var lastHapticUptimeMs: Long = 0L

    private fun canVibrate(context: Context): Boolean {
        if (!AppearanceSettingsStore.state.value.hapticsEnabled) return false
        val sysEnabled = runCatching {
            Settings.System.getInt(context.contentResolver, Settings.System.HAPTIC_FEEDBACK_ENABLED, 1) == 1
        }.getOrDefault(true)
        if (!sysEnabled) return false
        val now = SystemClock.uptimeMillis()
        if (now - lastHapticUptimeMs < THROTTLE_MS) return false
        lastHapticUptimeMs = now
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
                vib.vibrate(VibrationEffect.createOneShot(durationMs.coerceIn(8L, 24L), amplitude.coerceIn(40, 180)))
            }
        }
    }

    private fun performViewHaptic(view: View, constant: Int): Boolean {
        return runCatching {
            view.performHapticFeedback(constant, HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING)
        }.getOrDefault(false)
    }

    /** 轻刻度（触摸表圈调音量、封面流翻页） */
    fun tick(view: View) {
        if (!canVibrate(view.context)) return
        val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            HapticFeedbackConstants.SEGMENT_FREQUENT_TICK
        } else {
            HapticFeedbackConstants.CLOCK_TICK
        }
        if (!performViewHaptic(view, constant)) {
            fallbackOneShot(view.context, 8L, 80, VibrationEffect.EFFECT_TICK)
        }
    }

    /** 边界阻尼震（音量到最大/最小、封面流到首/尾，调用方需负责离开边界后重新武装） */
    fun limit(view: View) {
        if (!canVibrate(view.context)) return
        val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            HapticFeedbackConstants.SEGMENT_TICK
        } else {
            HapticFeedbackConstants.CONTEXT_CLICK
        }
        if (!performViewHaptic(view, constant)) {
            fallbackOneShot(view.context, 14L, 140, VibrationEffect.EFFECT_CLICK)
        }
    }

    /** 关键按钮轻点（切歌等） */
    fun click(view: View) {
        if (!canVibrate(view.context)) return
        if (!performViewHaptic(view, HapticFeedbackConstants.CONTEXT_CLICK)) {
            fallbackOneShot(view.context, 10L, 100, VibrationEffect.EFFECT_CLICK)
        }
    }

    /** 状态切换开（播放、红心喜欢、开关开） */
    fun toggleOn(view: View) {
        if (!canVibrate(view.context)) return
        val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            HapticFeedbackConstants.TOGGLE_ON
        } else {
            HapticFeedbackConstants.CONTEXT_CLICK
        }
        if (!performViewHaptic(view, constant)) {
            fallbackOneShot(view.context, 12L, 120, VibrationEffect.EFFECT_CLICK)
        }
    }

    /** 状态切换关（暂停、取消喜欢、开关关） */
    fun toggleOff(view: View) {
        if (!canVibrate(view.context)) return
        val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            HapticFeedbackConstants.TOGGLE_OFF
        } else {
            HapticFeedbackConstants.CLOCK_TICK
        }
        if (!performViewHaptic(view, constant)) {
            fallbackOneShot(view.context, 9L, 90, VibrationEffect.EFFECT_TICK)
        }
    }

    /** 成功确认（下载完成、扫码成功、保存成功） */
    fun confirm(view: View) {
        if (!canVibrate(view.context)) return
        val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.CONFIRM
        } else {
            HapticFeedbackConstants.CONTEXT_CLICK
        }
        if (!performViewHaptic(view, constant)) {
            fallbackOneShot(view.context, 15L, 150, VibrationEffect.EFFECT_CLICK)
        }
    }

    /** 失败拒绝（操作失败、校验不通过） */
    fun reject(view: View) {
        if (!canVibrate(view.context)) return
        val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.REJECT
        } else {
            HapticFeedbackConstants.LONG_PRESS
        }
        if (!performViewHaptic(view, constant)) {
            fallbackOneShot(view.context, 18L, 160, VibrationEffect.EFFECT_DOUBLE_CLICK)
        }
    }

    /** 手势跨阈值（左滑删除、右滑返回触发） */
    fun gestureThreshold(view: View) {
        if (!canVibrate(view.context)) return
        val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            HapticFeedbackConstants.GESTURE_THRESHOLD_ACTIVATE
        } else {
            HapticFeedbackConstants.CONTEXT_CLICK
        }
        if (!performViewHaptic(view, constant)) {
            fallbackOneShot(view.context, 12L, 110, VibrationEffect.EFFECT_CLICK)
        }
    }

    /** 长按 */
    fun longPress(view: View) {
        if (!canVibrate(view.context)) return
        if (!performViewHaptic(view, HapticFeedbackConstants.LONG_PRESS)) {
            fallbackOneShot(view.context, 18L, 140, VibrationEffect.EFFECT_HEAVY_CLICK)
        }
    }
}
