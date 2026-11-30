package dev.markforge.app.ui

import androidx.compose.foundation.layout.RowScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.dp

/** Lets each screen describe the floating top bar the shell draws above it. */
@Stable
class ChromeState {
    var title by mutableStateOf("")
    var subtitle by mutableStateOf<String?>(null)
    var showBack by mutableStateOf(false)
    var actions by mutableStateOf<@Composable RowScope.() -> Unit>({})
}

val LocalChrome = staticCompositionLocalOf { ChromeState() }

/** Space reserved so content can scroll under the glass bars. */
val TopBarSpace = 104.dp
val NavBarSpace = 112.dp

@Composable
fun ScreenChrome(
    title: String,
    subtitle: String? = null,
    showBack: Boolean = false,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val chrome = LocalChrome.current
    SideEffect {
        chrome.title = title
        chrome.subtitle = subtitle
        chrome.showBack = showBack
        chrome.actions = actions
    }
}
