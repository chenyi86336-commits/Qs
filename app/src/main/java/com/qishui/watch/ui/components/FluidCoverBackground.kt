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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

// 自研 AGSL 流体背景：6 色团克制漂移 + 切歌方向波浪前沿（带微折射光泽）+ 边缘暗角压边
private const val QS_DIRECTIONAL_FLUID_AGSL = """
uniform float2 resolution;
uniform float time;
uniform float brightness;
uniform float transitionProgress;
uniform float transitionDirection;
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
    // 克制缓慢漂移（约 0.19 量级）
    float t = time * 0.19;

    // 方向感波浪前沿：下一首(dir>=0)从右向左扫过，上一首(dir<0)从左向右扫过
    float dir = transitionDirection >= 0.0 ? 1.0 : -1.0;
    float axis = dir > 0.0 ? (1.0 - uv.x) : uv.x;
    float waveWarp = sin(uv.y * 5.2 + t * 1.4) * 0.055;
    float frontPos = mix(-0.22, 1.22, transitionProgress);
    float signedDist = axis + waveWarp - frontPos;
    float localBlend = 1.0 - smoothstep(-0.18, 0.18, signedDist);

    // 前沿微折射光泽（仅在切歌过渡中出现，结束后归零）
    float activeMask = sin(clamp(transitionProgress, 0.0, 1.0) * 3.1415926);
    float sheen = exp(-signedDist * signedDist * 42.0) * activeMask * 0.18;

    float2 q = uv;
    q.x += sin(uv.y * 2.8 + t) * 0.05 + cos(uv.y * 1.7 - t * 0.55) * 0.028 - dir * sheen * 0.08;
    q.y += cos(uv.x * 2.6 - t * 0.65) * 0.05 + sin(uv.x * 1.9 + t * 0.48) * 0.028;

    float3 c0 = mix(oldColor0, newColor0, localBlend);
    float3 c1 = mix(oldColor1, newColor1, localBlend);
    float3 c2 = mix(oldColor2, newColor2, localBlend);
    float3 c3 = mix(oldColor3, newColor3, localBlend);
    float3 c4 = mix(oldColor4, newColor4, localBlend);
    float3 c5 = mix(oldColor5, newColor5, localBlend);

    float2 b0 = float2(0.32 + sin(t * 0.78) * 0.16, 0.24 + cos(t * 0.62) * 0.14);
    float2 b1 = float2(0.68 + cos(t * 0.70) * 0.14, 0.30 + sin(t * 0.58) * 0.16);
    float2 b2 = float2(0.50 + sin(t * 0.52 + 1.4) * 0.18, 0.52 + cos(t * 0.72 + 0.7) * 0.16);
    float2 b3 = float2(0.28 + cos(t * 0.60 + 2.3) * 0.14, 0.74 + sin(t * 0.76) * 0.12);
    float2 b4 = float2(0.72 + sin(t * 0.66 + 3.1) * 0.12, 0.72 + cos(t * 0.52) * 0.14);
    float2 b5 = float2(0.50 + cos(t * 0.44) * 0.12, 0.18 + sin(t * 0.50) * 0.10);

    float w0 = exp(-dot(q - b0, q - b0) * 3.8);
    float w1 = exp(-dot(q - b1, q - b1) * 4.0);
    float w2 = exp(-dot(q - b2, q - b2) * 3.6);
    float w3 = exp(-dot(q - b3, q - b3) * 4.4);
    float w4 = exp(-dot(q - b4, q - b4) * 4.4);
    float w5 = exp(-dot(q - b5, q - b5) * 4.8);
    float totalW = w0 + w1 + w2 + w3 + w4 + w5 + 0.001;

    float3 blended = (c0 * w0 + c1 * w1 + c2 * w2 + c3 * w3 + c4 * w4 + c5 * w5) / totalW;
    float3 obsidianBase = float3(0.022, 0.026, 0.036);
    float energy = clamp((w0 + w1 + w2 + w5) * 0.48, 0.0, 1.0);
    float3 col = mix(obsidianBase, blended, 0.30 + energy * 0.48);
    col += blended * sheen;

    // 边缘暗角压边（压到约一半亮度，与圆形表盘黑边自然融合）
    float vignette = 1.0 - smoothstep(0.20, 0.56, r) * 0.54;
    col *= vignette * brightness;

    float dither = (hash12(fragCoord + fract(time) * 13.0) - 0.5) / 220.0;
    col = clamp(col + dither, 0.0, 1.0);
    return half4(half3(col), 1.0h);
}
"""

