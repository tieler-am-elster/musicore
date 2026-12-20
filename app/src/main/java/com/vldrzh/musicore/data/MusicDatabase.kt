package com.vldrzh.musicore.data

import android.content.Context
import androidx.room3.Database
import androidx.room3.Room
import androidx.room3.RoomDatabase
import androidx.sqlite.driver.bundled.BundledSQLiteDriver

@Database(entities = [Artist::class, Album::class, Track::class, Playlist::class, PlaylistTrack::class], version = 1)
abstract class MusicDatabase : RoomDatabase() {
    abstract fun musicDao(): MusicDao
    abstract fun importDao(): ImportDao
    abstract fun libraryDao(): LibraryDao

    companion object {
        fun open(context: Context, name: String = "musicore.db"): MusicDatabase =
            Room.databaseBuilder<MusicDatabase>(context, name)
                .setDriver(BundledSQLiteDriver())
                .build()
    }
}
