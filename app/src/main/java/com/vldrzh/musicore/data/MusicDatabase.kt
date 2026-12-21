package com.vldrzh.musicore.data

import android.content.Context
import androidx.room3.AutoMigration
import androidx.room3.Database
import androidx.room3.Room
import androidx.room3.RoomDatabase
import androidx.sqlite.driver.bundled.BundledSQLiteDriver

@Database(
    entities = [
        Artist::class, Album::class, Track::class, Playlist::class, PlaylistTrack::class,
        Tag::class, TrackTag::class, TrackProfile::class, BlockedTag::class,
    ],
    version = 4,
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3)],
)
abstract class MusicDatabase : RoomDatabase() {
    abstract fun musicDao(): MusicDao
    abstract fun importDao(): ImportDao
    abstract fun libraryDao(): LibraryDao
    abstract fun sortDao(): SortDao
    abstract fun addDao(): AddDao
    abstract fun assistantDao(): AssistantDao
    abstract fun descriptionDao(): DescriptionDao

    companion object {
        fun open(context: Context, name: String = "musicore.db"): MusicDatabase =
            Room.databaseBuilder<MusicDatabase>(context, name)
                .setDriver(BundledSQLiteDriver())
                .addMigrations(MIGRATION_3_4)
                .build()
    }
}
