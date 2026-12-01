package dev.markforge.feature.markdown.paste

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.markforge.core.designsystem.component.GlassPillButton
import dev.markforge.core.designsystem.component.LargeTitle
import dev.markforge.core.designsystem.component.LiquidGlassCard
import dev.markforge.core.designsystem.icon.MarkForgeIcons
import dev.markforge.core.designsystem.theme.MarkForgeFonts
import kotlinx.coroutines.delay
import org.koin.compose.koinInject
import java.text.NumberFormat

@Composable
fun PasteScreen(
    contentPadding: PaddingValues,
    onPreview: () -> Unit,
    session: PasteSession = koinInject(),
) {
    val state by session.state.collectAsStateWithLifecycle()
    val clipboard = LocalClipboardManager.current

    LaunchedEffect(state.message) {
        if (state.message != null) {
            delay(3500)
            session.dispatch(PasteAction.MessageShown)
        }
    }

    Box(Modifier.fillMaxSize()) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().imePadding().padding(contentPadding),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Spacer(Modifier.height(12.dp))
        LargeTitle("Quick Paste", subtitle = "Paste an answer from ChatGPT, Claude or Gemini and read it with the math rendered.")

        LiquidGlassCard(Modifier.padding(horizontal = 16.dp).fillMaxWidth(), contentPadding = PaddingValues(16.dp)) {
            val style = MaterialTheme.typography.bodyMedium.copy(
                fontFamily = MarkForgeFonts.Mono,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                color = MaterialTheme.colorScheme.onSurface,
            )
            BasicTextField(
                value = state.text,
                onValueChange = { session.dispatch(PasteAction.TextChanged(it)) },
                textStyle = style,
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                modifier = Modifier.fillMaxWidth().heightIn(min = 220.dp).semantics { contentDescription = "Markdown to preview" },
                decorationBox = { inner ->
                    Box {
                        if (state.text.isEmpty()) {
                            Text(
                                "Paste Markdown here. Math in \$…\$, \$\$…\$\$, \\(…\\) or \\[…\\] is rendered.",
                                style = style.copy(color = MaterialTheme.colorScheme.onSurfaceVariant),
                            )
                        }
                        inner()
                    }
                },
            )
        }

        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GlassPillButton(
                text = "Paste from clipboard",
                onClick = { session.dispatch(PasteAction.Pasted(clipboard.getText()?.text)) },
                icon = MarkForgeIcons.Paste,
                prominent = state.text.isEmpty(),
            )
            if (state.text.isNotEmpty()) {
                GlassPillButton(text = "Clear", onClick = session::clear, icon = MarkForgeIcons.Close)
            }
        }

        val status = state.message ?: when {
            state.text.isEmpty() -> "Nothing is saved until you choose Save in the preview."
            state.savedName != null && !state.dirty -> "Saved to Library as ${state.savedName}."
            else -> "${NumberFormat.getIntegerInstance().format(state.text.length)} characters. Kept as a draft until you clear it."
        }
        Text(
            status,
            style = MaterialTheme.typography.bodySmall,
            color = if (state.message != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 22.dp),
        )
        // Room for the floating Preview button.
        Spacer(Modifier.height(80.dp))
    }
    // Always reachable above the tab bar, however long the pasted text is.
    if (state.canPreview) {
        GlassPillButton(
            text = "Preview",
            onClick = onPreview,
            prominent = true,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .imePadding()
                .padding(bottom = contentPadding.calculateBottomPadding() + 4.dp, start = 24.dp, end = 24.dp)
                .fillMaxWidth(),
        )
    }
    }
}
