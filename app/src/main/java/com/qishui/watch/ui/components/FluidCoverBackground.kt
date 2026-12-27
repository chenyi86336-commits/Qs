package com.qishui.watch.ui.components

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.delay

private const val WEARRIPPLE_6COLOR_AGSL = """
uniform float2 resolution;
uniform float time;
uniform float brightness;
uniform float2 touchPosition;
uniform float2 touchVelocity;
uniform float touchStrength;
uniform float2 fieldOffset;
uniform float2 blobOffset0;
uniform float2 blobOffset1;
uniform float2 blobOffset2;
uniform float2 blobOffset3;
uniform float2 blobOffset4;
uniform float2 blobOffset5;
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

half4 main(float2 fragCoord) {
    float2 uv = fragCoord / max(resolution, float2(1.0, 1.0));
    float2 centered = uv - 0.5;
    float radius = length(centered);

    float surgeForce = -transitionDirection * transitionSurge;

    float2 flow = float2(
        sin(uv.y * 4.8 + time * 0.28) * 0.05 + cos(uv.y * 2.5 - time * 0.16) * 0.03 + surgeForce * 0.22,
        cos(uv.x * 4.2 - time * 0.24) * 0.05 + sin(uv.x * 2.8 + time * 0.18) * 0.03
    );

    float2 q = uv + flow;

    float2 touchDelta = q - touchPosition;
    float touchDistanceSquared = dot(touchDelta, touchDelta);
    float touchInfluence = exp(-touchDistanceSquared * 8.0) * touchStrength;
    float touchSpeed = min(length(touchVelocity), 3.0);
    q -= touchDelta * 0.11 * touchInfluence;
    q -= touchVelocity * (0.018 + touchSpeed * 0.006) * touchInfluence;

    float2 p0 = float2(0.20 + sin(time * 0.22) * 0.30, 0.25 + cos(time * 0.17) * 0.27) + fieldOffset + blobOffset0;
    float2 p1 = float2(0.50 + cos(time * 0.18 + 1.2) * 0.32, 0.25 + sin(time * 0.23 + 1.2) * 0.28) + fieldOffset + blobOffset1;
    float2 p2 = float2(0.80 + sin(time * 0.20 + 2.4) * 0.29, 0.25 + cos(time * 0.16 + 2.4) * 0.31) + fieldOffset + blobOffset2;
    float2 p3 = float2(0.20 + cos(time * 0.24 + 3.6) * 0.31, 0.75 + sin(time * 0.19 + 3.6) * 0.27) + fieldOffset + blobOffset3;
    float2 p4 = float2(0.50 + sin(time * 0.17 + 4.8) * 0.34, 0.75 + cos(time * 0.22 + 4.8) * 0.30) + fieldOffset + blobOffset4;
    float2 p5 = float2(0.80 + cos(time * 0.21 + 5.7) * 0.28, 0.75 + sin(time * 0.18 + 5.7) * 0.29) + fieldOffset + blobOffset5;

    float2 d0 = q - p0;
    float2 d1 = q - p1;
    float2 d2 = q - p2;
    float2 d3 = q - p3;
    float2 d4 = q - p4;
    float2 d5 = q - p5;
    float w0 = exp(-dot(d0, d0) * 11.0);
    float w1 = exp(-dot(d1, d1) * 11.0);
    float w2 = exp(-dot(d2, d2) * 11.0);
    float w3 = exp(-dot(d3, d3) * 11.0);
    float w4 = exp(-dot(d4, d4) * 11.0);
    float w5 = exp(-dot(d5, d5) * 11.0);
    float totalWeight = max(w0 + w1 + w2 + w3 + w4 + w5, 0.0001);

    half3 oldFluidColor = (
        half3(oldColor0) * half(w0) + half3(oldColor1) * half(w1) + half3(oldColor2) * half(w2) +
        half3(oldColor3) * half(w3) + half3(oldColor4) * half(w4) + half3(oldColor5) * half(w5)
    ) / half(totalWeight);

    half3 newFluidColor = (
        half3(newColor0) * half(w0) + half3(newColor1) * half(w1) + half3(newColor2) * half(w2) +
        half3(newColor3) * half(w3) + half3(newColor4) * half(w4) + half3(newColor5) * half(w5)
    ) / half(totalWeight);

    float2 warp = float2(
        sin(uv.y * 5.2 + time * 0.32 + q.x * 2.1) * 0.14 + cos(uv.y * 2.8 - time * 0.21) * 0.08,
        cos(uv.x * 5.2 - time * 0.32 + q.y * 2.1) * 0.14 + sin(uv.x * 2.8 + time * 0.21) * 0.08
    );
    float2 warped = uv + warp;

    float blendFactor;
    if (transitionDirection > 0.5) {
        float waveEdge = 1.35 - transitionProgress * 1.70;
        blendFactor = smoothstep(waveEdge - 0.30, waveEdge + 0.20, warped.x);
    } else if (transitionDirection < -0.5) {
        float waveEdge = -0.35 + transitionProgress * 1.70;
        blendFactor = 1.0 - smoothstep(waveEdge - 0.20, waveEdge + 0.30, warped.x);
    } else {
        blendFactor = transitionProgress;
    }
    blendFactor = clamp(blendFactor, 0.0, 1.0);

    half3 fluidColor = mix(oldFluidColor, newFluidColor, half(blendFactor));

    float frontier = sin(blendFactor * 3.14159265);
    fluidColor = mix(fluidColor, max(oldFluidColor, newFluidColor), half(frontier * 0.25));
    fluidColor += half3(frontier * 0.045);

    half luminance = dot(fluidColor, half3(0.2126, 0.7152, 0.0722));
    fluidColor = mix(half3(luminance), fluidColor, half(1.06));
    float vignette = smoothstep(0.30, 0.78, radius);
    fluidColor *= half(brightness * mix(1.0, 0.52, vignette));
    return half4(fluidColor, 1.0);
}
"""

