package dev.markforge.feature.pdf.reader

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.positionChanged

/**
 * Two-finger pinch only. Runs in the Initial pass and consumes multi-touch moves so the list
 * underneath doesn't scroll while pinching, but leaves one-finger scrolling alone.
 */
suspend fun PointerInputScope.detectPinch(
    onPinch: (zoomChange: Float, centroid: Offset) -> Unit,
    onPinchEnd: () -> Unit,
) = awaitEachGesture {
    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
    var pinching = false
    while (true) {
        val event = awaitPointerEvent(PointerEventPass.Initial)
        val pressed = event.changes.count { it.pressed }
        if (pressed >= 2) {
            val zoom = event.calculateZoom()
            if (zoom != 1f) {
                pinching = true
                onPinch(zoom, event.calculateCentroid(useCurrent = true))
            }
            event.changes.forEach { if (it.positionChanged()) it.consume() }
        }
        if (pressed == 0) break
    }
    if (pinching) onPinchEnd()
}
