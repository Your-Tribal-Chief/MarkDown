package dev.markforge.feature.latex.ui

import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import dev.markforge.core.designsystem.theme.LocalGlassIsDark
import dev.markforge.core.designsystem.theme.MarkForgeFonts
import dev.markforge.feature.latex.editor.LatexHighlighter
import dev.markforge.feature.latex.editor.TokenKind
import dev.markforge.feature.latex.engine.TexEngine

data class EditorPalette(
    val command: Color,
    val comment: Color,
    val math: Color,
    val brace: Color,
    val environment: Color,
    val number: Color,
)

private val LightPalette = EditorPalette(Color(0xFF8250DF), Color(0xFF6E7781), Color(0xFF0A7C4A), Color(0xFFB35900), Color(0xFF0550AE), Color(0xFF953800))
private val DarkPalette = EditorPalette(Color(0xFFD2A8FF), Color(0xFF8B949E), Color(0xFF7EE787), Color(0xFFFFA657), Color(0xFF79C0FF), Color(0xFFFFA198))

/** LaTeX syntax colors. Skipped for very large files so typing stays smooth. */
private class LatexHighlight(private val p: EditorPalette) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        if (text.length > 150_000) return TransformedText(text, OffsetMapping.Identity)
        val spans = LatexHighlighter.tokenize(text.text).map { t ->
            val style = when (t.kind) {
                TokenKind.COMMAND -> SpanStyle(color = p.command)
                TokenKind.COMMENT -> SpanStyle(color = p.comment, fontStyle = FontStyle.Italic)
                TokenKind.MATH -> SpanStyle(color = p.math)
                TokenKind.BRACE -> SpanStyle(color = p.brace)
                TokenKind.ENVIRONMENT -> SpanStyle(color = p.environment)
                TokenKind.NUMBER -> SpanStyle(color = p.number)
            }
            AnnotatedString.Range(style, t.start, t.end)
        }
        return TransformedText(AnnotatedString(text.text, spans), OffsetMapping.Identity)
    }
}

@Composable
fun CodeEditor(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    jumpLine: Int?,
    onJumpHandled: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val dark = LocalGlassIsDark.current
    val palette = if (dark) DarkPalette else LightPalette
    val transformation = remember(palette) { LatexHighlight(palette) }
    val style = TextStyle(fontFamily = MarkForgeFonts.Mono, fontSize = 14.sp, lineHeight = 21.sp, color = MaterialTheme.colorScheme.onSurface)
    val vScroll = rememberScrollState()
    val hScroll = rememberScrollState()
    val lineCount = remember(value.text) { value.text.count { it == '\n' } + 1 }
    val gutter = remember(lineCount) { (1..lineCount).joinToString("\n") }
    val density = LocalDensity.current
    val digits = lineCount.toString().length.coerceAtLeast(2)
    val screenWidth = LocalConfiguration.current.screenWidthDp.dp

    LaunchedEffect(jumpLine) {
        val line = jumpLine ?: return@LaunchedEffect
        val lineHeightPx = with(density) { 21.sp.toPx() }
        vScroll.animateScrollTo(((line - 4) * lineHeightPx).toInt().coerceAtLeast(0))
        hScroll.scrollTo(0)
        onJumpHandled()
    }

    Row(modifier.fillMaxSize().verticalScroll(vScroll)) {
        Text(
            gutter,
            style = style.copy(color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f), textAlign = TextAlign.End),
            modifier = Modifier
                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.04f))
                .padding(start = 8.dp, end = 8.dp, top = 10.dp, bottom = 240.dp)
                .width((digits * 9 + 4).dp),
        )
        Box(Modifier.horizontalScroll(hScroll)) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                textStyle = style,
                visualTransformation = transformation,
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                modifier = Modifier.widthIn(min = screenWidth).padding(start = 10.dp, end = 48.dp, top = 10.dp, bottom = 240.dp),
            )
        }
    }
}

/** Keeps the engine's WebView inside the window (1×1 px, invisible) while a project is open. */
@Composable
fun TexEngineHost(engine: TexEngine) {
    AndroidView(
        factory = { ctx -> FrameLayout(ctx).also { engine.attach(it) } },
        modifier = Modifier.size(1.dp).alpha(0f),
        onRelease = { engine.detach(it) },
    )
}
