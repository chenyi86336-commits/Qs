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
        val palette = extractSixColorPalette(bitmap, Color(0xFFB9C6FF))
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
                    if (s >= 0.24f && v >= 0.20f && v <= 0.96f) {
                        val isMuddy = h in 18f..56f && s < 0.62f && v < 0.68f
                        val mudPenalty = if (isMuddy) 0.18f else 1.0f
                        val bucket = ((h / 10f).toInt()).coerceIn(0, 35)
                        val weight = (0.08f + s * s * 1.6f) * (0.28f + 0.72f * v) * mudPenalty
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
                // 避免暗沉泥褐色，柔和拉向琥珀金或暖珊瑚色
                if (hue in 22f..46f && rawSat < 0.58f) {
                    hue = if (hue < 34f) 18f else 44f
                }
                val purifiedSat = (rawSat * 1.24f).coerceIn(0.48f, 0.88f)
                val purifiedVal = when (chosen.size) {
                    0 -> (rawVal * 1.08f).coerceIn(0.46f, 0.72f)
                    1 -> (rawVal * 0.96f).coerceIn(0.38f, 0.64f)
                    2 -> (rawVal * 0.88f).coerceIn(0.32f, 0.56f)
                    3 -> (rawVal * 0.78f).coerceIn(0.24f, 0.44f)
                    else -> (rawVal * 0.66f).coerceIn(0.16f, 0.32f)
                }
                chosen.add(hsvToColor(hue, purifiedSat, purifiedVal))
            }
        }

        val base = chosen.firstOrNull() ?: fallbackSeed
        val offsets = floatArrayOf(0f, 32f, -34f, 68f, -64f, 20f)
        val sats = floatArrayOf(0.76f, 0.72f, 0.68f, 0.62f, 0.58f, 0.52f)
        val vals = floatArrayOf(0.60f, 0.48f, 0.52f, 0.32f, 0.24f, 0.18f)
        while (chosen.size < 6) {
            val i = chosen.size
            chosen.add(shiftHue(base, offsets[i], sats[i], vals[i]))
        }
        return chosen
    }

    fun buildSixColorsFromSeed(seed: Color): List<Color> {
        val offsets = floatArrayOf(0f, 26f, -32f, 58f, -56f, 18f)
        val sats = floatArrayOf(0.74f, 0.68f, 0.70f, 0.62f, 0.56f, 0.50f)
        val vals = floatArrayOf(0.60f, 0.46f, 0.52f, 0.32f, 0.24f, 0.18f)
        return List(6) { idx ->
            shiftHue(seed, offsets[idx], sats[idx], vals[idx])
        }
    }

    fun normalizeAmoledAccent(seed: Color): Color {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(seed.toArgb(), hsv)
        val sat = hsv[1].coerceIn(0.46f, 0.84f)
        val value = hsv[2].coerceIn(0.80f, 0.96f)
        return hsvToColor(hsv[0], sat, value)
    }

    fun shiftHue(seed: Color, deltaDegrees: Float, satClamp: Float, valClamp: Float): Color {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(seed.toArgb(), hsv)
        val nextHue = (hsv[0] + deltaDegrees + 360f) % 360f
        return hsvToColor(nextHue, satClamp.coerceIn(0.32f, 0.88f), valClamp.coerceIn(0.14f, 0.86f))
    }

    fun hsvToColor(h: Float, s: Float, v: Float): Color {
        val argb = android.graphics.Color.HSVToColor(floatArrayOf(h, s, v))
        return Color(argb)
    }
}
