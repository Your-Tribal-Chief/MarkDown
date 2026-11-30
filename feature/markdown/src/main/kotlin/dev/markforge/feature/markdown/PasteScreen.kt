package dev.markforge.feature.markdown

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.markforge.core.data.repo.PasteInbox
import dev.markforge.core.designsystem.component.LargeTitle
import dev.markforge.core.designsystem.component.LiquidGlassCard
import dev.markforge.core.designsystem.theme.MarkForgeFonts
import org.koin.compose.koinInject

/** Phase 1 entry point for Quick Paste. Rendering (Markdown + MathJax) lands in Phase 2. */
@Composable
fun PasteScreen(contentPadding: PaddingValues, inbox: PasteInbox = koinInject()) {
    val shared by inbox.pending.collectAsStateWithLifecycle()
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().padding(contentPadding),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Spacer(Modifier.height(12.dp))
        LargeTitle("Quick Paste", subtitle = "Read ChatGPT, Claude and Gemini answers with their math rendered.")
        LiquidGlassCard(Modifier.padding(horizontal = 16.dp).fillMaxWidth()) {
            Text("Not in this build yet", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            Text(
                "The paste box, live preview and Save as .md arrive in the next build. " +
                    "Text you share to MarkForge from another app already lands here.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        shared?.let { text ->
            LiquidGlassCard(Modifier.padding(horizontal = 16.dp).fillMaxWidth()) {
                Text("Shared text", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(8.dp))
                Text(text.take(4000), style = MaterialTheme.typography.bodySmall.copy(fontFamily = MarkForgeFonts.Mono))
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}
