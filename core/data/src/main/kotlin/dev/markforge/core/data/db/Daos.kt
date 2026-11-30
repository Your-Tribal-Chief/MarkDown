package dev.markforge.core.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface RecentFileDao {
    @Upsert
    suspend fun upsert(entity: RecentFileEntity)

    @Query("SELECT * FROM recent_files ORDER BY lastOpened DESC LIMIT :limit")
    fun observe(limit: Int): Flow<List<RecentFileEntity>>

    @Query("DELETE FROM recent_files WHERE uri = :uri")
    suspend fun delete(uri: String)

    @Query(
        "DELETE FROM recent_files WHERE uri NOT IN " +
            "(SELECT uri FROM recent_files ORDER BY lastOpened DESC LIMIT :keep)",
    )
    suspend fun trimTo(keep: Int)

    @Query("SELECT COUNT(*) FROM recent_files")
    suspend fun count(): Int
}

@Dao
interface BookmarkDao {
    @Insert
    suspend fun insert(entity: BookmarkEntity): Long

    @Query("SELECT * FROM bookmarks WHERE documentUri = :uri ORDER BY createdAt ASC")
    fun observeFor(uri: String): Flow<List<BookmarkEntity>>

    @Query("DELETE FROM bookmarks WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface CustomThemeDao {
    @Upsert
    suspend fun upsert(entity: CustomThemeEntity)

    @Query("SELECT * FROM custom_themes ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<CustomThemeEntity>>

    @Query("SELECT * FROM custom_themes WHERE id = :id")
    suspend fun get(id: String): CustomThemeEntity?

    @Query("DELETE FROM custom_themes WHERE id = :id")
    suspend fun delete(id: String)
}
