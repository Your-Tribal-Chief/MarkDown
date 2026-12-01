package dev.markforge.core.designsystem.glass

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi

/**
 * The Liquid Glass lens, in AGSL (Android 13+). It runs on the already-blurred backdrop and adds
 * what makes iOS 26 glass read as glass rather than frosted plastic:
 *  - refraction: near the rounded edge, content is sampled from further inside, so it bends and
 *    magnifies like the rim of a convex lens;
 *  - dispersion: red and blue are sampled slightly apart at the rim (a faint prism fringe);
 *  - vibrancy: saturation is boosted, as Apple's materials do;
 *  - a specular rim lit from the top-left, with a weaker counter-highlight bottom-right.
 */
internal object GlassShader {
    private const val TAG = "MarkForgeGlass"

    const val AGSL = """
uniform shader content;
uniform float2 origin;
uniform float2 size;
uniform float radius;
uniform float bezel;
uniform float refraction;
uniform float dispersion;
uniform float saturation;
uniform float4 tint;
uniform float rim;

float sdRound(float2 p, float2 b, float r) {
    float2 q = abs(p) - b + float2(r, r);
    return min(max(q.x, q.y), 0.0) + length(max(q, float2(0.0, 0.0))) - r;
}

half4 main(float2 coord) {
    float2 hs = size * 0.5;
    float2 p = coord - (origin + hs);
    float r = min(radius, min(hs.x, hs.y));
    float d = sdRound(p, hs, r);
    float gx = sdRound(p + float2(1.0, 0.0), hs, r) - sdRound(p - float2(1.0, 0.0), hs, r);
    float gy = sdRound(p + float2(0.0, 1.0), hs, r) - sdRound(p - float2(0.0, 1.0), hs, r);
    float2 n = float2(gx, gy);
    float nl = length(n);
    if (nl > 0.0001) { n = n / nl; } else { n = float2(0.0, 0.0); }
    float t = clamp(1.0 + d / bezel, 0.0, 1.0);
    float curve = t * t * t;
    float2 s = coord - n * (refraction * curve);
    float2 disp = n * (dispersion * curve);
    float3 col = float3(float(content.eval(s + disp).r), float(content.eval(s).g), float(content.eval(s - disp).b));
    float l = dot(col, float3(0.2126, 0.7152, 0.0722));
    col = mix(float3(l, l, l), col, saturation);
    col = mix(col, tint.rgb, tint.a);
    float2 light = normalize(float2(-0.55, -0.85));
    float edge = pow(t, 5.0);
    float spec = edge * (0.25 + 0.75 * max(dot(n, light), 0.0)) * rim;
    float back = edge * max(dot(n, -light), 0.0) * rim * 0.4;
    col = col + float3(spec + back, spec + back, spec + back);
    return half4(half3(clamp(col, 0.0, 1.0)), 1.0);
}
"""

    @Volatile private var broken = false

    /** Blur + lens on Android 13+, blur only on 12, null below (caller draws a frosted fill). */
    fun effect(
        blurPx: Float,
        originX: Float,
        originY: Float,
        width: Float,
        height: Float,
        radiusPx: Float,
        refractionPx: Float,
        dispersionPx: Float,
        saturation: Float,
        tint: FloatArray,
        rim: Float,
    ): RenderEffect? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
        val blur = if (blurPx >= 0.5f) RenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.CLAMP) else null
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || broken) return blur
        return lens(blur, originX, originY, width, height, radiusPx, refractionPx, dispersionPx, saturation, tint, rim) ?: blur
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun lens(
        blur: RenderEffect?,
        originX: Float,
        originY: Float,
        width: Float,
        height: Float,
        radiusPx: Float,
        refractionPx: Float,
        dispersionPx: Float,
        saturation: Float,
        tint: FloatArray,
        rim: Float,
    ): RenderEffect? = try {
        val shader = RuntimeShader(AGSL)
        shader.setFloatUniform("origin", originX, originY)
        shader.setFloatUniform("size", width, height)
        shader.setFloatUniform("radius", radiusPx)
        shader.setFloatUniform("bezel", (minOf(width, height) * 0.42f).coerceIn(4f, 64f))
        shader.setFloatUniform("refraction", refractionPx)
        shader.setFloatUniform("dispersion", dispersionPx)
        shader.setFloatUniform("saturation", saturation)
        shader.setFloatUniform("tint", tint[0], tint[1], tint[2], tint[3])
        shader.setFloatUniform("rim", rim)
        val lensEffect = RenderEffect.createRuntimeShaderEffect(shader, "content")
        if (blur != null) RenderEffect.createChainEffect(lensEffect, blur) else lensEffect
    } catch (e: Exception) {
        // A GPU/driver that rejects the shader still gets blurred glass.
        broken = true
        Log.w(TAG, "Liquid Glass lens shader unavailable, using blur only: ${e.message}")
        null
    }
}
