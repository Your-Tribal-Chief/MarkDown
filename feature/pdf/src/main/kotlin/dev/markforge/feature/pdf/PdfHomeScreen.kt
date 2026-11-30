package dev.markforge.feature.pdf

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
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.markforge.core.designsystem.component.GlassPillButton
import dev.markforge.core.designsystem.component.LargeTitle
import dev.markforge.core.designsystem.component.LiquidGlassCard
import dev.markforge.core.designsystem.icon.MarkForgeIcons

/** Phase 1 entry point for PDFs: opens files into the basic page viewer. */
@Composable
fun PdfHomeScreen(contentPadding: PaddingValues, onOpenPdf: () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().padding(contentPadding),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Spacer(Modifier.height(12.dp))
        LargeTitle("PDF", subtitle = "Read compiled papers and any PDF on your phone.")
        GlassPillButton(
            text = "Open PDF",
            onClick = onOpenPdf,
            icon = MarkForgeIcons.FolderOpen,
            prominent = true,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        LiquidGlassCard(Modifier.padding(horizontal = 16.dp).fillMaxWidth()) {
            Text("Reading themes come next", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            Text(
                "This build shows pages. Zoom, thumbnails, page jump and Sepia, Dark and Night themes arrive in a later build.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
