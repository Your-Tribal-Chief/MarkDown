package dev.markforge.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.markforge.app.navigation.TopLevelDestination
import dev.markforge.core.designsystem.component.GlassNavItem
import dev.markforge.core.designsystem.component.LiquidGlassNavBar
import dev.markforge.core.designsystem.theme.MarkForgeTheme
import dev.markforge.core.model.GlassStyleConfig
import dev.markforge.core.model.UiStyle
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Compose smoke test (Robolectric): the tab bar renders every tab and selection follows taps. */
@RunWith(AndroidJUnit4::class)
@Config(application = android.app.Application::class)
class NavBarUiTest {
    @get:Rule val compose = createComposeRule()

    private fun render(style: UiStyle, onSelected: (Int) -> Unit = {}) {
        compose.setContent {
            MarkForgeTheme(GlassStyleConfig(uiStyle = style)) {
                var selected by remember { mutableIntStateOf(0) }
                LiquidGlassNavBar(
                    items = TopLevelDestination.entries.map { GlassNavItem(it.label, it.icon) },
                    selectedIndex = selected,
                    onSelect = {
                        selected = it
                        onSelected(it)
                    },
                )
            }
        }
    }

    @Test fun glassTabBarShowsAllTabsAndSelects() {
        var last = -1
        render(UiStyle.LIQUID_GLASS) { last = it }
        TopLevelDestination.entries.forEach { compose.onNodeWithText(it.label).assertExists() }
        compose.onNodeWithText("Library").assertIsSelected()
        compose.onNodeWithText("LaTeX").performClick()
        compose.onNodeWithText("LaTeX").assertIsSelected()
        compose.onNodeWithText("Library").assertIsNotSelected()
        assertEquals(TopLevelDestination.LATEX.ordinal, last)
    }

    @Test fun flatStyleAlsoRenders() {
        render(UiStyle.MINIMAL_FLAT)
        compose.onNodeWithText("Settings").performClick()
        compose.onNodeWithText("Settings").assertIsSelected()
    }
}
