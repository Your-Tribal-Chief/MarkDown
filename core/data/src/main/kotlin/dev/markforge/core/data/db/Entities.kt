package dev.markforge.core.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "recent_files")
data class RecentFileEntity(
    @PrimaryKey val uri: String,
    val displayName: String,
    val type: String,
    val lastOpenedAt: Long,
    val sizeBytes: Long?,
    val pinned: Boolean = false,
)

@Entity(tableName = "bookmarks", indices = [Index("uri")])
data class BookmarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val uri: String,
    val label: String,
    /** Heading anchor for Markdown, page index for PDF. */
    val anchor: String,
    val createdAt: Long,
)

@Entity(tableName = "custom_themes")
data class CustomThemeEntity(
    @PrimaryKey val id: String,
    val name: String,
    val json: String,
    val updatedAt: Long,
)
