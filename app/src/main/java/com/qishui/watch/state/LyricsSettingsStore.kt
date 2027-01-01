package com.qishui.watch.state

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class WearLyricFontSize(val id: String, val label: String, val mainSp: Float, val activeSp: Float) {
    SMALL("small", "小号", 13.5f, 16f),
    MEDIUM("medium", "标准", 15f, 17.5f),
    LARGE("large", "大号", 17f, 20f);

    companion object {
        fun fromId(id: String?): WearLyricFontSize = entries.firstOrNull { it.id == id } ?: MEDIUM
    }
}

data class WearLyricsSettings(
    val wordHighlight: Boolean = true,
    val sweepStyle: Boolean = true,
    val focusBlur: Boolean = false,
    val edgeFade: Boolean = true,
    val tapToSeek: Boolean = true,
    val centerAlign: Boolean = true,
    val fontSize: WearLyricFontSize = WearLyricFontSize.MEDIUM,
)

object LyricsSettingsStore {
    private const val PREF_NAME = "qishui_lyrics_prefs"
    private const val KEY_WORD_HL = "word_hl"
    private const val KEY_SWEEP = "sweep_style"
    private const val KEY_BLUR = "focus_blur_v2"
    private const val KEY_EDGE_FADE = "edge_fade"
    private const val KEY_TAP_SEEK = "tap_seek"
    private const val KEY_CENTER = "center_align"
    private const val KEY_FONT = "font_size"

    private val _state = MutableStateFlow(WearLyricsSettings())
    val state: StateFlow<WearLyricsSettings> = _state.asStateFlow()

    @Volatile
    private var appContext: Context? = null

    fun init(context: Context) {
        val ctx = context.applicationContext
        if (appContext != null) return
        appContext = ctx
        val p = ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        _state.value = WearLyricsSettings(
            wordHighlight = p.getBoolean(KEY_WORD_HL, true),
            sweepStyle = p.getBoolean(KEY_SWEEP, true),
            focusBlur = p.getBoolean(KEY_BLUR, false),
            edgeFade = p.getBoolean(KEY_EDGE_FADE, true),
            tapToSeek = p.getBoolean(KEY_TAP_SEEK, true),
            centerAlign = p.getBoolean(KEY_CENTER, true),
            fontSize = WearLyricFontSize.fromId(p.getString(KEY_FONT, WearLyricFontSize.MEDIUM.id)),
        )
    }

    fun update(transform: (WearLyricsSettings) -> WearLyricsSettings) {
        val next = transform(_state.value)
        _state.value = next
        val ctx = appContext ?: return
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_WORD_HL, next.wordHighlight)
            .putBoolean(KEY_SWEEP, next.sweepStyle)
            .putBoolean(KEY_BLUR, next.focusBlur)
            .putBoolean(KEY_EDGE_FADE, next.edgeFade)
            .putBoolean(KEY_TAP_SEEK, next.tapToSeek)
            .putBoolean(KEY_CENTER, next.centerAlign)
            .putString(KEY_FONT, next.fontSize.id)
            .apply()
    }
}
