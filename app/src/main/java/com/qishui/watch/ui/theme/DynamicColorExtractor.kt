package com.qishui.watch.ui.theme

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.ContextCompat
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

object DynamicColorExtractor {
    private val paletteCache = object : LinkedHashMap<String, Pair<Color, List<Color>>>(48, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<Color, List<Color>>>?): Boolean = size > 48
    }

    @Synchronized
    fun getCachedPalette(cacheKey: String): Pair<Color, List<Color>>? =
        if (cacheKey.isBlank()) null else paletteCache[cacheKey]

    @Synchronized
    fun putCachedPalette(cacheKey: String, seed: Color, palette: List<Color>) {
        if (cacheKey.isBlank()) return
        paletteCache[cacheKey] = seed to palette
    }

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
        val palette = extractSixColorPalette(bitmap, Color(0xFF9FB8FF))
        return normalizeAmoledAccent(palette.first())
    }

    fun extractSixColorPalette(bitmap: Bitmap?, fallbackSeed: Color): List<Color> {
        if (bitmap == null || bitmap.width <= 0 || bitmap.height <= 0) {
            return buildSixColorsFromSeed(fallbackSeed)
        }
        val marginX = (bitmap.width * 0.10f).toInt()
        val marginY = (bitmap.height * 0.10f).toInt()
        val xStart = marginX.coerceIn(0, (bitmap.width - 1).coerceAtLeast(0))
        val yStart = marginY.coerceIn(0, (bitmap.height - 1).coerceAtLeast(0))
        val xEnd = (bitmap.width - marginX).coerceAtLeast(xStart + 1)
        val yEnd = (bitmap.height - marginY).coerceAtLeast(yStart + 1)
        val stepX = ((xEnd - xStart) / 24).coerceAtLeast(1)
        val stepY = ((yEnd - yStart) / 24).coerceAtLeast(1)

        val buckets = FloatArray(36)
        val hueSin = FloatArray(36)
        val hueCos = FloatArray(36)
        val satSum = FloatArray(36)
        val valSum = FloatArray(36)
        val weightSum = FloatArray(36)
        val hsv = FloatArray(3)

        var y = yStart
        while (y < yEnd) {
            var x = xStart
            while (x < xEnd) {
                val pixel = bitmap.getPixel(x, y)
                val alpha = (pixel ushr 24) and 0xFF
                if (alpha >= 180) {
                    android.graphics.Color.colorToHSV(pixel, hsv)
                    val h = hsv[0]
                    val s = hsv[1]
                    val v = hsv[2]
                    if (s >= 0.18f && v >= 0.16f && v <= 0.96f) {
                        val midtone = (1.0f - abs(v - 0.58f) * 0.85f).coerceAtLeast(0.25f)
                        val chromaBoost = s * s * 2.4f + s * 0.35f
                        val mudPenalty = if (h in 20f..48f && s < 0.48f && v < 0.52f) 0.28f else 1.0f
                        val bucket = ((h / 10f).toInt()).coerceIn(0, 35)
                        val weight = chromaBoost * midtone * mudPenalty
                        val rad = Math.toRadians(h.toDouble())
                        buckets[bucket] += weight
                        hueSin[bucket] += (sin(rad) * weight).toFloat()
                        hueCos[bucket] += (cos(rad) * weight).toFloat()
                        satSum[bucket] += s * weight
                        valSum[bucket] += v * weight
                        weightSum[bucket] += weight
                    }
                }
                x += stepX
            }
            y += stepY
        }

        val ranked = (0 until 36).filter { weightSum[it] > 0f }.sortedByDescending { buckets[it] }
        if (ranked.isEmpty()) return buildSixColorsFromSeed(fallbackSeed)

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
                val meanRad = atan2(hueSin[idx].toDouble(), hueCos[idx].toDouble())
                val hue = ((Math.toDegrees(meanRad) + 360.0) % 360.0).toFloat()
                val rawSat = satSum[idx] / weightSum[idx]
                val rawVal = valSum[idx] / weightSum[idx]
                val richSat = (rawSat * 1.12f).coerceIn(0.42f, 0.80f)
                val richVal = when (chosen.size) {
                    0 -> (rawVal * 1.06f).coerceIn(0.48f, 0.72f)
                    1 -> (rawVal * 0.96f).coerceIn(0.40f, 0.62f)
                    2 -> (rawVal * 0.86f).coerceIn(0.32f, 0.52f)
                    3 -> (rawVal * 0.76f).coerceIn(0.24f, 0.42f)
                    else -> (rawVal * 0.64f).coerceIn(0.18f, 0.32f)
                }
                chosen.add(hsvToColor(hue, richSat, richVal))
            }
        }

        val base = chosen.firstOrNull() ?: fallbackSeed
        val offsets = floatArrayOf(0f, 28f, -30f, 56f, -54f, 16f)
        val sats = floatArrayOf(0.68f, 0.62f, 0.60f, 0.52f, 0.46f, 0.40f)
        val vals = floatArrayOf(0.58f, 0.48f, 0.50f, 0.34f, 0.26f, 0.20f)
        while (chosen.size < 6) {
            val i = chosen.size
            chosen.add(shiftHue(base, offsets[i], sats[i], vals[i]))
        }
        return chosen
    }

    fun buildSixColorsFromSeed(seed: Color): List<Color> {
        val offsets = floatArrayOf(0f, 24f, -28f, 52f, -48f, 14f)
        val sats = floatArrayOf(0.60f, 0.54f, 0.52f, 0.44f, 0.38f, 0.32f)
        val vals = floatArrayOf(0.54f, 0.44f, 0.46f, 0.30f, 0.22f, 0.16f)
        return List(6) { idx -> shiftHue(seed, offsets[idx], sats[idx], vals[idx]) }
    }

    fun normalizeAmoledAccent(seed: Color): Color {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(seed.toArgb(), hsv)
        val sat = (hsv[1] * 0.92f).coerceIn(0.34f, 0.66f)
        val value = hsv[2].coerceIn(0.84f, 0.95f)
        return hsvToColor(hsv[0], sat, value)
    }

    fun shiftHue(seed: Color, deltaDegrees: Float, satClamp: Float, valClamp: Float): Color {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(seed.toArgb(), hsv)
        val nextHue = (hsv[0] + deltaDegrees + 360f) % 360f
        return hsvToColor(nextHue, satClamp.coerceIn(0.14f, 0.78f), valClamp.coerceIn(0.10f, 0.95f))
    }

    fun hsvToColor(h: Float, s: Float, v: Float): Color =
        Color(android.graphics.Color.HSVToColor(floatArrayOf(h, s, v)))
}
