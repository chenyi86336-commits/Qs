package com.qishui.watch.ui.theme

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.ContextCompat
import kotlin.math.abs
import kotlin.math.min

object DynamicColorExtractor {
    fun readSystemAccentSeed(context: Context): Color? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
        return readSystemAccentSeedApi31(context)
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun readSystemAccentSeedApi31(context: Context): Color? {
        return runCatching {
            val argb = ContextCompat.getColor(context, android.R.color.system_accent1_200)
            normalizeAmoledAccent(Color(argb))
        }.getOrNull()
    }

    fun extractSeedFromBitmap(bitmap: Bitmap): Color {
        val palette = extractSixColorPalette(bitmap, Color(0xFFA7B6CB))
        return normalizeAmoledAccent(palette.first())
    }

    fun extractSixColorPalette(bitmap: Bitmap?, fallbackSeed: Color): List<Color> {
        if (bitmap == null || bitmap.width <= 0 || bitmap.height <= 0) {
            return buildSixColorsFromSeed(fallbackSeed)
        }
        val stepX = (bitmap.width / 20).coerceAtLeast(1)
        val stepY = (bitmap.height / 20).coerceAtLeast(1)
        val buckets = FloatArray(36)
        val satSum = FloatArray(36)
        val valSum = FloatArray(36)
        val weightSum = FloatArray(36)
        val hsv = FloatArray(3)

        var y = 0
        while (y < bitmap.height) {
            var x = 0
            while (x < bitmap.width) {
                val pixel = bitmap.getPixel(x, y)
                val alpha = (pixel ushr 24) and 0xFF
                if (alpha >= 160) {
                    android.graphics.Color.colorToHSV(pixel, hsv)
                    val h = hsv[0]
                    val s = hsv[1]
                    val v = hsv[2]
                    if (s >= 0.14f && v >= 0.16f && v <= 0.96f) {
                        val isMuddy = h in 18f..54f && s < 0.58f && v < 0.65f
                        val mudPenalty = if (isMuddy) 0.20f else 1.0f
                        val bucket = ((h / 10f).toInt()).coerceIn(0, 35)
                        val weight = (0.10f + s * s * 1.4f) * (0.30f + 0.70f * v) * mudPenalty
                        buckets[bucket] += weight
                        satSum[bucket] += s * weight
                        valSum[bucket] += v * weight
                        weightSum[bucket] += weight
                    }
                }
                x += stepX
            }
            y += stepY
        }

        val ranked = (0 until 36)
            .filter { weightSum[it] > 0f }
            .sortedByDescending { buckets[it] }

        if (ranked.isEmpty()) {
            return buildSixColorsFromSeed(fallbackSeed)
        }

        val chosen = ArrayList<Color>(6)
        val usedBuckets = ArrayList<Int>(6)
        for (idx in ranked) {
            if (chosen.size >= 6) break
            val tooClose = usedBuckets.any { prev ->
                val diff = abs(prev - idx)
                min(diff, 36 - diff) < 3
            }
            if (!tooClose || chosen.size < 2) {
                usedBuckets.add(idx)
                var hue = idx * 10f + 5f
                val rawSat = satSum[idx] / weightSum[idx]
                val rawVal = valSum[idx] / weightSum[idx]
                if (hue in 20f..44f && rawSat < 0.55f) {
                    hue = if (hue < 32f) 16f else 42f
                }
                // 莫兰迪沉静压饱和，保持高级暗夜流光而非刺眼霓虹
                val refinedSat = (rawSat * 0.76f).coerceIn(0.24f, 0.54f)
                val refinedVal = when (chosen.size) {
                    0 -> (rawVal * 0.86f).coerceIn(0.32f, 0.54f)
                    1 -> (rawVal * 0.78f).coerceIn(0.26f, 0.46f)
                    2 -> (rawVal * 0.70f).coerceIn(0.22f, 0.40f)
                    3 -> (rawVal * 0.60f).coerceIn(0.16f, 0.30f)
                    else -> (rawVal * 0.50f).coerceIn(0.12f, 0.22f)
                }
                chosen.add(hsvToColor(hue, refinedSat, refinedVal))
            }
        }

        val base = chosen.firstOrNull() ?: fallbackSeed
        val offsets = floatArrayOf(0f, 24f, -26f, 48f, -46f, 14f)
        val sats = floatArrayOf(0.42f, 0.38f, 0.36f, 0.32f, 0.28f, 0.24f)
        val vals = floatArrayOf(0.46f, 0.38f, 0.40f, 0.26f, 0.20f, 0.14f)
        while (chosen.size < 6) {
            val i = chosen.size
            chosen.add(shiftHue(base, offsets[i], sats[i], vals[i]))
        }
        return chosen
    }

    fun buildSixColorsFromSeed(seed: Color): List<Color> {
        val offsets = floatArrayOf(0f, 20f, -24f, 42f, -40f, 12f)
        val sats = floatArrayOf(0.38f, 0.34f, 0.32f, 0.28f, 0.24f, 0.20f)
        val vals = floatArrayOf(0.44f, 0.36f, 0.38f, 0.24f, 0.18f, 0.13f)
        return List(6) { idx ->
            shiftHue(seed, offsets[idx], sats[idx], vals[idx])
        }
    }

    /**
     * MD3 Expressive 柔和莫兰迪主色：饱和度严格控制在 0.20~0.44，明度 0.78~0.88，
     * 呈现参考图同款高级哑光质感，高对比且绝不刺眼。
     */
    fun normalizeAmoledAccent(seed: Color): Color {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(seed.toArgb(), hsv)
        val sat = (hsv[1] * 0.72f).coerceIn(0.20f, 0.44f)
        val value = hsv[2].coerceIn(0.78f, 0.88f)
        return hsvToColor(hsv[0], sat, value)
    }

    fun shiftHue(seed: Color, deltaDegrees: Float, satClamp: Float, valClamp: Float): Color {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(seed.toArgb(), hsv)
        val nextHue = (hsv[0] + deltaDegrees + 360f) % 360f
        return hsvToColor(nextHue, satClamp.coerceIn(0.14f, 0.68f), valClamp.coerceIn(0.10f, 0.94f))
    }

    fun hsvToColor(h: Float, s: Float, v: Float): Color {
        val argb = android.graphics.Color.HSVToColor(floatArrayOf(h, s, v))
        return Color(argb)
    }
}
