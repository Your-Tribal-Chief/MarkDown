package dev.markforge.core.designsystem.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import dev.chrisbanes.haze.HazeState
import dev.markforge.core.model.DarkMode
import dev.markforge.core.model.GlassStyleConfig
import dev.markforge.core.model.UiStyle

val LocalGlassConfig = staticCompositionLocalOf { GlassStyleConfig.Default }
val LocalIsDark = staticCompositionLocalOf { false }
val LocalHazeState = staticCompositionLocalOf<HazeState?> { null }

/** True where Haze can do a real backdrop blur (RenderEffect, Android 12+). */
val blurSupported: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

private fun glassScheme(dark: Boolean): ColorScheme = if (dark) {
    darkColorScheme(
        primary = Palette.SignalBlueDark.toColor(),
        onPrimary = Palette.NightInk.toColor(),
        background = Palette.NightInk.toColor(),
        onBackground = Palette.NightText.toColor(),
        surface = Palette.NightInk.toColor(),
        onSurface = Palette.NightText.toColor(),
        onSurfaceVariant = Palette.NightTextSoft.toColor(),
    )
} else {
    lightColorScheme(
        primary = Palette.SignalBlue.toColor(),
        onPrimary = androidx.compose.ui.graphics.Color.White,
        background = Palette.PaperMist.toColor(),
        onBackground = Palette.Ink.toColor(),
        surface = Palette.PaperMist.toColor(),
        onSurface = Palette.Ink.toColor(),
        onSurfaceVariant = Palette.InkSoft.toColor(),
    )
}

private val ChromeTypography = Typography().let { base ->
    base.copy(
        displaySmall = base.displaySmall.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
        headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp),
        titleLarge = base.titleLarge.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp),
        titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        labelMedium = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.1.sp),
    )
}

@Composable
fun MarkForgeTheme(
    config: GlassStyleConfig = GlassStyleConfig.Default,
    content: @Composable () -> Unit,
) {
    val dark = when (config.darkMode) {
        DarkMode.SYSTEM -> isSystemInDarkTheme()
        DarkMode.LIGHT -> false
        DarkMode.DARK -> true
    }
    val context = LocalContext.current
    val scheme = when {
        config.uiStyle == UiStyle.MATERIAL_YOU && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        else -> glassScheme(dark)
    }
    val hazeState = remember { HazeState() }
    CompositionLocalProvider(
        LocalGlassConfig provides config.clamped(),
        LocalIsDark provides dark,
        LocalHazeState provides hazeState,
    ) {
        MaterialTheme(colorScheme = scheme, typography = ChromeTypography, content = content)
    }
}