private fun normalizeSixColors(colors: List<Color>): List<Color> {
    if (colors.size >= 6) return colors.take(6)
    val base = colors.firstOrNull() ?: Color(0xFF283A4E)
    return List(6) { idx -> colors.getOrElse(idx) { base } }
}

@Composable
fun FluidCoverBackground(
    palette: List<Color>,
    transitionKey: String,
    transitionDirection: Float,
    isPlaying: Boolean,
    brightness: Float = 0.78f,
    modifier: Modifier = Modifier,
) {
    val sixNew = remember(palette) { normalizeSixColors(palette) }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        WearRippleAgslFluidLayer(
            newPalette = sixNew,
            transitionKey = transitionKey,
            transitionDirection = transitionDirection,
            isPlaying = isPlaying,
            brightness = brightness,
            modifier = modifier,
        )
    } else {
        FallbackRadialFluidLayer(
            palette = sixNew,
            isPlaying = isPlaying,
            brightness = brightness,
            modifier = modifier,
        )
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun WearRippleAgslFluidLayer(
    newPalette: List<Color>,
    transitionKey: String,
    transitionDirection: Float,
    isPlaying: Boolean,
    brightness: Float,
    modifier: Modifier = Modifier,
) {
    val shader = remember {
        runCatching { RuntimeShader(WEARRIPPLE_6COLOR_AGSL) }.getOrNull()
    }
    if (shader == null) {
        FallbackRadialFluidLayer(
            palette = newPalette,
            isPlaying = isPlaying,
            brightness = brightness,
            modifier = modifier,
        )
        return
    }

    var oldPalette by remember { mutableStateOf(newPalette) }
    var activePalette by remember { mutableStateOf(newPalette) }
    var activeDirection by remember { mutableFloatStateOf(0f) }
    val transitionAnim = remember { Animatable(1f) }

    LaunchedEffect(transitionKey, newPalette) {
        if (newPalette != activePalette) {
            oldPalette = activePalette
            activePalette = newPalette
            activeDirection = transitionDirection
            transitionAnim.snapTo(0f)
            transitionAnim.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 820, easing = FastOutSlowInEasing),
            )
            oldPalette = activePalette
        }
    }

    var timeSec by remember { mutableFloatStateOf(0f) }
    val lifecycleOwner = LocalLifecycleOwner.current

    // 亮屏 24fps 省电平滑流体推进，息屏自动挂起零耗电
    LaunchedEffect(lifecycleOwner, isPlaying) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                timeSec += if (isPlaying) 0.045f else 0.014f
                delay(if (isPlaying) 42L else 90L)
            }
        }
    }

    val tp = transitionAnim.value
    val surge = sin(tp * kotlin.math.PI).toFloat() * 0.35f

    Canvas(modifier = modifier.fillMaxSize()) {
        shader.setFloatUniform("resolution", size.width, size.height)
        shader.setFloatUniform("time", timeSec)
        shader.setFloatUniform("brightness", brightness)
        shader.setFloatUniform("touchPosition", 0.5f, 0.5f)
        shader.setFloatUniform("touchVelocity", 0f, 0f)
        shader.setFloatUniform("touchStrength", 0f)
        shader.setFloatUniform("fieldOffset", 0f, 0f)
        shader.setFloatUniform("blobOffset0", 0f, 0f)
        shader.setFloatUniform("blobOffset1", 0f, 0f)
        shader.setFloatUniform("blobOffset2", 0f, 0f)
        shader.setFloatUniform("blobOffset3", 0f, 0f)
        shader.setFloatUniform("blobOffset4", 0f, 0f)
        shader.setFloatUniform("blobOffset5", 0f, 0f)
        shader.setFloatUniform("transitionProgress", tp)
        shader.setFloatUniform("transitionDirection", activeDirection)
        shader.setFloatUniform("transitionSurge", surge)

        for (i in 0 until 6) {
            val oc = oldPalette[i]
            val nc = activePalette[i]
            shader.setFloatUniform("oldColor$i", oc.red, oc.green, oc.blue)
            shader.setFloatUniform("newColor$i", nc.red, nc.green, nc.blue)
        }
        drawRect(brush = ShaderBrush(shader))
    }
}

