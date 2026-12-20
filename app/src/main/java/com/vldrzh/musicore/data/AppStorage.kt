package com.vldrzh.musicore.data

import java.io.File
import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes

/** What the app keeps on the phone. Only a [cache] can be cleared: the app gets it back by itself. */
enum class DataKind(val cache: Boolean = false) {
    LIBRARY,
    SONG_COVERS(cache = true),
    TILE_COVERS(cache = true),
    CHATS,
    TEMPORARY(cache = true),
    OTHER,
}

/** Measures the app's private folder, [dataDir]. */
class AppStorage(private val dataDir: File) {

    /** Bytes for every kind. */
    fun measure(): Map<DataKind, Long> {
        val sizes = DataKind.entries.associateWithTo(LinkedHashMap()) { 0L }
        visit(dataDir) { path, file ->
            val kind = kindOf(path)
            sizes[kind] = sizes.getValue(kind) + file.length()
        }
        return sizes
    }

    /** Deletes what is in the cache folder apart from covers, which belong to the image loaders. */
    fun clearTemporary() = visit(dataDir) { path, file -> if (kindOf(path) == DataKind.TEMPORARY && !path.endsWith(".lck")) file.delete() }

    /** [path] is relative to the data folder. Open databases have their locks (.lck) in the cache folder too. */
    private fun kindOf(path: String): DataKind = when {
        path.startsWith("databases/musicore.db") -> DataKind.LIBRARY
        path.startsWith("$SONG_COVERS/") -> DataKind.SONG_COVERS
        path.startsWith("$TILE_COVERS/") -> DataKind.TILE_COVERS
        path.startsWith("files/chats.json") -> DataKind.CHATS
        path.startsWith("cache/") -> DataKind.TEMPORARY
        else -> DataKind.OTHER
    }

    /** Goes through all files without following links: the folder has one to the installed app. */
    private fun visit(root: File, action: (path: String, file: File) -> Unit) {
        Files.walkFileTree(
            root.toPath(),
            object : SimpleFileVisitor<Path>() {
                override fun visitFile(file: Path, attributes: BasicFileAttributes): FileVisitResult {
                    if (attributes.isRegularFile) action(root.toPath().relativize(file).toString(), file.toFile())
                    return FileVisitResult.CONTINUE
                }

                // Files come and go while the app runs.
                override fun visitFileFailed(file: Path, e: IOException) = FileVisitResult.CONTINUE

                override fun postVisitDirectory(directory: Path, e: IOException?) = FileVisitResult.CONTINUE
            },
        )
    }

    companion object {
        const val SONG_COVERS = "cache/covers/songs"
        const val TILE_COVERS = "cache/covers/tiles"
    }
}
