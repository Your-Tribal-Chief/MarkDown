package dev.markforge.core.designsystem.theme

import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import dev.markforge.core.designsystem.R
import dev.markforge.core.model.ReaderFont

object MarkForgeFonts {
    val Sans = FontFamily(
        Font(R.font.noto_sans_regular, FontWeight.Normal),
        Font(R.font.noto_sans_semibold, FontWeight.SemiBold),
        Font(R.font.noto_sans_bold, FontWeight.Bold),
    )
    val Serif = FontFamily(
        Font(R.font.noto_serif_regular, FontWeight.Normal),
        Font(R.font.noto_serif_italic, FontWeight.Normal, FontStyle.Italic),
        Font(R.font.noto_serif_bold, FontWeight.Bold),
    )
    val Mono = FontFamily(
        Font(R.font.jetbrains_mono_regular, FontWeight.Normal),
        Font(R.font.jetbrains_mono_bold, FontWeight.Bold),
    )
    val Bengali = FontFamily(
        Font(R.font.noto_sans_bengali_regular, FontWeight.Normal),
        Font(R.font.noto_sans_bengali_bold, FontWeight.Bold),
    )

    fun forReader(font: ReaderFont): FontFamily = when (font) {
        ReaderFont.SYSTEM_SANS -> FontFamily.SansSerif
        ReaderFont.SERIF -> Serif
        ReaderFont.EDITORIAL -> FontFamily.Serif
        ReaderFont.JETBRAINS_MONO -> Mono
        ReaderFont.NOTO_SANS_BENGALI -> Bengali
    }
}
