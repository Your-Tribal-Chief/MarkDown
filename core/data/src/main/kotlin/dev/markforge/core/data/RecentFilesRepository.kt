package dev.markforge.core.data

import dev.markforge.core.data.db.RecentFileDao
import dev.markforge.core.data.db.RecentFileEntity
import dev.markforge.core.model.Document
import dev.markforge.core.model.DocumentType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class RecentFilesRepository(private val dao: RecentFileDao) {
    fun observe(limit: Int = 50): Flow<List<Document>> =
        dao.observe(limit).map { list -> list.map { it.toDocument() } }

    suspend fun record(doc: Document) = dao.upsert(doc.toEntity())
    suspend fun remove(uri: String) = dao.delete(uri)
    suspend fun setPinned(uri: String, pinned: Boolean) = dao.setPinned(uri, pinned)
    suspend fun clearUnpinned() = dao.clearUnpinned()
}

internal fun RecentFileEntity.toDocument() = Document(
    uri = uri,
    displayName = displayName,
    type = runCatching { DocumentType.valueOf(type) }.getOrDefault(DocumentType.UNKNOWN),
    lastOpenedAt = lastOpenedAt,
    sizeBytes = sizeBytes,
)

internal fun Document.toEntity() = RecentFileEntity(
    uri = uri,
    displayName = displayName,
    type = type.name,
    lastOpenedAt = lastOpenedAt,
    sizeBytes = sizeBytes,
)
