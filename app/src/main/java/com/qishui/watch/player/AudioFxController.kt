package com.qishui.watch.player

import android.content.Context
import android.media.audiofx.Equalizer
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class EqPreset(val id: String, val label: String, val shortLabel: String) {
    FLAT("flat", "原声直通", "原声"),
    SODA_BASS("soda_bass", "汽水重低音", "低音"),
    VOCAL_CLEAR("vocal_clear", "清澈人声", "人声"),
    NIGHT_LOUNGE("night_lounge", "深夜环绕", "深夜"),
    ELECTRONIC("electronic", "电音脉冲", "电音");

    fun next(): EqPreset {
        val list = entries
        return list[(ordinal + 1) % list.size]
    }
}

enum class AudioEngineMode(val id: String, val label: String, val shortLabel: String, val desc: String) {
    STANDARD("standard", "标准快发内核", "标准", "低延迟低功耗原生直出"),
    FLOAT_32BIT("float32", "Hi-Res 浮点直通", "32-bit", "32-bit Float 高动态零截断"),
    HIRES_RESAMPLE("resample", "Lanczos-3 重采样", "重采样", "6点抗混叠重采样避开系统SRC"),
    STUDIO_DSP("studio_dsp", "母带暖声 DSP", "母带DSP", "48kHz重采样 + 声场展宽 + 软限幅");

    companion object {
        fun fromId(id: String?): AudioEngineMode = entries.firstOrNull { it.id == id } ?: STANDARD
    }
}

enum class ResampleTarget(val id: String, val hz: Int, val label: String, val shortLabel: String) {
    NATIVE("native", 0, "跟随音源原采样率", "原采样率"),
    HZ_48000("48k", 48_000, "48 kHz (推荐免二次SRC)", "48 kHz"),
    HZ_96000("96k", 96_000, "96 kHz (Hi-Res 超采样)", "96 kHz");

    companion object {
        fun fromId(id: String?): ResampleTarget = entries.firstOrNull { it.id == id } ?: NATIVE
    }
}

data class AudioEngineConfig(
    val engineMode: AudioEngineMode = AudioEngineMode.STANDARD,
    val resampleTarget: ResampleTarget = ResampleTarget.NATIVE,
    val floatPcmEnabled: Boolean = false,
)

object AudioVisualizerBus {
    private val _bars = MutableStateFlow(FloatArray(7) { 0.14f })
    val bars: StateFlow<FloatArray> = _bars.asStateFlow()

    @Volatile
    var active: Boolean = false

    fun publish(values: FloatArray) {
        if (!active) return
        _bars.value = values
    }

    fun reset() {
        _bars.value = FloatArray(7) { 0.14f }
    }
}

object AudioFxController {
    private const val PREF_NAME = "qishui_audio_fx_prefs"
    private const val KEY_FLOAT_PCM = "enable_float_pcm"
    private const val KEY_ENGINE_MODE = "audio_engine_mode"
    private const val KEY_RESAMPLE_TARGET = "resample_target"

    private val _config = MutableStateFlow(AudioEngineConfig())
    val config: StateFlow<AudioEngineConfig> = _config.asStateFlow()

    private var equalizer: Equalizer? = null
    private var boundSessionId: Int = 0
    private var currentPreset: EqPreset = EqPreset.FLAT

    fun init(context: Context) {
        val p = context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val mode = AudioEngineMode.fromId(p.getString(KEY_ENGINE_MODE, AudioEngineMode.STANDARD.id))
        val resample = ResampleTarget.fromId(p.getString(KEY_RESAMPLE_TARGET, ResampleTarget.NATIVE.id))
        val floatPcm = p.getBoolean(KEY_FLOAT_PCM, mode != AudioEngineMode.STANDARD)
        _config.value = AudioEngineConfig(mode, resample, floatPcm)
    }

    fun isFloatPcmEnabled(context: Context): Boolean {
        return runCatching {
            val p = context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            val mode = AudioEngineMode.fromId(p.getString(KEY_ENGINE_MODE, AudioEngineMode.STANDARD.id))
            p.getBoolean(KEY_FLOAT_PCM, mode != AudioEngineMode.STANDARD)
        }.getOrDefault(false)
    }

