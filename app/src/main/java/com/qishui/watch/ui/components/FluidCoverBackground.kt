package com.qishui.watch.ui.components

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import kotlinx.coroutines.delay

private const val FLUID_AGSL_SHADER = """
uniform float2 iResolution;
uniform float iTime;
uniform float4 uColor1;
uniform float4 uColor2;
uniform float4 uColor3;

half4 main(float2 fragCoord) {
    float2 uv = fragCoord / max(iResolution, float2(1.0, 1.0));
    float2 p = uv * 2.0 - 1.0;

    float t = iTime * 0.42;
    float2 c1 = float2(sin(t * 0.9) * 0.42, cos(t * 0.7) * 0.36);
    float2 c2 = float2(cos(t * 0.65) * 0.46, sin(t * 0.85) * 0.42);
    float2 c3 = float2(sin(t * 0.5 + 1.8) * 0.35, cos(t * 0.55 + 2.4) * 0.38);

    float w1 = exp(-dot(p - c1, p - c1) * 2.2);
    float w2 = exp(-dot(p - c2, p - c2) * 2.5);
    float w3 = exp(-dot(p - c3, p - c3) * 2.8);

    float3 col = float3(0.015, 0.02, 0.025);
    col += uColor1.rgb * (w1 * 0.48);
    col += uColor2.rgb * (w2 * 0.36);
    col += uColor3.rgb * (w3 * 0.28);

    float r = length(p);
    float vignette = smoothstep(1.15, 0.20, r);
    col *= (0.26 + 0.74 * vignette);

    return half4(half3(col), 1.0);
}
"""

@Composable
fun FluidCoverBackground(
    primary: Color,
    secondary: Color,
    tertiary: Color,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        AgslFluidLayer(
            primary = primary,
            secondary = secondary,
            tertiary = tertiary,
            isPlaying = isPlaying,
            modifier = modifier,
        )
    } else {
        FallbackRadialFluidLayer(
            primary = primary,
            secondary = secondary,
            modifier = modifier,
        )
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun AgslFluidLayer(
    primary: Color,
    secondary: Color,
    tertiary: Color,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
) {
    val shader = remember {
        runCatching { RuntimeShader(FLUID_AGSL_SHADER) }.getOrNull()
    }
    if (shader == null) {
        FallbackRadialFluidLayer(primary = primary, secondary = secondary, modifier = modifier)
        return
    }

    var timeSec by remember { mutableFloatStateOf(0f) }
    val lifecycleOwner = LocalLifecycleOwner.current

    LaunchedEffect(lifecycleOwner, isPlaying) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                timeSec += if (isPlaying) 0.042f else 0.014f
                delay(if (isPlaying) 42L else 90L)
            }
        }
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        shader.setFloatUniform("iResolution", size.width, size.height)
        shader.setFloatUniform("iTime", timeSec)
        shader.setFloatUniform("uColor1", primary.red, primary.green, primary.blue, 1f)
        shader.setFloatUniform("uColor2", secondary.red, secondary.green, secondary.blue, 1f)
        shader.setFloatUniform("uColor3", tertiary.red, tertiary.green, tertiary.blue, 1f)
        drawRect(brush = ShaderBrush(shader))
    }
}

@Composable
private fun FallbackRadialFluidLayer(
    primary: Color,
    secondary: Color,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(primary.copy(alpha = 0.36f), Color.Transparent),
                    center = Offset(size.width * 0.35f, size.height * 0.32f),
                    radius = size.minDimension * 0.65f,
                )
            )
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(secondary.copy(alpha = 0.25f), Color.Transparent),
                    center = Offset(size.width * 0.72f, size.height * 0.68f),
                    radius = size.minDimension * 0.58f,
                )
            )
        }
    }
}
