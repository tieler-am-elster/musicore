package com.vldrzh.musicore.data

import androidx.room3.RoomDatabase
import androidx.room3.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

/**
 * Version 9 adds the statistics tables. Like [MIGRATIONS] it looks at what is already there, so it is
 * safe on a database that has any of them. It is offered from every older version, because another
 * branch takes version 8 for its own columns: whichever of the two reaches a phone first, this step
 * only touches its own tables, and the steps for 8 are the other branch's to supply.
 */
val STATS_MIGRATIONS = (2..8).map { from ->
    object : Migration(from, 9) {
        override suspend fun migrate(connection: SQLiteConnection) {
            // A phone still on a version before 7 needs the 7 repair first; for 7 and 8 it changes nothing.
            if (from < 7) repairToVersion7(connection)
            addStatsTables(connection)
        }
    }
}.toTypedArray()

private val STATS_TABLES = listOf(
    "CREATE TABLE IF NOT EXISTS `open_events` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `kind` TEXT NOT NULL, `key` TEXT NOT NULL, `label` TEXT, `sublabel` TEXT, `openedAt` INTEGER NOT NULL)",
    "CREATE INDEX IF NOT EXISTS `index_open_events_kind_key` ON `open_events` (`kind`, `key`)",
    "CREATE INDEX IF NOT EXISTS `index_open_events_openedAt` ON `open_events` (`openedAt`)",
    "CREATE TABLE IF NOT EXISTS `ai_spend` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `at` INTEGER NOT NULL, `model` TEXT NOT NULL, `usd` REAL NOT NULL)",
    "CREATE INDEX IF NOT EXISTS `index_ai_spend_at` ON `ai_spend` (`at`)",
    "CREATE TABLE IF NOT EXISTS `track_added` (`trackId` INTEGER NOT NULL, `addedAt` INTEGER NOT NULL, PRIMARY KEY(`trackId`), FOREIGN KEY(`trackId`) REFERENCES `tracks`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
)

suspend fun addStatsTables(connection: SQLiteConnection) {
    for (sql in STATS_TABLES) connection.execSQL(sql)
    // Songs that were already there have no known date; 0 stands for "before the log".
    connection.execSQL("INSERT OR IGNORE INTO track_added (trackId, addedAt) SELECT id, 0 FROM tracks")
    createAddedTrigger(connection)
}

private suspend fun createAddedTrigger(connection: SQLiteConnection) {
    connection.execSQL(
        """CREATE TRIGGER IF NOT EXISTS track_added_on_insert AFTER INSERT ON tracks BEGIN
        INSERT OR IGNORE INTO track_added (trackId, addedAt) VALUES (NEW.id, CAST(strftime('%s', 'now') AS INTEGER) * 1000);
        END""",
    )
}

/** Every new song gets its date from the database itself, so no code that adds songs has to know. */
object StatsTriggers : RoomDatabase.Callback() {
    override suspend fun onOpen(connection: SQLiteConnection) {
        createAddedTrigger(connection)
    }
}
