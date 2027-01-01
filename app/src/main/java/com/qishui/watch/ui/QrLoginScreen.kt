package com.qishui.watch.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.qishui.watch.bridge.NativeBridge
import com.qishui.watch.bridge.QrPollStatus
import com.qishui.watch.ui.components.VectorRefreshIcon
import com.qishui.watch.ui.components.WearHaptics
import com.qishui.watch.ui.components.WearToastHost
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

private enum class QrUiStage { LOADING, WAITING, SCANNED, EXPIRED, FAILED }

private tailrec fun Context.findHostActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findHostActivity()
    else -> null
}

private fun encodeQrBitmapHighContrast(content: String, sizePx: Int = 320): Bitmap? {
    if (content.isBlank()) return null
    return runCatching {
        val hints = mapOf(
            EncodeHintType.CHARACTER_SET to "UTF-8",
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
            EncodeHintType.MARGIN to 1,
        )
        val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
        val pixels = IntArray(sizePx * sizePx)
        for (y in 0 until sizePx) {
            val offset = y * sizePx
            for (x in 0 until sizePx) {
                pixels[offset + x] = if (matrix.get(x, y)) android.graphics.Color.BLACK else android.graphics.Color.WHITE
            }
        }
        Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, sizePx, 0, 0, sizePx, sizePx)
        }
    }.getOrNull()
}

private fun decodeBase64QrFallback(raw: String): Bitmap? {
    if (raw.isBlank()) return null
    return runCatching {
        val pure = raw.substringAfter("base64,", raw).trim()
        val bytes = Base64.decode(pure, Base64.DEFAULT)
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    }.getOrNull()
}

@Composable
fun QrLoginScreen(
    onLoginSuccess: () -> Unit,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val scheme = MaterialTheme.colorScheme

    // 进入扫码页临时拉高屏幕亮度至最大，离开时自动恢复系统原亮度
    DisposableEffect(context) {
        val window = context.findHostActivity()?.window
        val prevBrightness = window?.attributes?.screenBrightness ?: -1f
        runCatching {
            if (window != null) {
                val lp = window.attributes
                lp.screenBrightness = 1.0f
                window.attributes = lp
            }
        }
        onDispose {
            runCatching {
                if (window != null) {
                    val lp = window.attributes
                    lp.screenBrightness = prevBrightness
                    window.attributes = lp
                }
            }
        }
    }

    var attempt by remember { mutableIntStateOf(0) }
    var stage by remember { mutableStateOf(QrUiStage.LOADING) }
    var statusTip by remember { mutableStateOf("正在获取二维码...") }
    var qrBitmap by remember { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(attempt) {
        stage = QrUiStage.LOADING
        statusTip = "正在获取登录码..."
        qrBitmap = null

        val created = withContext(Dispatchers.IO) { NativeBridge.createQr() }
        if (!created.ok || (created.scanUrl.isBlank() && created.qrImage.isBlank()) || created.token.isBlank()) {
            stage = QrUiStage.FAILED
            statusTip = created.error.ifBlank { "获取登录码失败，请检查网络" }
            WearHaptics.reject(view)
            return@LaunchedEffect
        }

        val bmp = withContext(Dispatchers.Default) {
            if (created.scanUrl.isNotBlank()) encodeQrBitmapHighContrast(created.scanUrl, 320)
            else decodeBase64QrFallback(created.qrImage)
        }
        if (bmp == null) {
            stage = QrUiStage.FAILED
            statusTip = "二维码生成异常，请重试"
            WearHaptics.reject(view)
            return@LaunchedEffect
        }

        qrBitmap = bmp
        stage = QrUiStage.WAITING
        statusTip = "汽水音乐 App 扫码"

        var notifiedScanned = false
        while (isActive) {
            delay(2000L)
            val poll = withContext(Dispatchers.IO) { NativeBridge.pollQr(created.token) }
            when (poll.status) {
                QrPollStatus.WAITING -> {
                    stage = QrUiStage.WAITING
                    statusTip = "汽水音乐 App 扫码"
                }
                QrPollStatus.SCANNED -> {
                    stage = QrUiStage.SCANNED
                    statusTip = "已扫码，请在手机确认"
                    if (!notifiedScanned) {
                        notifiedScanned = true
                        WearHaptics.tick(view)
                    }
                }
                QrPollStatus.SUCCESS -> {
                    WearHaptics.confirm(view)
                    WearToastHost.show("汽水账号登录成功")
                    onLoginSuccess()
                    return@LaunchedEffect
                }
                QrPollStatus.EXPIRED -> {
                    stage = QrUiStage.EXPIRED
                    statusTip = "二维码已过期"
                    WearHaptics.limit(view)
                    return@LaunchedEffect
                }
                QrPollStatus.FAILED -> {
                    if (poll.loggedIn) {
                        WearHaptics.confirm(view)
                        WearToastHost.show("登录成功")
                        onLoginSuccess()
                        return@LaunchedEffect
                    }
                    stage = QrUiStage.FAILED
                    statusTip = poll.error.ifBlank { poll.message.ifBlank { "登录校验失败" } }
                    WearHaptics.reject(view)
                    return@LaunchedEffect
                }
            }
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .padding(top = 20.dp, bottom = 12.dp, start = 14.dp, end = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        val qrSize = (min(maxWidth, maxHeight) * 0.64f).coerceIn(118.dp, 148.dp)

        when (stage) {
            QrUiStage.LOADING -> {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CircularProgressIndicator(modifier = Modifier.size(28.dp))
                    Text(text = statusTip, color = scheme.onSurfaceVariant, fontSize = 12.sp, textAlign = TextAlign.Center)
                }
            }

            QrUiStage.WAITING, QrUiStage.SCANNED -> {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(qrSize)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.White)
                            .clickable {
                                WearHaptics.click(view)
                                attempt += 1
                            }
                            .padding(6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        qrBitmap?.let { bmp ->
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "汽水登录二维码",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        if (stage == QrUiStage.SCANNED) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color.Black.copy(alpha = 0.72f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "已扫码\n请在手机确认",
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = statusTip,
                        color = if (stage == QrUiStage.SCANNED) scheme.primary else scheme.onSurface,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                    )
                }
            }

            QrUiStage.EXPIRED, QrUiStage.FAILED -> {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp),
                ) {
                    Text(
                        text = if (stage == QrUiStage.EXPIRED) "二维码已过期" else "获取登录码失败",
                        color = if (stage == QrUiStage.EXPIRED) scheme.primary else scheme.error,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                    )
                    if (stage == QrUiStage.FAILED && statusTip.isNotBlank()) {
                        Text(text = statusTip, color = scheme.onSurfaceVariant, fontSize = 11.sp, textAlign = TextAlign.Center, maxLines = 2)
                    }
                    Button(
                        onClick = {
                            WearHaptics.click(view)
                            attempt += 1
                        },
                    ) {
                        VectorRefreshIcon(color = scheme.onPrimary, size = 16.dp)
                        Text(text = " 刷新重试", fontSize = 12.sp)
                    }
                }
            }
        }
    }
}
