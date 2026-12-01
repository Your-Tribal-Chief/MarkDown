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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.markforge.core.designsystem.glass.GlassBackdrop
import dev.markforge.core.designsystem.glass.GlassShader
import dev.markforge.core.designsystem.glass.LocalGlassBackdrop
import dev.markforge.core.designsystem.theme.GlassTokens
import dev.markforge.core.designsystem.theme.LocalGlassConfig
import dev.markforge.core.designsystem.theme.LocalGlassIsDark
import dev.markforge.core.model.UiStyle
import kotlin.math.ceil

/** Caches the lens RenderEffect: it only changes when size or settings change, not while scrolling. */
private class LensCache {
    var key: Any? = null
    var effect: androidx.compose.ui.graphics.RenderEffect? = null
}

/**
 * The single building block of the glass chrome. Depending on the user's UI style it renders as:
 * - Liquid Glass: the content behind it ([backdrop]) blurred, bent at the edges by a lens shader
 *   (Android 13+), made more vivid, with a specular rim and a press "bloom" like iOS 26. On Android
 *   12 it is blurred without the lens; below that, or with nothing to capture, a frosted fill.
 * - Material You: tonal surface.
 * - Minimal Flat: solid surface with a hairline.
 */
@Composable
fun LiquidGlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(24.dp),
    elevation: Dp = 0.dp,
    onClick: (() -> Unit)? = null,
    onClickLabel: String? = null,
    role: Role? = Role.Button,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    backdrop: GlassBackdrop? = LocalGlassBackdrop.current,
    content: @Composable BoxScope.() -> Unit,
) {
    val config = LocalGlassConfig.current
    val dark = LocalGlassIsDark.current
    val hasBackdrop = backdrop != null
    val tokens = remember(config, dark, hasBackdrop) { GlassTokens.resolve(config, dark, Build.VERSION.SDK_INT, hasBackdrop) }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    // iOS 26 glass swells and brightens under the finger instead of shrinking.
    val press by animateFloatAsState(
        targetValue = if (pressed && onClick != null) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium),
        label = "glassPress",
    )
    val clickModifier = if (onClick != null) {
        Modifier.clickable(interactionSource = interaction, indication = null, onClickLabel = onClickLabel, role = role, onClick = onClick)
    } else {
        Modifier
    }
    val scheme = MaterialTheme.colorScheme

    val styled = when (config.uiStyle) {
        UiStyle.LIQUID_GLASS -> {
            val neutral = if (dark) Color(0xFF1C1C22) else Color.White
            val fill = lerp(neutral, Color(config.tintArgb), tokens.tintMix).copy(alpha = tokens.fillAlpha)
            val rimTop = Color.White.copy(alpha = tokens.rimTopAlpha)
            val rimBottom = Color.White.copy(alpha = tokens.rimBottomAlpha)
            val glassLayer = rememberGraphicsLayer()
            val cache = remember { LensCache() }
            var position by remember { mutableStateOf(Offset.Zero) }
            Modifier
                .graphicsLayer {
                    val s = 1f + 0.05f * press
                    scaleX = s
                    scaleY = s
                }
                .then(
                    if (elevation > 0.dp) {
                        Modifier.shadow(elevation, shape, clip = false, ambientColor = Color.Black.copy(alpha = 0.10f), spotColor = Color.Black.copy(alpha = 0.16f))
                    } else {
                        Modifier
                    },
                )
                .onGloballyPositioned { position = it.positionInRoot() }
                .drawBehind {
                    val outline = shape.createOutline(size, layoutDirection, this)
                    val clip = Path().apply { addOutline(outline) }
                    var tinted = false
                    val bd = backdrop
                    if (bd != null && tokens.useRealBlur && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && size.width >= 1f && size.height >= 1f) {
                        val blurPx = tokens.blurRadiusDp.dp.toPx()
                        val refractPx = tokens.refractionDp.dp.toPx()
                        val margin = ceil(blurPx * 1.5f + refractPx).toInt() + 2
                        val w = size.width
                        val h = size.height
                        val radius = when (outline) {
                            is Outline.Rounded -> outline.roundRect.topLeftCornerRadius.x
                            is Outline.Rectangle -> 0f
                            else -> minOf(w, h) / 2f
                        }
                        val key = listOf(w, h, radius, tokens, fill, margin)
                        if (cache.key != key) {
                            cache.key = key
                            cache.effect = GlassShader.effect(
                                blurPx = blurPx,
                                originX = margin.toFloat(),
                                originY = margin.toFloat(),
                                width = w,
                                height = h,
                                radiusPx = radius,
                                refractionPx = refractPx,
                                dispersionPx = tokens.dispersionDp.dp.toPx(),
                                saturation = tokens.saturation,
                                tint = floatArrayOf(fill.red, fill.green, fill.blue, if (tokens.useLens) fill.alpha else 0f),
                                rim = tokens.lensRim,
                            )?.asComposeRenderEffect()
                        }
                        tinted = tokens.useLens && cache.effect != null
                        glassLayer.renderEffect = cache.effect
                        glassLayer.topLeft = IntOffset(-margin, -margin)
                        glassLayer.record(size = IntSize(w.toInt() + 2 * margin, h.toInt() + 2 * margin)) {
                            if (bd.base.alpha > 0f) drawRect(bd.base)
                            translate(margin - (position.x - bd.origin.x), margin - (position.y - bd.origin.y)) {
                                drawLayer(bd.layer)
                            }
                        }
                        clipPath(clip) { drawLayer(glassLayer) }
                    }
                    if (!tinted) {
                        // Blur-only glass, or frosted fallback: the fill provides the frost.
                        drawPath(clip, Brush.verticalGradient(listOf(fill, fill.copy(alpha = (fill.alpha * 0.88f).coerceIn(0f, 1f)))))
                    }
                    // Inner luminosity, stronger while pressed (the "bloom").
                    val glow = Color.White.copy(alpha = (tokens.innerGlowAlpha + 0.14f * press).coerceIn(0f, 1f))
                    drawPath(clip, Brush.verticalGradient(listOf(glow, Color.Transparent), endY = size.height * 0.65f))
                }
                .border(
                    BorderStroke(
                        if (tokens.useLens) 0.75.dp else 1.dp,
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
            .graphicsLayer {
                val s = 1f - 0.03f * press
                scaleX = s
                scaleY = s
            }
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
