package com.qishui.watch.player

import android.content.Context
import android.media.audiofx.Equalizer

enum class EqPreset(val id: String, val label: String, val shortLabel: String) {
    FLAT("flat", "原声直通 (零染色)", "原声"),
    SODA_BASS("soda_bass", "汽水重低音", "低音"),
    VOCAL_CLEAR("vocal_clear", "清澈人声", "人声"),
    NIGHT_LOUNGE("night_lounge", "深夜环绕", "深夜"),
    ELECTRONIC("electronic", "电音脉冲", "电音");

    fun next(): EqPreset {
        val list = entries
        return list[(ordinal + 1) % list.size]
    }
}

object AudioFxController {
    private const val PREF_NAME = "qishui_audio_fx_prefs"
    private const val KEY_FLOAT_PCM = "enable_float_pcm"

    private var equalizer: Equalizer? = null
    private var boundSessionId: Int = 0
    private var currentPreset: EqPreset = EqPreset.FLAT

    fun isFloatPcmEnabled(context: Context): Boolean {
        return runCatching {
            context.applicationContext
                .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_FLOAT_PCM, false)
        }.getOrDefault(false)
    }

    fun setFloatPcmEnabled(context: Context, enabled: Boolean) {
        runCatching {
            context.applicationContext
                .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_FLOAT_PCM, enabled)
                .apply()
        }
    }

    fun applyPreset(audioSessionId: Int, preset: EqPreset) {
        currentPreset = preset
        if (preset == EqPreset.FLAT) {
            release()
            return
        }
        if (audioSessionId <= 0) return
        runCatching {
            if (equalizer == null || boundSessionId != audioSessionId) {
                release()
                equalizer = Equalizer(0, audioSessionId).also { boundSessionId = audioSessionId }
            }
            val eq = equalizer ?: return
            val bandCount = eq.numberOfBands.toInt()
            if (bandCount <= 0) return
            val minLevel = eq.bandLevelRange[0].toInt()
            val maxLevel = eq.bandLevelRange[1].toInt()
            val curve = when (preset) {
                EqPreset.FLAT -> floatArrayOf(0f, 0f, 0f, 0f, 0f)
                EqPreset.SODA_BASS -> floatArrayOf(0.45f, 0.25f, -0.05f, 0.10f, 0.20f)
                EqPreset.VOCAL_CLEAR -> floatArrayOf(-0.12f, 0.10f, 0.38f, 0.30f, 0.08f)
                EqPreset.NIGHT_LOUNGE -> floatArrayOf(0.25f, 0.12f, 0.0f, -0.08f, 0.16f)
                EqPreset.ELECTRONIC -> floatArrayOf(0.38f, 0.18f, -0.10f, 0.24f, 0.40f)
            }
            for (band in 0 until bandCount) {
                val ratio = if (bandCount == 1) 0f else band.toFloat() / (bandCount - 1).toFloat()
                val curveIdx = (ratio * (curve.size - 1)).toInt().coerceIn(0, curve.lastIndex)
                val gainRatio = curve[curveIdx]
                val targetMb = if (gainRatio >= 0f) {
                    (maxLevel * gainRatio).toInt()
                } else {
                    (-minLevel * gainRatio).toInt()
                }.coerceIn(minLevel, maxLevel)
                eq.setBandLevel(band.toShort(), targetMb.toShort())
            }
            eq.enabled = true
        }.onFailure {
            release()
        }
    }

    fun getPreset(): EqPreset = currentPreset

    fun release() {
        runCatching {
            equalizer?.enabled = false
            equalizer?.release()
        }
        equalizer = null
        boundSessionId = 0
    }
}
