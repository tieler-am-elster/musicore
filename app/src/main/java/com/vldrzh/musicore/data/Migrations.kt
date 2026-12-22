package com.vldrzh.musicore.data

import androidx.room3.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

/**
 * Versions 3 to 6 exist in two histories that grew apart from version 2: one added research profiles,
 * structure collections and re-scoring; the other added locked playlists, blocked tags and
 * descriptions. A phone may hold any of them, so every step into version 7 looks at what is actually
 * there and adds only what is missing. It is safe to run on a database that already has everything.
 */
val MIGRATIONS = (2..9).map { from ->
    object : Migration(from, 10) {
        override suspend fun migrate(connection: SQLiteConnection) {
            // Version 8 (sub-collections, song descriptions) and 9 (statistics) were built apart, so a phone
            // at 7, 8 or 9 may hold either, both or neither; both repairs only add what is missing.
            repairToVersion8(connection)
            addStatsTables(connection)
        }
    }
}.toTypedArray()

private val DESCRIPTION_TABLES = listOf("artists", "albums", "playlists", "tags")

/** Version 8 adds sub-collections: a collection may sit inside another one. */
suspend fun repairToVersion8(connection: SQLiteConnection) {
    repairToVersion7(connection)
    addColumn(connection, "playlists", "parentId", "INTEGER")
    addColumn(connection, "tracks", "description", "TEXT")
    addColumn(connection, "tracks", "descriptionOrigin", "TEXT")
}

suspend fun repairToVersion7(connection: SQLiteConnection) {
    for (table in DESCRIPTION_TABLES) {
        addColumn(connection, table, "description", "TEXT")
        addColumn(connection, table, "descriptionOrigin", "TEXT")
    }
    addColumn(connection, "playlists", "locked", "INTEGER NOT NULL DEFAULT 0")
    addColumn(connection, "track_profiles", "pass", "INTEGER NOT NULL DEFAULT 1")
    addColumn(connection, "track_profiles", "model", "TEXT NOT NULL DEFAULT ''")

    for (sql in NEW_TABLES) connection.execSQL(sql)
    addColumn(connection, "artist_profiles", "dynamicsConfidence", "TEXT NOT NULL DEFAULT 'none'")
    addColumn(connection, "artist_profiles", "method", "INTEGER NOT NULL DEFAULT 1")
}

private suspend fun addColumn(connection: SQLiteConnection, table: String, column: String, definition: String) {
    if (column !in columnsOf(connection, table)) connection.execSQL("ALTER TABLE `$table` ADD COLUMN `$column` $definition")
}

private val NEW_TABLES = listOf(
    "CREATE TABLE IF NOT EXISTS `blocked_tags` (`kind` TEXT NOT NULL, `name` TEXT NOT NULL, PRIMARY KEY(`kind`, `name`))",
    "CREATE TABLE IF NOT EXISTS `artist_profiles` (`artistId` INTEGER NOT NULL, `summary` TEXT NOT NULL, `dynamics` TEXT NOT NULL, `confidence` TEXT NOT NULL, `dynamicsConfidence` TEXT NOT NULL DEFAULT 'none', `sources` TEXT NOT NULL, `model` TEXT NOT NULL, `researchedAt` INTEGER NOT NULL, `method` INTEGER NOT NULL DEFAULT 1, PRIMARY KEY(`artistId`), FOREIGN KEY(`artistId`) REFERENCES `artists`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
    "CREATE TABLE IF NOT EXISTS `album_profiles` (`albumId` INTEGER NOT NULL, `summary` TEXT NOT NULL, `dynamics` TEXT NOT NULL, `confidence` TEXT NOT NULL, `dynamicsConfidence` TEXT NOT NULL, `sources` TEXT NOT NULL, `model` TEXT NOT NULL, `researchedAt` INTEGER NOT NULL, `method` INTEGER NOT NULL, PRIMARY KEY(`albumId`), FOREIGN KEY(`albumId`) REFERENCES `albums`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
    "CREATE TABLE IF NOT EXISTS `collections` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `description` TEXT NOT NULL, `kind` TEXT NOT NULL, `pinned` INTEGER NOT NULL, `position` INTEGER NOT NULL, `origin` TEXT NOT NULL, `changeSetId` INTEGER)",
    "CREATE TABLE IF NOT EXISTS `collection_categories` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `collectionId` INTEGER NOT NULL, `name` TEXT NOT NULL, `description` TEXT NOT NULL, `position` INTEGER NOT NULL, `origin` TEXT NOT NULL, `ruleJson` TEXT, `changeSetId` INTEGER, FOREIGN KEY(`collectionId`) REFERENCES `collections`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
    "CREATE INDEX IF NOT EXISTS `index_collection_categories_collectionId` ON `collection_categories` (`collectionId`)",
    "CREATE TABLE IF NOT EXISTS `collection_entries` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `categoryId` INTEGER NOT NULL, `artistId` INTEGER, `albumId` INTEGER, `note` TEXT NOT NULL, `position` INTEGER NOT NULL, `origin` TEXT NOT NULL, `changeSetId` INTEGER, FOREIGN KEY(`categoryId`) REFERENCES `collection_categories`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE , FOREIGN KEY(`artistId`) REFERENCES `artists`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE , FOREIGN KEY(`albumId`) REFERENCES `albums`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
    "CREATE INDEX IF NOT EXISTS `index_collection_entries_categoryId` ON `collection_entries` (`categoryId`)",
    "CREATE INDEX IF NOT EXISTS `index_collection_entries_artistId` ON `collection_entries` (`artistId`)",
    "CREATE INDEX IF NOT EXISTS `index_collection_entries_albumId` ON `collection_entries` (`albumId`)",
    "CREATE TABLE IF NOT EXISTS `change_sets` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `createdAt` INTEGER NOT NULL, `appliedAt` INTEGER, `undoneAt` INTEGER, `source` TEXT NOT NULL, `summary` TEXT NOT NULL)",
)

private fun columnsOf(connection: SQLiteConnection, table: String): Set<String> {
    val names = mutableSetOf<String>()
    connection.prepare("PRAGMA table_info(`$table`)").use { statement ->
        while (statement.step()) names += statement.getText(1)
    }
    return names
}
