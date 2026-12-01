package dev.markforge.core.designsystem.glass

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot

/**
 * What glass refracts: the content of a [glassBackdropSource] recorded into a GraphicsLayer each
 * frame. Glass surfaces draw that layer (blurred and lensed) behind themselves. A glass surface
 * must never sit inside its own backdrop source.
 */
@Stable
class GlassBackdrop internal constructor(internal val layer: GraphicsLayer) {
    internal var origin by mutableStateOf(Offset.Zero)

    /** Painted under the captured content, so glass is never see-through to nothing. */
    var base: Color by mutableStateOf(Color.Transparent)
}

val LocalGlassBackdrop = compositionLocalOf<GlassBackdrop?> { null }

@Composable
fun rememberGlassBackdrop(base: Color = Color.Transparent): GlassBackdrop {
    val layer = rememberGraphicsLayer()
    return remember(layer) { GlassBackdrop(layer) }.also { it.base = base }
}

/** Records this element's drawing so glass elsewhere can refract it. */
fun Modifier.glassBackdropSource(backdrop: GlassBackdrop): Modifier = this
    .onGloballyPositioned { backdrop.origin = it.positionInRoot() }
    .drawWithContent {
        backdrop.layer.record { this@drawWithContent.drawContent() }
        drawLayer(backdrop.layer)
    }
