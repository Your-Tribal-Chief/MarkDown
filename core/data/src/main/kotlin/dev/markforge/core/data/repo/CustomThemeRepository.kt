package dev.markforge.core.data.repo

import dev.markforge.core.data.db.CustomThemeDao
import dev.markforge.core.data.db.CustomThemeEntity
import dev.markforge.core.model.ReaderTheme
import dev.markforge.core.model.ReaderThemePresets
import dev.markforge.core.model.ThemeCodec
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

/** Built-in presets first, then the user's saved themes (newest first). */
class CustomThemeRepository(
    private val dao: CustomThemeDao,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    fun observeAll(): Flow<List<ReaderTheme>> = dao.observeAll().map { rows ->
        ReaderThemePresets.all + rows.mapNotNull { ThemeCodec.decodeTheme(it.json) }
    }

    suspend fun find(id: String): ReaderTheme? =
        ReaderThemePresets.byId(id) ?: dao.get(id)?.let { ThemeCodec.decodeTheme(it.json) }

    /** Saves a user theme. Built-in ids are never overwritten: editing a preset forks a copy. */
    suspend fun save(theme: ReaderTheme): ReaderTheme {
        val id = if (theme.id.isBlank() || ReaderThemePresets.byId(theme.id) != null) {
            "user_" + UUID.randomUUID().toString().take(8)
        } else {
            theme.id
        }
        val stored = theme.copy(
            id = id,
            name = theme.name.trim().ifEmpty { "My theme" }.take(40),
            builtIn = false,
            typography = theme.typography.clamped(),
        )
        dao.upsert(CustomThemeEntity(id, stored.name, ThemeCodec.encodeTheme(stored), clock()))
        return stored
    }

    suspend fun delete(id: String) {
        if (ReaderThemePresets.byId(id) == null) dao.delete(id)
    }
}