    fun setFloatPcmEnabled(context: Context, enabled: Boolean) {
        runCatching {
            context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                .edit().putBoolean(KEY_FLOAT_PCM, enabled).apply()
            _config.value = _config.value.copy(floatPcmEnabled = enabled)
        }
    }

    fun setEngineMode(context: Context, mode: AudioEngineMode) {
        val autoFloat = mode != AudioEngineMode.STANDARD
        val autoResample = when (mode) {
            AudioEngineMode.HIRES_RESAMPLE ->
                if (_config.value.resampleTarget == ResampleTarget.NATIVE) ResampleTarget.HZ_48000 else _config.value.resampleTarget
            AudioEngineMode.STUDIO_DSP -> ResampleTarget.HZ_48000
            else -> _config.value.resampleTarget
        }
        context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_ENGINE_MODE, mode.id)
            .putString(KEY_RESAMPLE_TARGET, autoResample.id)
            .putBoolean(KEY_FLOAT_PCM, autoFloat)
            .apply()
        _config.value = AudioEngineConfig(mode, autoResample, autoFloat)
    }

    fun setResampleTarget(context: Context, target: ResampleTarget) {
        context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_RESAMPLE_TARGET, target.id)
            .apply()
        _config.value = _config.value.copy(resampleTarget = target)
    }

    fun effectiveTargetSampleRateHz(): Int {
        val cfg = _config.value
        return when {
            cfg.resampleTarget.hz > 0 -> cfg.resampleTarget.hz
            cfg.engineMode == AudioEngineMode.HIRES_RESAMPLE -> 48_000
            cfg.engineMode == AudioEngineMode.STUDIO_DSP -> 48_000
            else -> 0
        }
    }

    fun isStudioDspActive(): Boolean = _config.value.engineMode == AudioEngineMode.STUDIO_DSP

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
        }.onFailure { release() }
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

/**
 * 6 点加窗 Lanczos-3 抗混叠重采样核（查表加速 + TPDF 三角抖动降噪）：
 * 相比普通线性/低阶插值，高频延展更纯净、混叠失真极低；同时支持 16-bit PCM 与 32-bit Float PCM，
 * 关闭重采样时返回 NOT_SET 零拷贝直通。
 */
@UnstableApi
class HighPrecisionResamplerProcessor : BaseAudioProcessor() {
    companion object {
        private const val LUT_SIZE = 256
        private const val TAPS = 6
        private val KERNEL_LUT = Array(LUT_SIZE + 1) { phaseIdx ->
            val t = phaseIdx.toDouble() / LUT_SIZE.toDouble()
            val w = FloatArray(TAPS)
            var sum = 0.0
            for (k in 0 until TAPS) {
                val x = t - (k - 2) // 窗口 [-2, -1, 0, 1, 2, 3]
                val v = lanczos3(x)
                w[k] = v.toFloat()
                sum += v
            }
            if (sum != 0.0) {
                val inv = (1.0 / sum).toFloat()
                for (k in 0 until TAPS) w[k] *= inv
            }
            w
        }

        private fun lanczos3(x: Double): Double {
            val ax = kotlin.math.abs(x)
            if (ax < 1e-7) return 1.0
            if (ax >= 3.0) return 0.0
            val px = PI * x
            val px3 = px / 3.0
            return (sin(px) / px) * (sin(px3) / px3)
        }
    }

    private var inRate: Int = 0
    private var outRate: Int = 0
    private var channels: Int = 2
    private var isFloat: Boolean = false
    private var fracPos: Double = 0.0
    private var prevSamples: FloatArray = FloatArray(12)
    private var rngState: Int = 0x2468ACE1

