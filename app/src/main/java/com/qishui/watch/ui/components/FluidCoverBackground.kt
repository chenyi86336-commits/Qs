package com.qishui.watch.ui.components

import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.RuntimeShader
import android.os.Build
import android.os.PowerManager
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

private const val LX_WEAR_LIQUID_AGSL = """
uniform float2 resolution;
uniform float time;
uniform float brightness;
uniform float transitionProgress;
uniform float transitionDirection;
uniform float transitionSurge;
uniform float3 oldColor0;
uniform float3 oldColor1;
uniform float3 oldColor2;
uniform float3 oldColor3;
uniform float3 oldColor4;
uniform float3 oldColor5;
uniform float3 newColor0;
uniform float3 newColor1;
uniform float3 newColor2;
uniform float3 newColor3;
uniform float3 newColor4;
uniform float3 newColor5;

float hash12(float2 p) {
    float3 p3 = fract(float3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

half4 main(float2 fragCoord) {
    float2 uv = fragCoord / max(resolution, float2(1.0, 1.0));
    float2 p = uv - 0.5;
    float r = length(p);

    float t = time * 0.30;
    float surge = -transitionDirection * transitionSurge * 0.20;
    float2 q = uv;
    q.x += sin(uv.y * 3.4 + t) * 0.075 + cos(uv.y * 2.0 - t * 0.65) * 0.04 + surge;
    q.y += cos(uv.x * 3.2 - t * 0.80) * 0.075 + sin(uv.x * 2.2 + t * 0.55) * 0.04;

    float3 c0 = mix(oldColor0, newColor0, transitionProgress);
    float3 c1 = mix(oldColor1, newColor1, transitionProgress);
    float3 c2 = mix(oldColor2, newColor2, transitionProgress);
    float3 c3 = mix(oldColor3, newColor3, transitionProgress);
    float3 c4 = mix(oldColor4, newColor4, transitionProgress);
    float3 c5 = mix(oldColor5, newColor5, transitionProgress);

    float2 b0 = float2(0.24 + sin(t * 0.90) * 0.22, 0.26 + cos(t * 0.72) * 0.20);
    float2 b1 = float2(0.78 + cos(t * 0.78) * 0.20, 0.24 + sin(t * 0.65) * 0.22);
    float2 b2 = float2(0.52 + sin(t * 0.60 + 1.4) * 0.24, 0.56 + cos(t * 0.85 + 0.7) * 0.22);
    float2 b3 = float2(0.22 + cos(t * 0.68 + 2.3) * 0.20, 0.78 + sin(t * 0.90) * 0.18);
    float2 b4 = float2(0.80 + sin(t * 0.74 + 3.1) * 0.18, 0.76 + cos(t * 0.60) * 0.20);
    float2 b5 = float2(0.50 + cos(t * 0.50) * 0.16, 0.16 + sin(t * 0.58) * 0.14);

    float w0 = exp(-dot(q - b0, q - b0) * 3.5);
    float w1 = exp(-dot(q - b1, q - b1) * 3.7);
    float w2 = exp(-dot(q - b2, q - b2) * 3.3);
    float w3 = exp(-dot(q - b3, q - b3) * 4.1);
    float w4 = exp(-dot(q - b4, q - b4) * 4.1);
    float w5 = exp(-dot(q - b5, q - b5) * 4.5);

    float totalW = w0 + w1 + w2 + w3 + w4 + w5 + 0.001;
    float3 blended = (c0 * w0 + c1 * w1 + c2 * w2 + c3 * w3 + c4 * w4 + c5 * w5) / totalW;

    float3 darkBase = c4 * 0.22 + float3(0.015, 0.02, 0.032);
    float energy = clamp((w0 + w1 + w2 + w5) * 0.58, 0.0, 1.0);
    float3 col = mix(darkBase, blended, 0.38 + energy * 0.58);

    float luma = dot(col, float3(0.299, 0.587, 0.114));
    col = mix(float3(luma), col, 1.18);

    float vignette = 1.0 - smoothstep(0.24, 0.74, r) * 0.48;
    col *= vignette * brightness;

    float dither = (hash12(fragCoord + fract(time) * 17.0) - 0.5) / 180.0;
    col = clamp(col + dither, 0.0, 1.0);

    return half4(half3(col), 1.0h);
}
"""

private fun normalizeSixColors(colors: List<Color>): List<Color> {
    if (colors.size >= 6) return colors.take(6)
    val fallback = colors.firstOrNull() ?: Color(0xFFB9C6FF)
    return List(6) { idx -> colors.getOrElse(idx) { fallback } }
}

/**
 * 1:1 复刻 lx-music-compose `WearFluidBackground` 的省电状态监听（息屏/省电模式暂停流体时钟）
 */
@Composable
private fun rememberPowerAllowedForFluid(): Boolean {
    val context = LocalContext.current.applicationContext
    val lowRam = remember(context) {
        runCatching { context.getSystemService(ActivityManager::class.java)?.isLowRamDevice == true }.getOrDefault(false)
    }
    if (lowRam) return false

    var allowed by remember { mutableStateOf(true) }
    DisposableEffect(context) {
        val power = context.getSystemService(PowerManager::class.java)
        fun refresh() {
            allowed = power?.let { it.isInteractive && !it.isPowerSaveMode } ?: true
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) = refresh()
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
        }
        runCatching {
            ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        }
        refresh()
        onDispose {
            runCatching { context.unregisterReceiver(receiver) }
        }
    }
    return allowed
}

/**
 * 1:1 复刻 lx-music-compose `WearPlayerBackdrop`（静态模糊专辑封面 + 88% 深黑压暗遮罩，用于关闭流体背景或二级页共享封面背景）
 */