@Composable
private fun FallbackRadialFluidLayer(
    palette: List<Color>,
    isPlaying: Boolean,
    brightness: Float,
    modifier: Modifier = Modifier,
) {
    var timeSec by remember { mutableFloatStateOf(0f) }
    val lifecycleOwner = LocalLifecycleOwner.current

    LaunchedEffect(lifecycleOwner, isPlaying) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                timeSec += if (isPlaying) 0.04f else 0.012f
                delay(if (isPlaying) 50L else 120L)
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF06090D)),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val stops = floatArrayOf(0.95f, 0.82f, 0.48f, 0.12f, 0.0f)
            val blobCenters = listOf(
                Offset(size.width * (0.28f + 0.14f * sin(timeSec * 0.25f)), size.height * (0.28f + 0.12f * cos(timeSec * 0.20f))),
                Offset(size.width * (0.72f + 0.14f * cos(timeSec * 0.22f)), size.height * (0.34f + 0.14f * sin(timeSec * 0.24f))),
                Offset(size.width * (0.50f + 0.16f * sin(timeSec * 0.19f + 2f)), size.height * (0.72f + 0.12f * cos(timeSec * 0.21f + 1.5f))),
            )
            for (idx in blobCenters.indices) {
                val c = palette[idx % palette.size]
                val colors = stops.map { a -> c.copy(alpha = (a * brightness * 0.46f).coerceIn(0f, 1f)) }
                drawRect(
                    brush = Brush.radialGradient(
                        colors = colors,
                        center = blobCenters[idx],
                        radius = size.minDimension * 0.68f,
                    )
                )
            }
        }
    }
}
