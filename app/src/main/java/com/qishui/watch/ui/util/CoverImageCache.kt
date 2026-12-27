package com.qishui.watch.ui.util

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object CoverImageCache {
    // 严格限制 2MB 缩略图缓存，保护 32 位 Wear OS 内存
    private val cache = object : LruCache<String, Bitmap>(2 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    fun getCached(url: String): Bitmap? {
        if (url.isBlank()) return null
        return cache.get(url)
    }

    suspend fun loadBitmap(rawUrl: String, maxSizePx: Int = 96): Bitmap? {
        val normalized = normalizeUrl(rawUrl)
        if (normalized.isBlank()) return null

        cache.get(normalized)?.let { return it }

        return withContext(Dispatchers.IO) {
            runCatching {
                val conn = (URL(normalized).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 6000
                    readTimeout = 8000
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", "Mozilla/5.0 (Android; WearOS)")
                }
                try {
                    if (conn.responseCode !in 200..299) return@runCatching null
                    val bytes = conn.inputStream.use { input ->
                        val out = ByteArrayOutputStream()
                        val buf = ByteArray(8192)
                        var total = 0
                        while (true) {
                            val read = input.read(buf)
                            if (read <= 0) break
                            total += read
                            // 单张封面限制不超过 1.5MB，防止异常大图撑爆内存
                            if (total > 1536 * 1024) return@runCatching null
                            out.write(buf, 0, read)
                        }
                        out.toByteArray()
                    }
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null

                    var sample = 1
                    while (bounds.outWidth / (sample * 2) >= maxSizePx &&
                        bounds.outHeight / (sample * 2) >= maxSizePx
                    ) {
                        sample *= 2
                    }

                    val decodeOpts = BitmapFactory.Options().apply {
                        inSampleSize = sample
                        inPreferredConfig = Bitmap.Config.RGB_565
                    }
                    val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
                    if (bmp != null) {
                        cache.put(normalized, bmp)
                    }
                    bmp
                } finally {
                    conn.disconnect()
                }
            }.getOrNull()
        }
    }

    private fun normalizeUrl(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        return if (trimmed.startsWith("http://")) {
            "https://" + trimmed.removePrefix("http://")
        } else {
            trimmed
        }
    }
}

@Composable
fun rememberCoverBitmap(url: String, maxSizePx: Int = 96): Bitmap? {
    var bitmap by remember(url) { mutableStateOf(CoverImageCache.getCached(url)) }
    LaunchedEffect(url) {
        if (url.isNotBlank() && bitmap == null) {
            bitmap = CoverImageCache.loadBitmap(url, maxSizePx)
        }
    }
    return bitmap
}
