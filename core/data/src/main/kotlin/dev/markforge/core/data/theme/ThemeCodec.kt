package dev.markforge.core.data.theme

import dev.markforge.core.model.GlassStyleConfig
import dev.markforge.core.model.ReaderTheme
import kotlinx.serialization.json.Json

/** JSON encoding for themes and glass settings, tolerant of older or damaged data. */
object ThemeCodec {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        coerceInputValues = true
    }

    fun encodeTheme(theme: ReaderTheme): String = json.encodeToString(ReaderTheme.serializer(), theme)

    fun decodeTheme(raw: String?): ReaderTheme? = raw?.let {
        runCatching { json.decodeFromString(ReaderTheme.serializer(), it).clamped() }.getOrNull()
    }

    fun encodeGlass(config: GlassStyleConfig): String =
        json.encodeToString(GlassStyleConfig.serializer(), config)

    /** Corrupt or missing settings fall back to defaults instead of crashing on launch. */
    fun decodeGlass(raw: String?): GlassStyleConfig {
        if (raw.isNullOrBlank()) return GlassStyleConfig.Default
        return runCatching { json.decodeFromString(GlassStyleConfig.serializer(), raw).clamped() }
            .getOrDefault(GlassStyleConfig.Default)
    }
}
