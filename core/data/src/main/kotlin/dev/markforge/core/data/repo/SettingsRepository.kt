package dev.markforge.core.data.repo

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import dev.markforge.core.model.GlassStyleConfig
import dev.markforge.core.model.ReaderThemePresets
import dev.markforge.core.model.ThemeCodec
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.io.IOException

class SettingsRepository(private val store: DataStore<Preferences>) {

    private val prefs: Flow<Preferences> = store.data.catch { e ->
        if (e is IOException) emit(emptyPreferences()) else throw e
    }

    val glassConfig: Flow<GlassStyleConfig> =
        prefs.map { ThemeCodec.decodeGlass(it[GLASS]) }.distinctUntilChanged()

    val readerThemeId: Flow<String> =
        prefs.map { it[READER_THEME] ?: ReaderThemePresets.GlassLight.id }.distinctUntilChanged()

    /** The reader theme the user picked, or null if they never picked one (the reader then follows light/dark). */
    val readerThemeChoice: Flow<String?> = prefs.map { it[READER_THEME] }.distinctUntilChanged()

    val codeLineNumbers: Flow<Boolean> = prefs.map { it[LINE_NUMBERS] ?: false }.distinctUntilChanged()

    suspend fun setCodeLineNumbers(on: Boolean) {
        store.edit { it[LINE_NUMBERS] = on }
    }

    suspend fun setGlassConfig(config: GlassStyleConfig) {
        store.edit { it[GLASS] = ThemeCodec.encodeGlass(config.clamped()) }
    }

    suspend fun updateGlassConfig(transform: (GlassStyleConfig) -> GlassStyleConfig) {
        store.edit { p ->
            p[GLASS] = ThemeCodec.encodeGlass(transform(ThemeCodec.decodeGlass(p[GLASS])).clamped())
        }
    }

    suspend fun setReaderThemeId(id: String) {
        store.edit { it[READER_THEME] = id }
    }

    private companion object {
        val GLASS = stringPreferencesKey("glass_config_json")
        val READER_THEME = stringPreferencesKey("reader_theme_id")
        val LINE_NUMBERS = booleanPreferencesKey("code_line_numbers")
    }
}
