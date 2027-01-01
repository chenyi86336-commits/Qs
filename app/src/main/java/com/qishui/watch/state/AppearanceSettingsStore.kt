package com.qishui.watch.state

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class MotionLevel(val id: String, val label: String, val desc: String) {
    LOW("low", "低 · 淡入淡出", "最省电、极简淡入淡出"),
    MEDIUM("medium", "中 · 缩放景深", "均衡顺滑（推荐）"),
    HIGH("high", "高 · 立体翻转", "沉浸动效与流体涟漪");

    companion object {
        fun fromId(id: String?): MotionLevel = entries.firstOrNull { it.id == id } ?: MEDIUM
    }
}

data class WearAppearanceSettings(
    val coverColorsEnabled: Boolean = true,
    val fluidBackgroundEnabled: Boolean = true,
    val shareBackground: Boolean = false,
    val showBatteryPercent: Boolean = false,
    val coverFlowEnabled: Boolean = true,
    val hiResBadgeEnabled: Boolean = true,
    val rhythmVisualizerEnabled: Boolean = false,
    val flip3dAnimationEnabled: Boolean = false,
    val petalRotateEnabled: Boolean = true,
    val hdCoverCacheEnabled: Boolean = true,
    val aodDimModeEnabled: Boolean = false,
    val powerSaverEnabled: Boolean = false,
    val motionLevel: MotionLevel = MotionLevel.MEDIUM,
    val hapticsEnabled: Boolean = true,
    val onboardingHintDismissed: Boolean = false,
)

object AppearanceSettingsStore {
    private const val PREF_NAME = "qishui_appearance_prefs"
    private const val KEY_COVER_COLORS = "cover_colors"
    private const val KEY_FLUID_BG = "fluid_bg"
    private const val KEY_SHARE_BG = "share_bg"
    private const val KEY_BATTERY = "show_battery"
    private const val KEY_COVER_FLOW = "cover_flow_enabled"
    private const val KEY_HIRES_BADGE = "hires_badge"
    private const val KEY_RHYTHM_VIZ = "rhythm_viz_v2"
    private const val KEY_FLIP_3D = "flip_3d"
    private const val KEY_PETAL_ROTATE = "petal_rotate"
    private const val KEY_HD_COVER = "hd_cover"
    private const val KEY_AOD_DIM = "aod_dim"
    private const val KEY_POWER_SAVER = "power_saver"
    private const val KEY_MOTION_LEVEL = "motion_level"
    private const val KEY_HAPTICS = "haptics_enabled"
    private const val KEY_ONBOARDING_HINT = "onboarding_hint_dismissed"

    private val _state = MutableStateFlow(WearAppearanceSettings())
    val state: StateFlow<WearAppearanceSettings> = _state.asStateFlow()

    @Volatile
    private var appContext: Context? = null

    fun init(context: Context) {
        val ctx = context.applicationContext
        if (appContext != null) return
        appContext = ctx
        val p = ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        _state.value = WearAppearanceSettings(
            coverColorsEnabled = p.getBoolean(KEY_COVER_COLORS, true),
            fluidBackgroundEnabled = p.getBoolean(KEY_FLUID_BG, true),
            shareBackground = p.getBoolean(KEY_SHARE_BG, false),
            showBatteryPercent = p.getBoolean(KEY_BATTERY, false),
            coverFlowEnabled = p.getBoolean(KEY_COVER_FLOW, true),
            hiResBadgeEnabled = p.getBoolean(KEY_HIRES_BADGE, true),
            rhythmVisualizerEnabled = p.getBoolean(KEY_RHYTHM_VIZ, false),
            flip3dAnimationEnabled = p.getBoolean(KEY_FLIP_3D, false),
            petalRotateEnabled = p.getBoolean(KEY_PETAL_ROTATE, true),
            hdCoverCacheEnabled = p.getBoolean(KEY_HD_COVER, true),
            aodDimModeEnabled = p.getBoolean(KEY_AOD_DIM, false),
            powerSaverEnabled = p.getBoolean(KEY_POWER_SAVER, false),
            motionLevel = MotionLevel.fromId(p.getString(KEY_MOTION_LEVEL, MotionLevel.MEDIUM.id)),
            hapticsEnabled = p.getBoolean(KEY_HAPTICS, true),
            onboardingHintDismissed = p.getBoolean(KEY_ONBOARDING_HINT, false),
        )
    }

    fun applyPresetImmersive() {
        PowerSaverStore.setManualEnabled(false)
        update {
            it.copy(
                powerSaverEnabled = false,
                fluidBackgroundEnabled = true,
                coverColorsEnabled = true,
                petalRotateEnabled = true,
                rhythmVisualizerEnabled = true,
                flip3dAnimationEnabled = true,
                motionLevel = MotionLevel.HIGH,
            )
        }
    }

    fun applyPresetBalanced() {
        PowerSaverStore.setManualEnabled(false)
        update {
            it.copy(
                powerSaverEnabled = false,
                fluidBackgroundEnabled = true,
                coverColorsEnabled = true,
                petalRotateEnabled = true,
                rhythmVisualizerEnabled = false,
                flip3dAnimationEnabled = false,
                motionLevel = MotionLevel.MEDIUM,
            )
        }
    }

    /** 无损省电预设：仅打开 PowerSaverStore 手动省电，绝不篡改用户原本的外观细项开关 */
    fun applyPresetPowerSaver() {
        PowerSaverStore.setManualEnabled(true)
    }

    fun update(transform: (WearAppearanceSettings) -> WearAppearanceSettings) {
        val next = transform(_state.value)
        _state.value = next
        val ctx = appContext ?: return
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_COVER_COLORS, next.coverColorsEnabled)
            .putBoolean(KEY_FLUID_BG, next.fluidBackgroundEnabled)
            .putBoolean(KEY_SHARE_BG, next.shareBackground)
            .putBoolean(KEY_BATTERY, next.showBatteryPercent)
            .putBoolean(KEY_COVER_FLOW, next.coverFlowEnabled)
            .putBoolean(KEY_HIRES_BADGE, next.hiResBadgeEnabled)
            .putBoolean(KEY_RHYTHM_VIZ, next.rhythmVisualizerEnabled)
            .putBoolean(KEY_FLIP_3D, next.flip3dAnimationEnabled)
            .putBoolean(KEY_PETAL_ROTATE, next.petalRotateEnabled)
            .putBoolean(KEY_HD_COVER, next.hdCoverCacheEnabled)
            .putBoolean(KEY_AOD_DIM, next.aodDimModeEnabled)
            .putBoolean(KEY_POWER_SAVER, next.powerSaverEnabled)
            .putString(KEY_MOTION_LEVEL, next.motionLevel.id)
            .putBoolean(KEY_HAPTICS, next.hapticsEnabled)
            .putBoolean(KEY_ONBOARDING_HINT, next.onboardingHintDismissed)
            .apply()
    }
}
