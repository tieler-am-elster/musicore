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
        Tag::class, TrackTag::class, TrackProfile::class, ArtistProfile::class, AlbumProfile::class,
        LibraryCollection::class, CollectionCategory::class, CollectionEntry::class, ChangeSet::class,
    ],
    version = 6,
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3), AutoMigration(from = 3, to = 4), AutoMigration(from = 4, to = 5), AutoMigration(from = 5, to = 6)],
)
abstract class MusicDatabase : RoomDatabase() {
    abstract fun musicDao(): MusicDao
    abstract fun importDao(): ImportDao
    abstract fun sortDao(): SortDao
    abstract fun researchDao(): ResearchDao
    abstract fun structureDao(): StructureDao

    companion object {
        fun open(context: Context, name: String = "musicore.db"): MusicDatabase =
            Room.databaseBuilder<MusicDatabase>(context, name)
                .setDriver(BundledSQLiteDriver())
                .build()
    }
}
