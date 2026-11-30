package dev.markforge.core.designsystem.component

import android.os.Build
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeChild
import dev.markforge.core.designsystem.theme.GlassTokens
import dev.markforge.core.designsystem.theme.LocalGlassConfig
import dev.markforge.core.designsystem.theme.LocalGlassIsDark
import dev.markforge.core.designsystem.theme.LocalHazeState
import dev.markforge.core.model.UiStyle

/**
 * The single building block of the glass chrome. Depending on the user's UI style it renders as:
 * - Liquid Glass: real backdrop blur (API 31+, via Haze) + frosted tint + inner luminosity +
 *   specular rim, with a spring press. On API 26–30 a denser translucent gradient stands in for blur.
 * - Material You: tonal surface.
 * - Minimal Flat: solid surface with a hairline.
 */
@Composable
fun LiquidGlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(24.dp),
    hazeState: HazeState? = LocalHazeState.current,
    elevation: Dp = 0.dp,
    onClick: (() -> Unit)? = null,
    onClickLabel: String? = null,
    role: Role? = Role.Button,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    content: @Composable BoxScope.() -> Unit,
) {
    val config = LocalGlassConfig.current
    val dark = LocalGlassIsDark.current
    val tokens = remember(config, dark) { GlassTokens.resolve(config, dark, Build.VERSION.SDK_INT) }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && onClick != null) 0.965f else 1f,
        animationSpec = spring(dampingRatio = 0.52f, stiffness = Spring.StiffnessMediumLow),
        label = "glassPress",
    )
    val clickModifier = if (onClick != null) {
        Modifier.clickable(
            interactionSource = interaction,
            indication = null,
            onClickLabel = onClickLabel,
            role = role,
            onClick = onClick,
        )
    } else {
        Modifier
    }
    val scheme = MaterialTheme.colorScheme

    val styled = when (config.uiStyle) {
        UiStyle.LIQUID_GLASS -> {
            val neutral = if (dark) Color(0xFF1A1D27) else Color.White
            val fill = lerp(neutral, Color(config.tintArgb), tokens.tintMix).copy(alpha = tokens.fillAlpha)
            val blurLayer = if (hazeState != null && tokens.useRealBlur) {
                Modifier.hazeChild(
                    state = hazeState,
                    style = HazeStyle(
                        backgroundColor = neutral,
                        tints = listOf(HazeTint(fill)),
                        blurRadius = tokens.blurRadiusDp.dp,
                        noiseFactor = 0.06f,
                    ),
                )
            } else {
                // API < 31 (or no backdrop): a denser vertical gradient keeps the glass feel without blur.
                Modifier.background(
                    Brush.verticalGradient(listOf(fill, fill.copy(alpha = (fill.alpha * 0.9f).coerceIn(0f, 1f)))),
                )
            }
            val rimTop = Color.White.copy(alpha = tokens.rimTopAlpha)
            val rimBottom = Color.White.copy(alpha = tokens.rimBottomAlpha)
            val glow = Color.White.copy(alpha = tokens.innerGlowAlpha)
            Modifier
                .graphicsLayer { scaleX = scale; scaleY = scale }
                .then(
                    if (elevation > 0.dp) {
                        Modifier.shadow(elevation, shape, clip = false, ambientColor = Color.Black.copy(alpha = 0.18f), spotColor = Color.Black.copy(alpha = 0.22f))
                    } else {
                        Modifier
                    },
                )
                .clip(shape)
                .then(blurLayer)
                .drawBehind {
                    // Inner luminosity: light pooling in the upper part of the glass.
                    drawRect(Brush.verticalGradient(listOf(glow, Color.Transparent), endY = size.height * 0.6f))
                }
                .border(
                    BorderStroke(
                        1.dp,
                        Brush.linearGradient(
                            colorStops = arrayOf(
                                0f to rimTop,
                                0.35f to rimTop.copy(alpha = rimTop.alpha * 0.25f),
                                0.7f to Color.Transparent,
                                1f to rimBottom,
                            ),
                            start = Offset.Zero,
                            end = Offset.Infinite,
                        ),
                    ),
                    shape,
                )
        }
        UiStyle.MATERIAL_YOU -> Modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .then(if (elevation > 0.dp) Modifier.shadow(elevation / 2, shape, clip = false) else Modifier)
            .clip(shape)
            .background(scheme.surfaceVariant)
        UiStyle.MINIMAL_FLAT -> Modifier
            .clip(shape)
            .background(scheme.surface)
            .border(1.dp, scheme.outlineVariant, shape)
    }

    Box(modifier = modifier.then(styled).then(clickModifier).padding(contentPadding), content = content)
}
