package dev.markforge.core.designsystem.glass

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import dev.markforge.core.designsystem.theme.LocalGlassConfig
import dev.markforge.core.designsystem.theme.LocalHazeState
import dev.markforge.core.designsystem.theme.LocalIsDark
import dev.markforge.core.designsystem.theme.blurSupported
import dev.markforge.core.designsystem.theme.toColor

/**
 * The core glass material.
 *
 * @param liveBlur blur what's behind this surface. Only chrome that floats over
 *   scrolling content (top bar, nav bar, sheets) should set this; cards inside
 *   the content use translucency over the mesh instead.
 */
@Composable
fun LiquidGlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(24.dp),
    liveBlur: Boolean = false,
    content: @Composable BoxScope.() -> Unit,
) {
    val config = LocalGlassConfig.current
    val dark = LocalIsDark.current
    val haze = LocalHazeState.current
    val canBlur = liveBlur && haze != null && blurSupported && config.usesBlur
    val paint = GlassMath.paint(config, dark, blurAvailable = canBlur)
    val surfaceBase = MaterialTheme.colorScheme.surface
    val glassBase = if (dark) Color(0xFF1A2033) else Color.White
    val tint = config.tint.toColor()

    var m = modifier.clip(shape)
    m = if (paint.opaque) {
        m.background(surfaceBase.copy(alpha = 1f))
    } else if (canBlur) {
        m.hazeEffect(
            state = haze!!,
            style = HazeStyle(
                backgroundColor = surfaceBase,
                tints = listOf(
                    HazeTint(glassBase.copy(alpha = paint.fillAlpha)),
                    HazeTint(tint.copy(alpha = paint.tintAlpha)),
                ),
                blurRadius = paint.blurDp.dp,
                noiseFactor = 0.08f,
            ),
        )
    } else {
        // Android 8–11 or blur disabled: a frosted gradient that still reads as glass.
        m.background(
            Brush.verticalGradient(
                listOf(
                    glassBase.copy(alpha = paint.fillAlpha),
                    glassBase.copy(alpha = (paint.fillAlpha - 0.08f).coerceAtLeast(0f)),
                ),
            ),
        ).background(tint.copy(alpha = paint.tintAlpha))
    }

    if (paint.innerGlowAlpha > 0f) {
        m = m.background(
            Brush.verticalGradient(
                0f to Color.White.copy(alpha = paint.innerGlowAlpha),
                0.35f to Color.Transparent,
            ),
        )
    }
    if (paint.rimAlpha > 0f) {
        m = m.border(
            width = 1.dp,
            brush = Brush.linearGradient(
                0f to Color.White.copy(alpha = paint.rimAlpha),
                0.45f to Color.White.copy(alpha = paint.rimAlpha * 0.15f),
                1f to Color.White.copy(alpha = paint.rimAlpha * 0.4f),
                start = Offset.Zero,
                end = Offset.Infinite,
            ),
            shape = shape,
        )
    }
    Box(m, content = content)
}

/** Spring-loaded press feedback shared by glass buttons and cards. */
@Composable
fun Modifier.springPress(interaction: MutableInteractionSource): Modifier {
    val pressed by interaction.collectIsPressedAsState()
    val target = if (pressed) GlassMath.pressScale(LocalGlassConfig.current.uiStyle) else 1f
    val scale by animateFloatAsState(
        targetValue = target,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "press",
    )
    return this.graphicsLayer { scaleX = scale; scaleY = scale }
}

@Composable
fun rememberPressSource(): MutableInteractionSource = remember { MutableInteractionSource() }
