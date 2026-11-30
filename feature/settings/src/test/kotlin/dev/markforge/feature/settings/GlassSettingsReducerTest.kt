package dev.markforge.feature.settings

import dev.markforge.core.model.BackdropMode
import dev.markforge.core.model.DarkModePreference
import dev.markforge.core.model.GlassStyleConfig
import dev.markforge.core.model.UiStyle
import org.junit.Assert.assertEquals
import org.junit.Test

class GlassSettingsReducerTest {
    private val start = GlassStyleConfig()

    @Test fun eachEventChangesOnlyItsField() {
        val blurred = GlassSettingsReducer.reduce(start, GlassEvent.Blur(10f))
        assertEquals(start.copy(blurRadiusDp = 10f), blurred)
        val styled = GlassSettingsReducer.reduce(blurred, GlassEvent.Style(UiStyle.MINIMAL_FLAT))
        assertEquals(blurred.copy(uiStyle = UiStyle.MINIMAL_FLAT), styled)
        val backdrop = GlassSettingsReducer.reduce(styled, GlassEvent.Backdrop(BackdropMode.PLAIN))
        assertEquals(BackdropMode.PLAIN, backdrop.backdrop)
    }

    @Test fun sliderOvershootIsClamped() {
        assertEquals(60f, GlassSettingsReducer.reduce(start, GlassEvent.Blur(90f)).blurRadiusDp, 0f)
        assertEquals(0f, GlassSettingsReducer.reduce(start, GlassEvent.Frost(-0.2f)).frost, 0f)
        assertEquals(1f, GlassSettingsReducer.reduce(start, GlassEvent.Sheen(1.4f)).specularSheen, 0f)
    }

    @Test fun tintBecomesOpaque() {
        assertEquals(0xFF112233L, GlassSettingsReducer.reduce(start, GlassEvent.Tint(0x00112233L)).tintArgb)
    }

    @Test fun resetKeepsAppearanceChoice() {
        val custom = start.copy(blurRadiusDp = 3f, frost = 0.9f, darkMode = DarkModePreference.DARK)
        val reset = GlassSettingsReducer.reduce(custom, GlassEvent.Reset)
        assertEquals(GlassStyleConfig().copy(darkMode = DarkModePreference.DARK), reset)
    }
}