    private fun nextTpdfDither(): Float {
        // 快速 Xorshift32 生成三角概率密度抖动，消除 16-bit 量化台阶失真
        rngState = rngState xor (rngState shl 13)
        rngState = rngState xor (rngState ushr 17)
        rngState = rngState xor (rngState shl 5)
        val r1 = (rngState and 0xFFFF) / 65536f
        rngState = rngState xor (rngState shl 13)
        rngState = rngState xor (rngState ushr 17)
        rngState = rngState xor (rngState shl 5)
        val r2 = (rngState and 0xFFFF) / 65536f
        return (r1 - r2) / 32768f
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        val targetHz = AudioFxController.effectiveTargetSampleRateHz()
        val enc = inputAudioFormat.encoding
        if (targetHz <= 0 || targetHz == inputAudioFormat.sampleRate ||
            (enc != C.ENCODING_PCM_16BIT && enc != C.ENCODING_PCM_FLOAT) ||
            inputAudioFormat.channelCount !in 1..2
        ) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        inRate = inputAudioFormat.sampleRate
        outRate = targetHz
        channels = inputAudioFormat.channelCount
        isFloat = enc == C.ENCODING_PCM_FLOAT
        fracPos = 0.0
        prevSamples = FloatArray(channels * 5)
        return AudioProcessor.AudioFormat(outRate, channels, enc)
    }

    override fun onFlush() {
        fracPos = 0.0
        prevSamples.fill(0f)
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return
        val bytesPerSample = if (isFloat) 4 else 2
        val frameSize = bytesPerSample * channels
        val inFrames = remaining / frameSize
        if (inFrames <= 0) {
            inputBuffer.position(inputBuffer.limit())
            return
        }

        val hist = 5
        val totalFrames = inFrames + hist
        val totalIn = FloatArray(totalFrames * channels)
        for (i in 0 until hist * channels) {
            totalIn[i] = prevSamples[i]
        }
        if (isFloat) {
            val fb = inputBuffer.asFloatBuffer()
            for (i in 0 until inFrames * channels) {
                totalIn[hist * channels + i] = fb.get(i)
            }
        } else {
            val sb = inputBuffer.asShortBuffer()
            for (i in 0 until inFrames * channels) {
                totalIn[hist * channels + i] = sb.get(i) / 32768f
            }
        }
        inputBuffer.position(inputBuffer.limit())

        val step = inRate.toDouble() / outRate.toDouble()
        val estOutFrames = (((inFrames - fracPos) / step).toInt() + 2).coerceAtLeast(1)
        val outBuf = replaceOutputBuffer(estOutFrames * frameSize)

        var pos = fracPos
        val maxFrameIdx = totalFrames - 1
        while (pos < inFrames.toDouble()) {
            val idx = pos.toInt()
            val t = (pos - idx).toFloat()
            val lutIdx = (t * LUT_SIZE).toInt().coerceIn(0, LUT_SIZE)
            val weights = KERNEL_LUT[lutIdx]
            // 以 idx + 2 为中心取 6 点窗口 [idx..idx+5]
            val f0 = idx.coerceIn(0, maxFrameIdx)
            val f1 = (idx + 1).coerceIn(0, maxFrameIdx)
            val f2 = (idx + 2).coerceIn(0, maxFrameIdx)
            val f3 = (idx + 3).coerceIn(0, maxFrameIdx)
            val f4 = (idx + 4).coerceIn(0, maxFrameIdx)
            val f5 = (idx + 5).coerceIn(0, maxFrameIdx)

            for (ch in 0 until channels) {
                val acc = totalIn[f0 * channels + ch] * weights[0] +
                    totalIn[f1 * channels + ch] * weights[1] +
                    totalIn[f2 * channels + ch] * weights[2] +
                    totalIn[f3 * channels + ch] * weights[3] +
                    totalIn[f4 * channels + ch] * weights[4] +
                    totalIn[f5 * channels + ch] * weights[5]
                if (isFloat) {
                    outBuf.putFloat(acc.coerceIn(-1f, 1f))
                } else {
                    val dithered = (acc + nextTpdfDither()).coerceIn(-1f, 1f)
                    outBuf.putShort((dithered * 32767f).toInt().coerceIn(-32768, 32767).toShort())
                }
            }
            pos += step
        }
        fracPos = pos - inFrames.toDouble()

        val tailStart = (totalFrames - hist) * channels
        for (i in 0 until hist * channels) {
            prevSamples[i] = totalIn[tailStart + i]
        }
        outBuf.flip()
    }
}

