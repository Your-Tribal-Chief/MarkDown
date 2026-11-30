package dev.markforge.app.ui.screens

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Create
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.markforge.app.ui.ScreenChrome
import dev.markforge.core.designsystem.glass.LiquidGlassCard
import dev.markforge.core.designsystem.glass.LiquidPillButton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class PasteViewModel : ViewModel() {
    private val _text = MutableStateFlow("")
    val text: StateFlow<String> = _text.asStateFlow()

    fun set(value: String) { _text.value = value }
    fun clear() { _text.value = "" }
}

@Composable
fun PasteScreen(
    sharedText: String?,
    onSharedConsumed: () -> Unit,
    vm: PasteViewModel = org.koin.androidx.compose.koinViewModel(),
) {
    val text by vm.text.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(sharedText) {
        if (sharedText != null) {
            vm.set(sharedText)
            onSharedConsumed()
        }
    }
    ScreenChrome(title = "Quick Paste", subtitle = "ChatGPT, Claude, or Gemini output")

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(ScreenPadding),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            LiquidPillButton(
                text = "Paste from clipboard",
                icon = Icons.Filled.Create,
                prominent = true,
                onClick = { context.clipboardText()?.let(vm::set) },
            )
            LiquidPillButton(text = "Clear", icon = Icons.Filled.Clear, enabled = text.isNotEmpty(), onClick = vm::clear)
        }
        LiquidGlassCard(Modifier.fillMaxWidth()) {
            TextField(
                value = text,
                onValueChange = vm::set,
                placeholder = { Text("Paste Markdown with math like \\( E = mc^2 \\) here") },
                textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                modifier = Modifier.fillMaxWidth().heightIn(min = 280.dp),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                ),
            )
        }
        ComingNextCard(
            "Preview and save arrive in Phase 2",
            "You'll be able to read the rendered output right away without saving, or save it as a .md file.",
        )
    }
}

private fun Context.clipboardText(): String? {
    val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return null
    val clip = cm.primaryClip ?: return null
    if (clip.itemCount == 0) return null
    return clip.getItemAt(0).coerceToText(this)?.toString()
}
