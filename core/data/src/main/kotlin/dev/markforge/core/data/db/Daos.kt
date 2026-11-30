package dev.markforge.core.data.db

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface RecentFileDao {
    @Query("SELECT * FROM recent_files ORDER BY pinned DESC, lastOpenedAt DESC LIMIT :limit")
    fun observe(limit: Int): Flow<List<RecentFileEntity>>

    @Upsert
    suspend fun upsert(entity: RecentFileEntity)

    @Query("UPDATE recent_files SET pinned = :pinned WHERE uri = :uri")
    suspend fun setPinned(uri: String, pinned: Boolean)

    @Query("DELETE FROM recent_files WHERE uri = :uri")
    suspend fun delete(uri: String)

    @Query("DELETE FROM recent_files WHERE pinned = 0")
    suspend fun clearUnpinned()
}

@Dao
interface BookmarkDao {
    @Query("SELECT * FROM bookmarks WHERE uri = :uri ORDER BY createdAt DESC")
    fun observeFor(uri: String): Flow<List<BookmarkEntity>>

    @Upsert
    suspend fun upsert(entity: BookmarkEntity): Long

    @Query("DELETE FROM bookmarks WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface CustomThemeDao {
    @Query("SELECT * FROM custom_themes ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<CustomThemeEntity>>

    @Upsert
    suspend fun upsert(entity: CustomThemeEntity)

    @Query("DELETE FROM custom_themes WHERE id = :id")
    suspend fun delete(id: String)
}
