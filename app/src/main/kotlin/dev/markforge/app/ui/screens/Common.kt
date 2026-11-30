package dev.markforge.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.markforge.app.ui.NavBarSpace
import dev.markforge.app.ui.TopBarSpace
import dev.markforge.core.designsystem.glass.LiquidGlassCard
import dev.markforge.core.model.DocumentType

val ScreenPadding = PaddingValues(start = 16.dp, end = 16.dp, top = TopBarSpace, bottom = NavBarSpace)

@Composable
fun SectionLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 6.dp, top = 18.dp, bottom = 8.dp),
    )
}

/** A card that says plainly what a tab will do and when it arrives. */
@Composable
fun ComingNextCard(title: String, body: String, modifier: Modifier = Modifier) {
    LiquidGlassCard(modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    Spacer(Modifier.height(12.dp))
}

fun DocumentType.badge(): String = when (this) {
    DocumentType.MARKDOWN -> "MD"
    DocumentType.TEXT -> "TXT"
    DocumentType.LATEX -> "TEX"
    DocumentType.PDF -> "PDF"
    DocumentType.UNKNOWN -> "?"
}

fun formatSize(bytes: Long?): String = when {
    bytes == null -> ""
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "${bytes / 1024} KB"
    else -> "%.1f MB".format(bytes / (1024.0 * 1024.0))
}
