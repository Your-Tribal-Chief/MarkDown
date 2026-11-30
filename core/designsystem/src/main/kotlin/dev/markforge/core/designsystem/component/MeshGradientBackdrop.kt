package dev.markforge.core.designsystem.component

import android.provider.Settings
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
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import dev.markforge.core.designsystem.theme.LocalGlassConfig
import dev.markforge.core.designsystem.theme.LocalGlassIsDark
import dev.markforge.core.designsystem.theme.MarkForgePalette
import dev.markforge.core.model.BackdropMode
import dev.markforge.core.model.UiStyle
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private data class Blob(val x: Float, val y: Float, val r: Float, val dx: Float, val dy: Float, val phase: Float)

private val blobs = listOf(
    Blob(0.15f, 0.12f, 0.70f, 0.10f, 0.06f, 0f),
    Blob(0.90f, 0.30f, 0.62f, 0.08f, 0.10f, 1.7f),
    Blob(0.20f, 0.78f, 0.66f, 0.12f, 0.05f, 3.1f),
    Blob(0.85f, 0.92f, 0.58f, 0.07f, 0.09f, 4.4f),
)

/**
 * A slow-moving mesh of colored light behind every screen, so the glass layers above have
 * something to refract. The motion is drawn in the draw phase only (no recomposition per frame)
 * and stops when the system "remove animations" setting is on.
 */
@Composable
fun MeshGradientBackdrop(modifier: Modifier = Modifier) {
    val config = LocalGlassConfig.current
    val dark = LocalGlassIsDark.current
    if (config.uiStyle != UiStyle.LIQUID_GLASS || config.backdrop == BackdropMode.PLAIN) {
        Box(modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))
        return
    }
    val context = LocalContext.current
    val reduceMotion = remember {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
    val animate = config.backdrop == BackdropMode.ANIMATED_MESH && !reduceMotion
    val time: State<Float> = if (animate) {
        rememberInfiniteTransition(label = "mesh").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(26_000, easing = LinearEasing), RepeatMode.Reverse),
            label = "meshTime",
        )
    } else {
        remember { mutableFloatStateOf(0.35f) }
    }
    val tint = Color(config.tintArgb)
    val base = if (dark) MarkForgePalette.InkBase else MarkForgePalette.IceBase
    val colors = listOf(tint, MarkForgePalette.Glacier, MarkForgePalette.Ember, MarkForgePalette.Violet)
    val alpha = if (dark) 0.42f else 0.50f

    Canvas(modifier.fillMaxSize()) {
        drawRect(base)
        val t = time.value * 2f * PI.toFloat()
        val unit = maxOf(size.width, size.height)
        blobs.forEachIndexed { i, b ->
            val center = Offset(
                size.width * (b.x + b.dx * sin(t + b.phase)),
                size.height * (b.y + b.dy * cos(t * 0.8f + b.phase)),
            )
            val radius = unit * b.r
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(colors[i].copy(alpha = alpha), colors[i].copy(alpha = 0f)),
                    center = center,
                    radius = radius,
                ),
                radius = radius,
                center = center,
            )
        }
    }
}
