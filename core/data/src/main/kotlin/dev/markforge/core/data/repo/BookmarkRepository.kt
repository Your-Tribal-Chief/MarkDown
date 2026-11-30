package dev.markforge.core.data.repo

import dev.markforge.core.data.db.BookmarkDao
import dev.markforge.core.data.db.BookmarkEntity
import dev.markforge.core.model.Bookmark
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class BookmarkRepository(
    private val dao: BookmarkDao,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    fun observe(documentUri: String): Flow<List<Bookmark>> = dao.observeFor(documentUri).map { rows ->
        rows.map { Bookmark(it.id, it.documentUri, it.label, it.anchor, it.page, it.createdAt) }
    }

    suspend fun add(documentUri: String, label: String, anchor: String? = null, page: Int? = null): Long =
        dao.insert(BookmarkEntity(0, documentUri, label.trim().ifEmpty { "Bookmark" }, anchor, page, clock()))

    suspend fun remove(id: Long) = dao.delete(id)
}
