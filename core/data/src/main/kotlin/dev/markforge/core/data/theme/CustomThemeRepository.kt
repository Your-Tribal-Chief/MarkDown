package dev.markforge.core.data.theme

import dev.markforge.core.data.db.CustomThemeDao
import dev.markforge.core.data.db.CustomThemeEntity
import dev.markforge.core.model.ReaderTheme
import dev.markforge.core.model.ReaderThemes
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class CustomThemeRepository(private val dao: CustomThemeDao) {
    /** Built-in presets first, then the user's saved themes. */
    fun observeAll(): Flow<List<ReaderTheme>> = dao.observeAll().map { rows ->
        ReaderThemes.all + rows.mapNotNull { ThemeCodec.decodeTheme(it.json) }
    }

    suspend fun save(theme: ReaderTheme, now: Long = System.currentTimeMillis()) {
        val custom = theme.copy(isBuiltIn = false).clamped()
        dao.upsert(CustomThemeEntity(custom.id, custom.name, ThemeCodec.encodeTheme(custom), now))
    }

    suspend fun delete(id: String) = dao.delete(id)
}