@UnstableApi
class StudioDspAudioProcessor : BaseAudioProcessor() {
    private var channels: Int = 2
    private var isFloat: Boolean = false
    private var prevL: Float = 0f
    private var prevR: Float = 0f

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (!AudioFxController.isStudioDspActive()) return AudioProcessor.AudioFormat.NOT_SET
        val enc = inputAudioFormat.encoding
        if (enc != C.ENCODING_PCM_16BIT && enc != C.ENCODING_PCM_FLOAT) return AudioProcessor.AudioFormat.NOT_SET
        channels = inputAudioFormat.channelCount
        isFloat = enc == C.ENCODING_PCM_FLOAT
        prevL = 0f
        prevR = 0f
        return inputAudioFormat
    }

    override fun onFlush() {
        prevL = 0f
        prevR = 0f
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return
        val outBuf = replaceOutputBuffer(remaining)
        if (channels == 2) {
            if (isFloat) {
                while (inputBuffer.remaining() >= 8) {
                    val l = inputBuffer.float
                    val r = inputBuffer.float
                    val mid = (l + r) * 0.5f
                    val side = (l - r) * 0.575f
                    var ol = mid + side
                    var or = mid - side
                    ol += (ol - prevL) * 0.042f
                    or += (or - prevR) * 0.042f
                    prevL = ol
                    prevR = or
                    outBuf.putFloat(tanh((ol * 1.03f).toDouble()).toFloat())
                    outBuf.putFloat(tanh((or * 1.03f).toDouble()).toFloat())
                }
            } else {
                while (inputBuffer.remaining() >= 4) {
                    val l = inputBuffer.short / 32768f
                    val r = inputBuffer.short / 32768f
                    val mid = (l + r) * 0.5f
                    val side = (l - r) * 0.575f
                    var ol = mid + side
                    var or = mid - side
                    ol += (ol - prevL) * 0.042f
                    or += (or - prevR) * 0.042f
                    prevL = ol
                    prevR = or
                    val sl = (tanh((ol * 1.03f).toDouble()).toFloat() * 32767f).toInt().coerceIn(-32768, 32767).toShort()
                    val sr = (tanh((or * 1.03f).toDouble()).toFloat() * 32767f).toInt().coerceIn(-32768, 32767).toShort()
                    outBuf.putShort(sl)
                    outBuf.putShort(sr)
                }
            }
        } else {
            outBuf.put(inputBuffer)
        }
        outBuf.flip()
    }
}

@UnstableApi
class RhythmTapAudioProcessor : BaseAudioProcessor() {
    private var isFloat: Boolean = false
    private var lastPublishNs: Long = 0L
    private val smoothBars = FloatArray(7) { 0.14f }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        val enc = inputAudioFormat.encoding
        if (enc != C.ENCODING_PCM_16BIT && enc != C.ENCODING_PCM_FLOAT) return AudioProcessor.AudioFormat.NOT_SET
        isFloat = enc == C.ENCODING_PCM_FLOAT
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        val nowNs = System.nanoTime()
        if (AudioVisualizerBus.active && nowNs - lastPublishNs >= 45_000_000L) {
            lastPublishNs = nowNs
            val startPos = inputBuffer.position()
            val sampleBytes = if (isFloat) 4 else 2
            val totalSamples = remaining / sampleBytes
            if (totalSamples >= 14) {
                val chunk = (totalSamples / 7).coerceAtLeast(1)
                val step = (chunk / 14).coerceAtLeast(1)
                val nextBars = FloatArray(7)
                for (b in 0 until 7) {
                    var sumSq = 0f
                    var count = 0
                    val base = b * chunk
                    var s = 0
                    while (s < chunk) {
                        val byteOffset = startPos + (base + s) * sampleBytes
                        if (byteOffset + sampleBytes <= inputBuffer.limit()) {
                            val v = if (isFloat) inputBuffer.getFloat(byteOffset) else inputBuffer.getShort(byteOffset) / 32768f
                            sumSq += v * v
                            count += 1
                        }
                        s += step
                    }
                    val rms = if (count > 0) sqrt(sumSq / count) else 0f
                    val target = (0.14f + rms * 2.55f).coerceIn(0.14f, 1.0f)
                    smoothBars[b] = smoothBars[b] * 0.46f + target * 0.54f
                    nextBars[b] = smoothBars[b]
                }
                AudioVisualizerBus.publish(nextBars)
            }
        }

        val outBuf = replaceOutputBuffer(remaining)
        outBuf.put(inputBuffer)
        outBuf.flip()
    }
}
