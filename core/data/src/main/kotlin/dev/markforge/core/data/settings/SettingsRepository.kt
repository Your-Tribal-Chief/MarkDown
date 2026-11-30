package dev.markforge.core.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dev.markforge.core.data.theme.ThemeCodec
import dev.markforge.core.model.GlassStyleConfig
import dev.markforge.core.model.ReaderThemes
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

private val Context.settingsStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

class SettingsRepository(private val store: DataStore<Preferences>) {
    constructor(context: Context) : this(context.applicationContext.settingsStore)

    val glass: Flow<GlassStyleConfig> =
        store.data.map { ThemeCodec.decodeGlass(it[KEY_GLASS]) }.distinctUntilChanged()

    val readerThemeId: Flow<String> =
        store.data.map { it[KEY_READER_THEME] ?: ReaderThemes.LiquidGlassLight.id }.distinctUntilChanged()

    suspend fun updateGlass(transform: (GlassStyleConfig) -> GlassStyleConfig) {
        store.edit { prefs ->
            val next = transform(ThemeCodec.decodeGlass(prefs[KEY_GLASS])).clamped()
            prefs[KEY_GLASS] = ThemeCodec.encodeGlass(next)
        }
    }

    suspend fun setReaderTheme(id: String) {
        store.edit { it[KEY_READER_THEME] = id }
    }

    private companion object {
        val KEY_GLASS = stringPreferencesKey("glass_style_v1")
        val KEY_READER_THEME = stringPreferencesKey("reader_theme_id")
    }
}
