package com.vldrzh.musicore

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import android.content.Intent
import android.net.Uri
import android.util.Log
import com.vldrzh.musicore.data.AppStorage
import com.vldrzh.musicore.data.Backup
import com.vldrzh.musicore.data.InvalidMusicoreBackupException
import java.io.IOException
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

    /** True while a backup is being written or restored. */
    var backingUp by mutableStateOf(false)
        private set

    /** Writes a backup to the file the user chose and tells [done] the outcome: null if it worked, else a message. */
    fun exportBackup(uri: Uri, done: (error: String?) -> Unit) {
        if (backingUp) return
        backingUp = true
        viewModelScope.launch {
            val error = try {
                withContext(Dispatchers.IO) {
                    val app = getApplication<Application>()
                    val out = app.contentResolver.openOutputStream(uri) ?: throw IOException("Can't write to the chosen file")
                    out.use { Backup(app).export(it) }
                }
                null
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("Musicore", "Backup failed", e)
                e.message ?: e.javaClass.simpleName
            } finally {
                backingUp = false
            }
            done(error)
        }
    }

    /**
     * Replaces the library, chats and settings with those in the backup at [uri], then restarts the app.
     * [failed] hears why when the backup can't be used; nothing is changed then.
     */
    fun restoreBackup(uri: Uri, failed: (message: String) -> Unit) {
        if (backingUp) return
        backingUp = true
        viewModelScope.launch {
            val app = getApplication<Application>()
            try {
                withContext(Dispatchers.IO) {
                    val input = app.contentResolver.openInputStream(uri) ?: throw IOException("Can't read the chosen file")
                    input.use { Backup(app).restore(it) { (app as MusicoreApplication).database.close() } }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("Musicore", "Restore failed", e)
                backingUp = false
                failed(if (e is InvalidMusicoreBackupException) e.message.orEmpty() else (e.message ?: e.javaClass.simpleName))
                return@launch
            }
            // Everything the app holds in memory is from before the restore, so start over.
            val launch = app.packageManager.getLaunchIntentForPackage(app.packageName)
            if (launch != null) app.startActivity(Intent.makeRestartActivityTask(launch.component))
            android.os.Process.killProcess(android.os.Process.myPid())
        }
    }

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
