package com.qishui.watch.ui.theme

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.ContextCompat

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

    /**
     * 为 WearRipple 6 色液态域名扭曲 AGSL 着色器提取 6 色流体调色板：
     * 在缩略图上采样 6 个代表性色相簇，自动压暗并保留高级灰蓝色调氛围，不足 6 色时按色相偏移补齐。
     */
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
                    val s = hsv[1]
                    val v = hsv[2]
                    if (s >= 0.14f && v >= 0.14f && v <= 0.96f) {
                        val bucket = ((hsv[0] / 10f).toInt()).coerceIn(0, 35)
                        val weight = (0.15f + s * s) * (0.35f + 0.65f * v)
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
                val diff = kotlin.math.abs(prev - idx)
                kotlin.math.min(diff, 36 - diff) < 3
            }
            if (!tooClose || chosen.size < 2) {
                usedBuckets.add(idx)
                val hue = idx * 10f + 5f
                val avgSat = (satSum[idx] / weightSum[idx]).coerceIn(0.28f, 0.78f)
                val avgVal = (valSum[idx] / weightSum[idx]).coerceIn(0.26f, 0.62f)
                chosen.add(hsvToColor(hue, avgSat, avgVal))
            }
        }

        val base = chosen.firstOrNull() ?: fallbackSeed
        val offsets = floatArrayOf(0f, 24f, -26f, 48f, -44f, 14f)
        val vals = floatArrayOf(0.46f, 0.34f, 0.40f, 0.28f, 0.32f, 0.22f)
        while (chosen.size < 6) {
            val i = chosen.size
            chosen.add(shiftHue(base, offsets[i], 0.72f, vals[i]))
        }
        return chosen
    }

    fun buildSixColorsFromSeed(seed: Color): List<Color> {
        return listOf(
            shiftHue(seed, 0f, 0.78f, 0.46f),
            shiftHue(seed, 28f, 0.68f, 0.36f),
            shiftHue(seed, -24f, 0.72f, 0.42f),
            shiftHue(seed, 54f, 0.56f, 0.28f),
            shiftHue(seed, -48f, 0.60f, 0.32f),
            shiftHue(seed, 12f, 0.45f, 0.20f),
        )
    }

    fun normalizeAmoledAccent(seed: Color): Color {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(seed.toArgb(), hsv)
        val sat = if (hsv[1] < 0.25f) 0.42f else hsv[1].coerceIn(0.42f, 0.82f)
        val value = hsv[2].coerceIn(0.80f, 0.96f)
        return hsvToColor(hsv[0], sat, value)
    }

    fun shiftHue(seed: Color, deltaDegrees: Float, satClamp: Float, valClamp: Float): Color {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(seed.toArgb(), hsv)
        val newHue = ((hsv[0] + deltaDegrees) % 360f + 360f) % 360f
        val newSat = (hsv[1] * satClamp).coerceIn(0.16f, 0.86f)
        return hsvToColor(newHue, newSat, valClamp.coerceIn(0.06f, 0.98f))
    }

    fun hsvToColor(h: Float, s: Float, v: Float): Color {
        val argb = android.graphics.Color.HSVToColor(floatArrayOf(h, s, v))
        return Color(argb)
    }
}
