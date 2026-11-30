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
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import dev.chrisbanes.haze.HazeState
import dev.markforge.core.model.DarkModePreference
import dev.markforge.core.model.GlassStyleConfig
import dev.markforge.core.model.UiStyle

val LocalGlassConfig = staticCompositionLocalOf { GlassStyleConfig() }
val LocalGlassIsDark = staticCompositionLocalOf { false }

/** Backdrop that glass layers blur. Provided by the app shell; null means "no backdrop to sample". */
val LocalHazeState = compositionLocalOf<HazeState?> { null }

object MarkForgePalette {
    val IceBase = Color(0xFFEEF1F8)
    val InkBase = Color(0xFF0B0D14)
    val Glacier = Color(0xFF5AC8FA)
    val Ember = Color(0xFFFF9F43)
    val Violet = Color(0xFFAF52DE)
    val InkText = Color(0xFF15171C)
    val FrostText = Color(0xFFECEEF5)
}

private val Type = Typography(
    displaySmall = TextStyle(fontFamily = MarkForgeFonts.Sans, fontWeight = FontWeight.Bold, fontSize = 34.sp, lineHeight = 40.sp, letterSpacing = (-0.6).sp),
    headlineSmall = TextStyle(fontFamily = MarkForgeFonts.Sans, fontWeight = FontWeight.Bold, fontSize = 24.sp, lineHeight = 30.sp, letterSpacing = (-0.3).sp),
    titleLarge = TextStyle(fontFamily = MarkForgeFonts.Sans, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 26.sp, letterSpacing = (-0.2).sp),
    titleMedium = TextStyle(fontFamily = MarkForgeFonts.Sans, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, lineHeight = 22.sp),
    titleSmall = TextStyle(fontFamily = MarkForgeFonts.Sans, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontFamily = MarkForgeFonts.Sans, fontWeight = FontWeight.Normal, fontSize = 17.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontFamily = MarkForgeFonts.Sans, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 21.sp),
    bodySmall = TextStyle(fontFamily = MarkForgeFonts.Sans, fontWeight = FontWeight.Normal, fontSize = 13.sp, lineHeight = 18.sp),
    labelLarge = TextStyle(fontFamily = MarkForgeFonts.Sans, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 20.sp),
    labelMedium = TextStyle(fontFamily = MarkForgeFonts.Sans, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, lineHeight = 16.sp),
    labelSmall = TextStyle(fontFamily = MarkForgeFonts.Sans, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, lineHeight = 14.sp),
)

@Composable
fun resolveDark(pref: DarkModePreference): Boolean = when (pref) {
    DarkModePreference.SYSTEM -> isSystemInDarkTheme()
    DarkModePreference.LIGHT -> false
    DarkModePreference.DARK -> true
}

@Composable
fun MarkForgeTheme(
    config: GlassStyleConfig = GlassStyleConfig(),
    content: @Composable () -> Unit,
) {
    val safe = remember(config) { config.clamped() }
    val dark = resolveDark(safe.darkMode)
    val context = LocalContext.current
    val tint = Color(safe.tintArgb)
    val scheme: ColorScheme = when {
        safe.uiStyle == UiStyle.MATERIAL_YOU && Build.VERSION.SDK_INT >= 31 ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> darkColorScheme(
            primary = lerp(tint, Color.White, 0.15f),
            onPrimary = MarkForgePalette.InkBase,
            secondary = MarkForgePalette.Ember,
            background = MarkForgePalette.InkBase,
            onBackground = MarkForgePalette.FrostText,
            surface = Color(0xFF14161F),
            onSurface = MarkForgePalette.FrostText,
            surfaceVariant = Color(0xFF1E2130),
            onSurfaceVariant = Color(0xFFB4B8C8),
            outlineVariant = Color(0x33FFFFFF),
        )
        else -> lightColorScheme(
            primary = lerp(tint, Color.Black, 0.38f),
            onPrimary = Color.White,
            secondary = Color(0xFFB85C00),
            background = MarkForgePalette.IceBase,
            onBackground = MarkForgePalette.InkText,
            surface = Color.White,
            onSurface = MarkForgePalette.InkText,
            surfaceVariant = Color(0xFFE3E7F0),
            onSurfaceVariant = Color(0xFF4A4F5C),
            outlineVariant = Color(0x1F000000),
        )
    }
    CompositionLocalProvider(LocalGlassConfig provides safe, LocalGlassIsDark provides dark) {
        MaterialTheme(colorScheme = scheme, typography = Type, content = content)
    }
}
