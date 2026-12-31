package com.qishui.watch.state

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class WearAppearanceSettings(
    val coverColorsEnabled: Boolean = true,
    val fluidBackgroundEnabled: Boolean = true,
    val shareBackground: Boolean = false,
    val showBatteryPercent: Boolean = false,
)

object AppearanceSettingsStore {
    private const val PREF_NAME = "qishui_appearance_prefs"
    private const val KEY_COVER_COLORS = "cover_colors"
    private const val KEY_FLUID_BG = "fluid_bg"
    private const val KEY_SHARE_BG = "share_bg"
    private const val KEY_BATTERY = "show_battery"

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
        )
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
            .apply()
    }
}
