package com.vldrzh.musicore

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.vldrzh.musicore.data.AppStorage
import com.vldrzh.musicore.data.DataKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class StorageViewModel(application: Application) : AndroidViewModel(application) {
    private val storage = AppStorage(application.dataDir)
    private val covers = (application as MusicoreApplication).covers

    /** Bytes for every kind of data; null until the first measurement. */
    var usage: Map<DataKind, Long>? by mutableStateOf(null)
        private set
    var clearing by mutableStateOf(false)
        private set

    fun measure() {
        viewModelScope.launch { usage = withContext(Dispatchers.IO) { storage.measure() } }
    }

    /** Clears the caches in [kinds], then tells [done] how many bytes that freed. */
    fun clear(kinds: Set<DataKind>, done: (freed: Long) -> Unit) {
        if (clearing) return
        clearing = true
        viewModelScope.launch {
            try {
                val (before, after) = withContext(Dispatchers.IO) {
                    val before = storage.measure()
                    if (DataKind.SONG_COVERS in kinds) covers.songs.clear()
                    if (DataKind.TILE_COVERS in kinds) covers.tiles.clear()
                    if (DataKind.TEMPORARY in kinds) storage.clearTemporary()
                    before to storage.measure()
                }
                usage = after
                done(kinds.sumOf { (before.getValue(it) - after.getValue(it)).coerceAtLeast(0) })
            } finally {
                clearing = false
            }
        }
    }
}
