package dev.markforge.app.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.markforge.app.ui.ScreenChrome
import org.koin.androidx.compose.koinViewModel

@Composable
fun PdfHomeScreen(onOpen: (String) -> Unit, vm: LibraryViewModel = koinViewModel()) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onOpen(vm.onPicked(uri))
    }
    ScreenChrome(title = "PDF")
    Column(
        Modifier.fillMaxSize().padding(ScreenPadding),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        dev.markforge.core.designsystem.glass.LiquidPillButton(
            "Open a PDF", icon = Icons.Filled.Add, prominent = true,
            onClick = { picker.launch(arrayOf("application/pdf")) },
        )
        ComingNextCard(
            "PDF reader arrives in Phase 3",
            "Pinch to zoom, thumbnails, page jump, and Sepia, Dark, and custom reading tints.",
        )
    }
}
