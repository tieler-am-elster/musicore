package com.vldrzh.musicore

import android.content.Context
import coil3.ImageLoader
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.request.crossfade
import com.vldrzh.musicore.data.AppStorage
import java.io.File
import okio.Path.Companion.toOkioPath

/**
 * Loads covers, and keeps them on the phone so that they show up offline too. Song rows and library
 * tiles have a cache each, so that the user can clear one of them.
 */
class Covers(private val context: Context) {
    val songs: ImageLoader by lazy { loader(AppStorage.SONG_COVERS, megabytes = 100, memory = 0.1) }
    val tiles: ImageLoader by lazy { loader(AppStorage.TILE_COVERS, megabytes = 200, memory = 0.15) }

    private fun loader(directory: String, megabytes: Long, memory: Double): ImageLoader = ImageLoader.Builder(context)
        .memoryCache { MemoryCache.Builder().maxSizePercent(context, memory).build() }
        .diskCache {
            DiskCache.Builder().directory(File(context.dataDir, directory).toOkioPath()).maxSizeBytes(megabytes * 1024 * 1024).build()
        }
        .crossfade(true)
        .build()
}

/** Forgets every image, in memory and on the phone. */
fun ImageLoader.clear() {
    memoryCache?.clear()
    diskCache?.clear()
}
