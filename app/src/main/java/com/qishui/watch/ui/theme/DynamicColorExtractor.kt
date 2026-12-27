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
        val palette = extractSixColorPalette(bitmap, Color(0xFF47FFB8))
        return normalizeAmoledAccent(palette.first())
    }

    fun extractSixColorPalette(bitmap: Bitmap?, fallbackSeed: Color): List<Color> {
        if (bitmap == null || bitmap.width <= 0 || bitmap.height <= 0) {
            return buildSixColorsFromSeed(fallbackSeed)
        }
        val stepX = (bitmap.width / 22).coerceAtLeast(1)
        val stepY = (bitmap.height / 22).coerceAtLeast(1)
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
                    if (s >= 0.22f && v >= 0.18f && v <= 0.97f) {
                        val isMuddyBrown = h in 20f..58f && s < 0.48f && v < 0.55f
                        val mudPenalty = if (isMuddyBrown) 0.25f else 1.0f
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
                val hue = idx * 10f + 5f
                val rawSat = satSum[idx] / weightSum[idx]
                val rawVal = valSum[idx] / weightSum[idx]
                val purifiedSat = (rawSat * 1.18f).coerceIn(0.46f, 0.88f)
                val purifiedVal = when (chosen.size) {
                    0 -> (rawVal * 1.05f).coerceIn(0.48f, 0.74f)
                    1 -> (rawVal * 0.96f).coerceIn(0.40f, 0.66f)
                    2 -> (rawVal * 0.90f).coerceIn(0.36f, 0.60f)
                    3 -> (rawVal * 0.82f).coerceIn(0.28f, 0.50f)
                    else -> (rawVal * 0.72f).coerceIn(0.20f, 0.38f)
                }
                chosen.add(hsvToColor(hue, purifiedSat, purifiedVal))
            }
        }

        val base = chosen.firstOrNull() ?: fallbackSeed
        val offsets = floatArrayOf(0f, 28f, -32f, 62f, -58f, 18f)
        val sats = floatArrayOf(0.76f, 0.72f, 0.68f, 0.64f, 0.60f, 0.56f)
        val vals = floatArrayOf(0.62f, 0.50f, 0.54f, 0.36f, 0.30f, 0.22f)
        while (chosen.size < 6) {
            val i = chosen.size
            chosen.add(shiftHue(base, offsets[i], sats[i], vals[i]))
        }
        return chosen
    }

    fun buildSixColorsFromSeed(seed: Color): List<Color> {
        val offsets = floatArrayOf(0f, 24f, -30f, 54f, -52f, 16f)
        val sats = floatArrayOf(0.76f, 0.70f, 0.72f, 0.64f, 0.60f, 0.54f)
        val vals = floatArrayOf(0.62f, 0.48f, 0.54f, 0.36f, 0.28f, 0.20f)
        return List(6) { idx ->
            shiftHue(seed, offsets[idx], sats[idx], vals[idx])
        }
    }

    fun normalizeAmoledAccent(seed: Color): Color {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(seed.toArgb(), hsv)
        val sat = hsv[1].coerceIn(0.48f, 0.86f)
        val value = hsv[2].coerceIn(0.78f, 0.96f)
        return hsvToColor(hsv[0], sat, value)
    }

    fun shiftHue(seed: Color, deltaDegrees: Float, satClamp: Float, valClamp: Float): Color {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(seed.toArgb(), hsv)
        val nextHue = (hsv[0] + deltaDegrees + 360f) % 360f
        return hsvToColor(nextHue, satClamp.coerceIn(0.35f, 0.90f), valClamp.coerceIn(0.16f, 0.85f))
    }

    fun hsvToColor(h: Float, s: Float, v: Float): Color {
        val argb = android.graphics.Color.HSVToColor(floatArrayOf(h, s, v))
        return Color(argb)
    }
}
