package com.vldrzh.musicore.data

import androidx.room3.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

/**
 * Version 3 exists in two shapes: the one with `locked` and `blocked_tags` (collections branch) and
 * the one with description columns (descriptions branch). Phones may hold either, so 3 -> 4 looks at
 * what is actually there and adds only what is missing. It is safe to run on a version 4 shape too.
 */
val MIGRATION_3_4 = object : Migration(3, 4) {
    override suspend fun migrate(connection: SQLiteConnection) = repairToVersion4(connection)
}

private val DESCRIPTION_TABLES = listOf("artists", "albums", "playlists", "tags")

suspend fun repairToVersion4(connection: SQLiteConnection) {
    for (table in DESCRIPTION_TABLES) {
        val columns = columnsOf(connection, table)
        if ("description" !in columns) connection.execSQL("ALTER TABLE `$table` ADD COLUMN `description` TEXT")
        if ("descriptionOrigin" !in columns) connection.execSQL("ALTER TABLE `$table` ADD COLUMN `descriptionOrigin` TEXT")
    }
    if ("locked" !in columnsOf(connection, "playlists")) {
        connection.execSQL("ALTER TABLE `playlists` ADD COLUMN `locked` INTEGER NOT NULL DEFAULT 0")
    }
    connection.execSQL(
        "CREATE TABLE IF NOT EXISTS `blocked_tags` (`kind` TEXT NOT NULL, `name` TEXT NOT NULL, PRIMARY KEY(`kind`, `name`))",
    )
}

private fun columnsOf(connection: SQLiteConnection, table: String): Set<String> {
    val names = mutableSetOf<String>()
    connection.prepare("PRAGMA table_info(`$table`)").use { statement ->
        while (statement.step()) names += statement.getText(1)
    }
    return names
}
