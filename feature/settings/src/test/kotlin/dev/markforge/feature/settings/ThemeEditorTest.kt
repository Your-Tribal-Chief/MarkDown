package dev.markforge.feature.settings

import dev.markforge.core.model.CodeTheme
import dev.markforge.core.model.ReaderFont
import dev.markforge.core.model.ReaderThemePresets
import dev.markforge.feature.settings.studio.ColorHex
import dev.markforge.feature.settings.studio.ColorRole
import dev.markforge.feature.settings.studio.ThemeEdit
import dev.markforge.feature.settings.studio.ThemeEditor
import dev.markforge.feature.settings.studio.ThemeIssue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeEditorTest {
    private val base = ThemeEditor.draftOf(ReaderThemePresets.GitHubClean)

    @Test fun presetsForkIntoANamedCopy() {
        assertEquals("GitHub Clean (my version)", base.name)
        assertFalse(base.sourceIsCustom)
        val saved = ThemeEditor.toTheme(base, asNew = false)
        assertEquals("", saved.id) // presets are never overwritten
        assertFalse(saved.builtIn)
    }

    @Test fun customThemesUpdateInPlaceUnlessSavedAsNew() {
        val mine = ReaderThemePresets.Nord.copy(id = "user_ab12", name = "Mine", builtIn = false)
        val d = ThemeEditor.draftOf(mine)
        assertEquals("Mine", d.name)
        assertEquals("user_ab12", ThemeEditor.toTheme(d, asNew = false).id)
        assertEquals("", ThemeEditor.toTheme(d, asNew = true).id)
    }

    @Test fun typographyEditsAreClamped() {
        var d = ThemeEditor.reduce(base, ThemeEdit.Size(99f))
        d = ThemeEditor.reduce(d, ThemeEdit.LineHeight(0.5f))
        d = ThemeEditor.reduce(d, ThemeEdit.Font(ReaderFont.NOTO_SANS_BENGALI))
        d = ThemeEditor.reduce(d, ThemeEdit.Margin(1000f))
        assertEquals(28f, d.typography.fontSizeSp, 0f)
        assertEquals(1.2f, d.typography.lineHeight, 0f)
        assertEquals(ReaderFont.NOTO_SANS_BENGALI, d.typography.font)
        assertEquals(64f, d.typography.horizontalMarginDp, 0f)
    }

    @Test fun colorEditsAreOpaqueAndDarkIsDerived() {
        assertFalse(base.isDark)
        val d = ThemeEditor.reduce(base, ThemeEdit.SetColor(ColorRole.BACKGROUND, 0x00101010L))
        assertEquals(0xFF101010L, d.colors.background)
        assertTrue(d.isDark)
        assertTrue(ThemeEditor.toTheme(d, true).isDark)
    }

    @Test fun contrastWarningsButSavingStillAllowed() {
        var d = ThemeEditor.reduce(base, ThemeEdit.SetColor(ColorRole.TEXT, 0xFFDDDDDDL))
        d = ThemeEditor.reduce(d, ThemeEdit.SetColor(ColorRole.ACCENT, 0xFFFAFAFAL))
        val issues = ThemeEditor.issues(d)
        assertTrue(issues.any { it is ThemeIssue.LowTextContrast })
        assertTrue(issues.any { it is ThemeIssue.LowAccentContrast })
        assertTrue(issues.any { it is ThemeIssue.LowCodeContrast })
        assertTrue(ThemeEditor.canSave(d))
        assertTrue(ThemeEditor.issues(base).isEmpty())
    }

    @Test fun blankNameBlocksSave() {
        val d = ThemeEditor.reduce(base, ThemeEdit.Name("   "))
        assertFalse(ThemeEditor.canSave(d))
        assertTrue(ThemeEditor.issues(d).contains(ThemeIssue.BlankName))
        assertEquals(40, ThemeEditor.reduce(base, ThemeEdit.Name("x".repeat(80))).name.length)
    }

    @Test fun codeThemeAndLoad() {
        val d = ThemeEditor.reduce(base, ThemeEdit.Code(CodeTheme.DRACULA))
        assertEquals(CodeTheme.DRACULA, d.codeTheme)
        assertEquals(ThemeEditor.draftOf(ReaderThemePresets.Dracula), ThemeEditor.reduce(d, ThemeEdit.Load(ReaderThemePresets.Dracula)))
    }

    @Test fun hexParsing() {
        assertEquals(0xFF1A2B3CL, ColorHex.parse("#1a2b3c"))
        assertEquals(0xFF1A2B3CL, ColorHex.parse("1A2B3C"))
        assertEquals(0xFFAABBCCL, ColorHex.parse("#abc"))
        assertEquals(0xFF112233L, ColorHex.parse("#80112233"))
        assertNull(ColorHex.parse("#12345"))
        assertNull(ColorHex.parse("#ggg"))
        assertNull(ColorHex.parse(""))
        assertEquals("#0969DA", ColorHex.format(0xFF0969DAL))
    }
}
