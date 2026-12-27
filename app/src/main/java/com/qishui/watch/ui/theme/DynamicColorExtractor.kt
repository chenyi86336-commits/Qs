package com.qishui.watch.ui.theme

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.ContextCompat

object DynamicColorExtractor {

    /**
     * 读取 Android 12+ (Wear OS 4/5/6 / One UI Watch) 系统动态主题色。
     * 低版本或不可用时返回 null，自动回落至默认薄荷色。
     */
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

    /**
     * 极轻量纯 Kotlin 封面动态取色引擎（< 1ms，零额外库依赖）：
     * 在缩略图上按 HSV 饱和度与亮度加权统计色相直方图，自动避开纯黑/纯白/脏灰，
     * 提取出最适合 AMOLED 圆表的鲜明高对比度主色。
     */
    fun extractSeedFromBitmap(bitmap: Bitmap): Color {
        val stepX = (bitmap.width / 24).coerceAtLeast(1)
        val stepY = (bitmap.height / 24).coerceAtLeast(1)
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
                    if (s >= 0.20f && v >= 0.18f && v <= 0.96f) {
                        val bucket = ((hsv[0] / 10f).toInt()).coerceIn(0, 35)
                        val weight = s * s * (0.4f + 0.6f * v)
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

        var bestIdx = -1
        var bestScore = 0f
        for (i in 0 until 36) {
            if (buckets[i] > bestScore) {
                bestScore = buckets[i]
                bestIdx = i
            }
        }

        if (bestIdx < 0 || weightSum[bestIdx] <= 0f) {
            return Color(0xFF47FFB8)
        }

        val hue = bestIdx * 10f + 5f
        val avgSat = (satSum[bestIdx] / weightSum[bestIdx]).coerceIn(0.48f, 0.85f)
        val avgVal = (valSum[bestIdx] / weightSum[bestIdx]).coerceIn(0.78f, 0.96f)
        return hsvToColor(hue, avgSat, avgVal)
    }

    /**
     * 将任意种子色标准化为 AMOLED 纯黑屏可读的高亮主色。
     */
    fun normalizeAmoledAccent(seed: Color): Color {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(seed.toArgb(), hsv)
        val sat = if (hsv[1] < 0.25f) 0.45f else hsv[1].coerceIn(0.45f, 0.85f)
        val value = hsv[2].coerceIn(0.80f, 0.96f)
        return hsvToColor(hsv[0], sat, value)
    }

    fun shiftHue(seed: Color, deltaDegrees: Float, satClamp: Float, valClamp: Float): Color {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(seed.toArgb(), hsv)
        val newHue = ((hsv[0] + deltaDegrees) % 360f + 360f) % 360f
        val newSat = (hsv[1] * satClamp).coerceIn(0.18f, 0.88f)
        return hsvToColor(newHue, newSat, valClamp.coerceIn(0.06f, 0.98f))
    }

    fun hsvToColor(h: Float, s: Float, v: Float): Color {
        val argb = android.graphics.Color.HSVToColor(floatArrayOf(h, s, v))
        return Color(argb)
    }
}
