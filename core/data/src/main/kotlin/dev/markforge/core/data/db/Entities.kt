package dev.markforge.core.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "recent_files")
data class RecentFileEntity(
    @PrimaryKey val uri: String,
    val displayName: String,
    val type: String,
    val sizeBytes: Long?,
    val lastOpened: Long,
)

@Entity(tableName = "bookmarks", indices = [Index("documentUri")])
data class BookmarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val documentUri: String,
    val label: String,
    val anchor: String?,
    val page: Int?,
    val createdAt: Long,
)

@Entity(tableName = "custom_themes")
data class CustomThemeEntity(
    @PrimaryKey val id: String,
    val name: String,
    val json: String,
    val updatedAt: Long,
)
