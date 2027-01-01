package com.qishui.watch.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.text.style.TextOverflow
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
import com.qishui.watch.lx.LxImportServer
import com.qishui.watch.ui.components.WatchSwipeDismissContainer
import com.qishui.watch.ui.components.WearHaptics
import com.qishui.watch.ui.components.WearToastHost
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private tailrec fun Context.findActivityForQr(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivityForQr()
    else -> null
}

private fun buildPushQrBitmap(content: String, sizePx: Int = 320): Bitmap? {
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
            val row = y * sizePx
            for (x in 0 until sizePx) {
                pixels[row + x] = if (matrix.get(x, y)) android.graphics.Color.BLACK else android.graphics.Color.WHITE
            }
        }
        Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, sizePx, 0, 0, sizePx, sizePx)
        }
    }.getOrNull()
}

@Composable
fun LxImportQrScreen(
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val scheme = MaterialTheme.colorScheme
    val serverState by LxImportServer.state.collectAsState()
    var qrBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var startTimedOut by remember { mutableStateOf(false) }
    var restartTick by remember { mutableIntStateOf(0) }

    // 临时拉高亮度便于手机扫描，退出恢复原亮度
    DisposableEffect(context) {
        val window = context.findActivityForQr()?.window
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

    DisposableEffect(restartTick) {
        LxImportServer.start()
        onDispose { LxImportServer.stop() }
    }

    LaunchedEffect(serverState.url, restartTick) {
        startTimedOut = false
        if (serverState.url.isNotBlank()) {
            qrBitmap = withContext(Dispatchers.Default) { buildPushQrBitmap(serverState.url, 320) }
        } else {
            qrBitmap = null
            delay(3500L)
            if (serverState.url.isBlank()) startTimedOut = true
        }
    }

    LaunchedEffect(serverState.importCount) {
        if (serverState.importCount > 0) {
            WearHaptics.confirm(view)
            WearToastHost.show("已收到第 ${serverState.importCount} 个音源")
        }
    }

    WatchSwipeDismissContainer(edgeOnly = false, onDismiss = onBack) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .padding(top = 20.dp, bottom = 12.dp, start = 14.dp, end = 14.dp),
            contentAlignment = Alignment.Center,
        ) {
            val qrSize = (min(maxWidth, maxHeight) * 0.60f).coerceIn(114.dp, 140.dp)

            if (qrBitmap != null) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Box(
                        modifier = Modifier
                            .size(qrSize)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.White)
                            .padding(6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Image(
                            bitmap = qrBitmap!!.asImageBitmap(),
                            contentDescription = "手机扫码推送音源",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    Spacer(modifier = Modifier.height(5.dp))
                    Text(
                        text = if (serverState.importCount > 0) "已收到 ${serverState.importCount} 个音源" else "同 Wi-Fi 下手机扫码传源",
                        color = if (serverState.importCount > 0) scheme.primary else scheme.onSurface,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = serverState.url.removePrefix("http://"),
                        color = scheme.onSurfaceVariant,
                        fontSize = 9.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            } else if (startTimedOut) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(text = "未获取局域网地址", color = scheme.error, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Text(text = "请先让手表连上与手机相同的 Wi-Fi", color = scheme.onSurfaceVariant, fontSize = 11.sp, textAlign = TextAlign.Center)
                    Button(
                        onClick = {
                            WearHaptics.click(view)
                            LxImportServer.stop()
                            restartTick += 1
                        },
                    ) { Text(text = "重试", fontSize = 12.sp) }
                }
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CircularProgressIndicator(modifier = Modifier.size(26.dp))
                    Text(text = "正在启动扫码传源服务...", color = scheme.onSurfaceVariant, fontSize = 11.5.sp)
                }
            }
        }
    }
}