@Composable
fun WearArtworkBackdrop(
    bitmap: Bitmap?,
    scrimAlpha: Float = 0.86f,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxSize().background(Color.Black)) {
        if (bitmap != null) {
            val blurMod = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                Modifier.blur(18.dp)
            } else {
                Modifier
            }
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().then(blurMod),
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = scrimAlpha.coerceIn(0.60f, 0.94f))),
            )
        }
    }
}

@Composable
fun FluidCoverBackground(
    palette: List<Color>,
    transitionKey: String,
    transitionDirection: Float = 1f,
    isPlaying: Boolean,
    brightness: Float = 0.82f,
    modifier: Modifier = Modifier,
) {
    val sixColors = remember(palette) { normalizeSixColors(palette) }
    val powerAllowed = rememberPowerAllowedForFluid()
    val animateActive = isPlaying && powerAllowed
    val targetBrightness = if (isPlaying) brightness else (brightness * 0.72f)
    val animatedBrightness by animateFloatAsState(
        targetValue = targetBrightness,
        animationSpec = tween(500),
        label = "fluid_brightness",
    )

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        LxWearAgslFluidLayer(
            newPalette = sixColors,
            transitionKey = transitionKey,
            transitionDirection = transitionDirection,
            animateActive = animateActive,
            brightness = animatedBrightness,
            modifier = modifier,
        )
    } else {
        FallbackRadialFluidLayer(
            palette = sixColors,
            animateActive = animateActive,
            brightness = animatedBrightness,
            modifier = modifier,
        )
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun LxWearAgslFluidLayer(
    newPalette: List<Color>,
    transitionKey: String,
    transitionDirection: Float,
    animateActive: Boolean,
    brightness: Float,
    modifier: Modifier = Modifier,
) {
    val shader = remember {
        runCatching { RuntimeShader(LX_WEAR_LIQUID_AGSL) }.getOrNull()
    }
    if (shader == null) {
        FallbackRadialFluidLayer(newPalette, animateActive, brightness, modifier)
        return
    }

    var oldColors by remember { mutableStateOf(newPalette) }
    var targetColors by remember { mutableStateOf(newPalette) }
    val transitionAnim = remember { Animatable(1f) }
    var activeDirection by remember { mutableFloatStateOf(1f) }
    var animTime by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(transitionKey, newPalette) {
        if (targetColors != newPalette) {
            oldColors = targetColors
            targetColors = newPalette
            activeDirection = if (transitionDirection == 0f) 1f else transitionDirection
            transitionAnim.snapTo(0f)
            transitionAnim.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 640, easing = FastOutSlowInEasing),
            )
            oldColors = newPalette
        }
    }

    // 1:1 复刻 WearFluidBackground 24Hz 省电帧时钟（delay 42ms 后再请求 vsync，绝不空跑 60fps 耗电）
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner, animateActive) {
        if (!animateActive) return@LaunchedEffect
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var previous = withFrameNanos { it }
            while (isActive) {
                delay(42L)
                withFrameNanos { now ->
                    val dtSec = ((now - previous).coerceIn(0L, 150_000_000L)) / 1_000_000_000f
                    animTime += dtSec * 1.15f
                    previous = now
                }
            }
        }
    }

    val tProg = transitionAnim.value
    val surge = sin(tProg * Math.PI).toFloat()

    Box(modifier = modifier.fillMaxSize().background(Color.Black)) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            shader.setFloatUniform("resolution", size.width, size.height)
            shader.setFloatUniform("time", animTime)
            shader.setFloatUniform("brightness", brightness)
            shader.setFloatUniform("transitionProgress", tProg)
            shader.setFloatUniform("transitionDirection", activeDirection)
            shader.setFloatUniform("transitionSurge", surge)

            for (i in 0 until 6) {
                val oc = oldColors[i]
                val nc = targetColors[i]
                shader.setFloatUniform("oldColor$i", oc.red, oc.green, oc.blue)
                shader.setFloatUniform("newColor$i", nc.red, nc.green, nc.blue)
            }
            drawRect(brush = ShaderBrush(shader))
        }
    }
}

@Composable
private fun FallbackRadialFluidLayer(
    palette: List<Color>,
    animateActive: Boolean,
    brightness: Float,
    modifier: Modifier = Modifier,
) {
    var phase by remember { mutableFloatStateOf(0f) }
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner, animateActive) {
        if (!animateActive) return@LaunchedEffect
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (isActive) {
                delay(42L)
                phase += 0.036f
            }
        }
    }

    Box(modifier = modifier.fillMaxSize().background(Color.Black)) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            drawRect(Color(0xFF05070C))
            val c0 = palette[0]
            val c1 = palette[1]
            val c2 = palette[2]
            val c3 = palette[3]
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(c0.copy(alpha = 0.65f * brightness), Color.Transparent),
                    center = Offset(w * (0.28f + 0.16f * sin(phase)), h * (0.28f + 0.14f * cos(phase * 0.8f))),
                    radius = w * 0.78f,
                )
            )
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(c1.copy(alpha = 0.60f * brightness), Color.Transparent),
                    center = Offset(w * (0.76f + 0.14f * cos(phase * 0.9f)), h * (0.34f + 0.16f * sin(phase * 0.7f))),
                    radius = w * 0.76f,
                )
            )
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(c2.copy(alpha = 0.54f * brightness), Color.Transparent),
                    center = Offset(w * (0.50f + 0.16f * sin(phase * 0.7f)), h * (0.74f + 0.12f * cos(phase))),
                    radius = w * 0.80f,
                )
            )
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(c3.copy(alpha = 0.42f * brightness), Color.Transparent),
                    center = Offset(w * 0.5f, h * 0.18f),
                    radius = w * 0.65f,
                )
            )
        }
    }
}
