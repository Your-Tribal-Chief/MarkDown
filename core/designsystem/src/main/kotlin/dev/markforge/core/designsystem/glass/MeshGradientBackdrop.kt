package dev.markforge.core.designsystem.glass

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import dev.markforge.core.designsystem.theme.LocalGlassConfig
import dev.markforge.core.designsystem.theme.LocalIsDark
import dev.markforge.core.designsystem.theme.Palette
import dev.markforge.core.designsystem.theme.toColor
import dev.markforge.core.model.Backdrop
import dev.markforge.core.model.UiStyle
import kotlin.math.cos
import kotlin.math.sin

/**
 * Slow-drifting radial glows behind the glass layers. Without colour behind it,
 * frosted glass just looks grey, so this is what makes the blur visible.
 */
@Composable
fun MeshGradientBackdrop(modifier: Modifier = Modifier) {
    val config = LocalGlassConfig.current
    val dark = LocalIsDark.current
    val base = MaterialTheme.colorScheme.background
    if (config.uiStyle != UiStyle.LIQUID_GLASS || config.backdrop == Backdrop.SOLID) {
        Box(modifier.fillMaxSize().background(base))
        return
    }
    val phase = if (config.backdrop == Backdrop.MESH_ANIMATED) {
        val t = rememberInfiniteTransition(label = "mesh")
        val p by t.animateFloat(
            initialValue = 0f,
            targetValue = (2 * Math.PI).toFloat(),
            animationSpec = infiniteRepeatable(tween(28_000, easing = LinearEasing), RepeatMode.Restart),
            label = "meshPhase",
        )
        p
    } else 0.6f

    val glows = Palette.meshColors(dark).map { it.toColor() }
    val tint = config.tint.toColor()
    val glowAlpha = if (dark) 0.85f else 0.75f

    Canvas(modifier.fillMaxSize().background(base)) {
        val w = size.width
        val h = size.height
        val r = maxOf(w, h) * 0.62f
        val anchors = listOf(
            Offset(0.15f, 0.12f), Offset(0.88f, 0.22f), Offset(0.78f, 0.82f), Offset(0.12f, 0.70f),
        )
        anchors.forEachIndexed { i, a ->
            val drift = 0.06f
            val cx = (a.x + drift * cos(phase + i * 1.7f)) * w
            val cy = (a.y + drift * sin(phase * 0.8f + i * 2.3f)) * h
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(glows[i].copy(alpha = glowAlpha), Color.Transparent),
                    center = Offset(cx, cy),
                    radius = r,
                ),
                radius = r,
                center = Offset(cx, cy),
            )
        }
        // The user's tint as a soft wash so the picker visibly changes the scene.
        drawRect(
            brush = Brush.verticalGradient(
                listOf(tint.copy(alpha = config.tintStrength * 0.8f), Color.Transparent),
            ),
        )
    }
}
