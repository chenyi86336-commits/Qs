package com.qishui.watch.ui.theme

import android.content.Context

object ThemeStore {
    private const val PREF_NAME = "qishui_watch_theme_prefs"
    private const val KEY_PRESET = "selected_theme_preset"

    fun loadPreset(context: Context): ThemePreset {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val stored = prefs.getString(KEY_PRESET, ThemePreset.DYNAMIC_COVER.id)
        return ThemePreset.fromId(stored)
    }

    fun savePreset(context: Context, preset: ThemePreset) {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_PRESET, preset.id).apply()
    }
}
