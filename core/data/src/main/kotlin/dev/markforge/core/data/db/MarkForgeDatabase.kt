package dev.markforge.core.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [RecentFileEntity::class, BookmarkEntity::class, CustomThemeEntity::class],
    version = 1,
    exportSchema = false,
)
abstract class MarkForgeDatabase : RoomDatabase() {
    abstract fun recentFiles(): RecentFileDao
    abstract fun bookmarks(): BookmarkDao
    abstract fun customThemes(): CustomThemeDao

    companion object {
        fun create(context: Context): MarkForgeDatabase =
            Room.databaseBuilder(context, MarkForgeDatabase::class.java, "markforge.db").build()
    }
}
