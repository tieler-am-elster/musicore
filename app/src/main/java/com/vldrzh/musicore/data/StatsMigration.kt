package com.vldrzh.musicore.data

import androidx.room3.RoomDatabase
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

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
