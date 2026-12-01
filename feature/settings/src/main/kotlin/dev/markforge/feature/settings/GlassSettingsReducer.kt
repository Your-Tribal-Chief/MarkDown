package dev.markforge.feature.settings

import dev.markforge.core.model.BackdropMode
import dev.markforge.core.model.DarkModePreference
import dev.markforge.core.model.GlassStyleConfig
import dev.markforge.core.model.UiStyle

sealed interface GlassEvent {
    data class Style(val style: UiStyle) : GlassEvent
    data class Blur(val dp: Float) : GlassEvent
    data class Frost(val value: Float) : GlassEvent
    data class Sheen(val value: Float) : GlassEvent
    data class Refraction(val value: Float) : GlassEvent
    data class Tint(val argb: Long) : GlassEvent
    data class Backdrop(val mode: BackdropMode) : GlassEvent
    data class Appearance(val mode: DarkModePreference) : GlassEvent
    data object Reset : GlassEvent
}

object GlassSettingsReducer {
    fun reduce(current: GlassStyleConfig, event: GlassEvent): GlassStyleConfig = when (event) {
        is GlassEvent.Style -> current.copy(uiStyle = event.style)
        is GlassEvent.Blur -> current.copy(blurRadiusDp = event.dp)
        is GlassEvent.Frost -> current.copy(frost = event.value)
        is GlassEvent.Sheen -> current.copy(specularSheen = event.value)
        is GlassEvent.Refraction -> current.copy(refraction = event.value)
        is GlassEvent.Tint -> current.copy(tintArgb = event.argb)
        is GlassEvent.Backdrop -> current.copy(backdrop = event.mode)
        is GlassEvent.Appearance -> current.copy(darkMode = event.mode)
        GlassEvent.Reset -> GlassStyleConfig().copy(darkMode = current.darkMode)
    }.clamped()
}
