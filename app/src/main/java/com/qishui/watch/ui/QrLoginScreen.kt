package com.qishui.watch.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.EdgeButtonSize
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.qishui.watch.bridge.NativeBridge
import com.qishui.watch.bridge.QrPollStatus
import com.qishui.watch.ui.components.QishuiLoadingRing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

@Composable
fun QrLoginScreen(
    onLoginSuccess: () -> Unit,
) {
    var refreshTrigger by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var qrBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var statusText by remember { mutableStateOf("正在获取汽水二维码...") }
    var statusIsError by remember { mutableStateOf(false) }

    LaunchedEffect(refreshTrigger) {
        loading = true
        statusIsError = false
        statusText = "正在获取汽水二维码..."
        qrBitmap = null

        val createRes = withContext(Dispatchers.IO) {
            NativeBridge.createQr()
        }

        if (!createRes.ok || createRes.token.isBlank()) {
            loading = false
            statusIsError = true
            statusText = createRes.error.ifBlank { "二维码获取失败，请重试" }
            return@LaunchedEffect
        }

        val bmp = withContext(Dispatchers.Default) {
            when {
                createRes.scanUrl.isNotBlank() -> generateQrBitmap(createRes.scanUrl, 240)
                createRes.qrImage.isNotBlank() -> decodeBase64Image(createRes.qrImage)
                else -> null
            }
        }

        if (bmp == null) {
            loading = false
            statusIsError = true
            statusText = "二维码渲染失败，请刷新"
            return@LaunchedEffect
        }

        qrBitmap = bmp
        loading = false
        statusText = "请用抖音 / 汽水扫码"

        while (isActive) {
            delay(2200L)
            val poll = withContext(Dispatchers.IO) {
                NativeBridge.pollQr(createRes.token)
            }
            if (!poll.ok) {
                statusIsError = true
                statusText = poll.error.ifBlank { "网络波动，正在重试..." }
                continue
            }

            when (poll.status) {
                QrPollStatus.WAITING -> {
                    statusIsError = false
                    statusText = "请用抖音 / 汽水扫码"
                }
                QrPollStatus.SCANNED -> {
                    statusIsError = false
                    statusText = "已扫码，请在手机确认"
                }
                QrPollStatus.SUCCESS -> {
                    statusIsError = false
                    statusText = "登录成功，正在加载歌单..."
                    onLoginSuccess()
                    return@LaunchedEffect
                }
                QrPollStatus.EXPIRED -> {
                    statusIsError = true
                    statusText = "二维码已过期，请点下方刷新"
                    return@LaunchedEffect
                }
                QrPollStatus.FAILED -> {
                    statusIsError = true
                    statusText = if (poll.verifyUrl.isNotBlank()) {
                        "触发风控验证，请刷新重试"
                    } else {
                        poll.message.ifBlank { poll.error.ifBlank { "登录失败，请刷新重试" } }
                    }
                    return@LaunchedEffect
                }
            }
        }
    }

    ScreenScaffold {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = 26.dp, bottom = 52.dp, start = 18.dp, end = 18.dp),
                contentAlignment = Alignment.Center,
            ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = "汽水扫码登录",
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )

                Spacer(modifier = Modifier.height(6.dp))

                // 严格控制在圆屏宽度 54% 以内居中，480x480 圆屏四角零裁切
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.54f)
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (qrBitmap != null) Color.White else MaterialTheme.colorScheme.surfaceContainer)
                        .padding(6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    val bmp = qrBitmap
                    if (loading) {
                        QishuiLoadingRing(size = 28.dp)
                    } else if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "汽水登录二维码",
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Text(
                            text = "!",
                            color = MaterialTheme.colorScheme.error,
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = statusText,
                    color = if (statusIsError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 11.sp,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            }
            }

            EdgeButton(
                onClick = { refreshTrigger += 1 },
                buttonSize = EdgeButtonSize.Small,
                modifier = Modifier.align(Alignment.BottomCenter),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
            ) {
                Text(
                    text = "刷新二维码",
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

private fun generateQrBitmap(content: String, sizePx: Int): Bitmap? {
    return runCatching {
        val hints = mapOf(
            EncodeHintType.CHARACTER_SET to "UTF-8",
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
            EncodeHintType.MARGIN to 1,
        )
        val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
        val pixels = IntArray(sizePx * sizePx)
        for (y in 0 until sizePx) {
            val rowOffset = y * sizePx
            for (x in 0 until sizePx) {
                pixels[rowOffset + x] = if (matrix.get(x, y)) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
            }
        }
        Bitmap.createBitmap(pixels, sizePx, sizePx, Bitmap.Config.RGB_565)
    }.getOrNull()
}

private fun decodeBase64Image(raw: String): Bitmap? {
    return runCatching {
        val clean = raw.substringAfter("base64,", raw).trim()
        val bytes = Base64.decode(clean, Base64.DEFAULT)
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    }.getOrNull()
}
