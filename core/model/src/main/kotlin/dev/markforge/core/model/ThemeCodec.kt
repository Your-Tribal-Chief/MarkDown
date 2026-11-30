package dev.markforge.core.model

import kotlinx.serialization.json.Json

/** JSON codec for themes and glass configs stored in Room / DataStore. */
object ThemeCodec {
    val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        coerceInputValues = true
    }

    fun encodeTheme(theme: ReaderTheme): String = json.encodeToString(ReaderTheme.serializer(), theme)

    fun decodeTheme(raw: String): ReaderTheme? = runCatching {
        val t = json.decodeFromString(ReaderTheme.serializer(), raw)
        t.copy(typography = t.typography.clamped())
    }.getOrNull()

    fun encodeGlass(config: GlassStyleConfig): String = json.encodeToString(GlassStyleConfig.serializer(), config)

    fun decodeGlass(raw: String?): GlassStyleConfig =
        raw?.let { runCatching { json.decodeFromString(GlassStyleConfig.serializer(), it) }.getOrNull() }
            ?.clamped() ?: GlassStyleConfig()
}
