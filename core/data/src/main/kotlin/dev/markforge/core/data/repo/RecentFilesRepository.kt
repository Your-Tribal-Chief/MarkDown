package dev.markforge.core.data.repo

import dev.markforge.core.data.db.RecentFileDao
import dev.markforge.core.data.db.RecentFileEntity
import dev.markforge.core.model.DocumentRef
import dev.markforge.core.model.DocumentType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class RecentFilesRepository(
    private val dao: RecentFileDao,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    fun observeRecent(limit: Int = 30): Flow<List<DocumentRef>> =
        dao.observe(limit).map { rows -> rows.map { it.toModel() } }

    suspend fun recordOpened(ref: DocumentRef) {
        dao.upsert(
            RecentFileEntity(ref.uri, ref.displayName, ref.type.name, ref.sizeBytes, clock()),
        )
        dao.trimTo(MAX_RECENTS)
    }

    suspend fun remove(uri: String) = dao.delete(uri)

    private fun RecentFileEntity.toModel() = DocumentRef(
        uri = uri,
        displayName = displayName,
        type = runCatching { DocumentType.valueOf(type) }.getOrDefault(DocumentType.UNKNOWN),
        sizeBytes = sizeBytes,
        lastOpenedEpochMs = lastOpened,
    )

    companion object {
        const val MAX_RECENTS = 50
    }
}