private fun normalizeSixColors(colors: List<Color>): List<Color> {
    if (colors.size >= 6) return colors.take(6)
    val fallback = colors.firstOrNull() ?: Color(0xFF9FB8FF)
    return List(6) { idx -> colors.getOrElse(idx) { fallback } }
}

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
        runCatching { ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED) }
        refresh()
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }
    return allowed
}

@Composable
fun WearArtworkBackdrop(
    bitmap: Bitmap?,
    scrimAlpha: Float = 0.84f,
    modifier: Modifier = Modifier,
) {
    val softImageBitmap = remember(bitmap) {
        bitmap?.let { src ->
            runCatching { Bitmap.createScaledBitmap(src, 32, 32, true).asImageBitmap() }.getOrNull() ?: src.asImageBitmap()
        }
    }
    Box(modifier = modifier.fillMaxSize().background(Color.Black)) {
        if (softImageBitmap != null) {
            Image(
                bitmap = softImageBitmap,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                filterQuality = FilterQuality.High,
                modifier = Modifier.fillMaxSize(),
            )
            Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = scrimAlpha.coerceIn(0.66f, 0.94f))))
        }
    }
}

@Composable
fun FluidCoverBackground(
    palette: List<Color>,
    transitionKey: String,
    transitionDirection: Float = 1f,
    isPlaying: Boolean,
    brightness: Float = 0.65f,
    modifier: Modifier = Modifier,
) {
    val sixColors = remember(palette) { normalizeSixColors(palette) }
    val powerAllowed = rememberPowerAllowedForFluid()
    val animateActive = isPlaying && powerAllowed
    val targetBrightness = if (isPlaying) brightness else (brightness * 0.80f)
    val animatedBrightness by animateFloatAsState(
        targetValue = targetBrightness,
        animationSpec = tween(420),
        label = "fluid_brightness",
    )

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        QsAgslFluidLayer(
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
private fun QsAgslFluidLayer(
    newPalette: List<Color>,
    transitionKey: String,
    transitionDirection: Float,
    animateActive: Boolean,
    brightness: Float,
    modifier: Modifier = Modifier,
) {
    val shader = remember { runCatching { RuntimeShader(QS_DIRECTIONAL_FLUID_AGSL) }.getOrNull() }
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
            activeDirection = if (transitionDirection < 0f) -1f else 1f
            transitionAnim.snapTo(0f)
            transitionAnim.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = MotionTokens.TRACK_BG_TRANSITION_MS, easing = MotionTokens.StandardDecel),
            )
            oldColors = newPalette
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner, animateActive) {
        if (!animateActive) return@LaunchedEffect
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var previous = withFrameNanos { it }
            while (isActive) {
                delay(50L)
                withFrameNanos { now ->
                    val dtSec = ((now - previous).coerceIn(0L, 160_000_000L)) / 1_000_000_000f
                    animTime += dtSec
                    previous = now
                }
            }
        }
    }

    val tProg = transitionAnim.value
    Box(modifier = modifier.fillMaxSize().background(Color.Black)) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            shader.setFloatUniform("resolution", size.width, size.height)
            shader.setFloatUniform("time", animTime)
            shader.setFloatUniform("brightness", brightness)
            shader.setFloatUniform("transitionProgress", tProg)
            shader.setFloatUniform("transitionDirection", activeDirection)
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
                delay(60L)
                phase += 0.024f
            }
        }
    }
    Box(modifier = modifier.fillMaxSize().background(Color.Black)) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width; val h = size.height
            drawRect(Color(0xFF04060A))
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(palette[0].copy(alpha = 0.48f * brightness), Color.Transparent),
                    center = Offset(w * (0.45f + 0.10f * sin(phase)), h * (0.36f + 0.08f * cos(phase * 0.8f))),
                    radius = w * 0.60f,
                )
            )
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(palette[1].copy(alpha = 0.36f * brightness), Color.Transparent),
                    center = Offset(w * (0.58f + 0.10f * cos(phase * 0.9f)), h * (0.58f + 0.08f * sin(phase * 0.7f))),
                    radius = w * 0.56f,
                )
            )
        }
    }
}
