package com.vldrzh.musicore

import android.app.Application
import android.net.Uri
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.vldrzh.musicore.data.ImportResult
import com.vldrzh.musicore.metrolist.InvalidBackupException
import com.vldrzh.musicore.metrolist.MetrolistBackupReader
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface ImportState {
    data object Idle : ImportState
    data object Running : ImportState
    data class Done(val result: ImportResult) : ImportState
    /** [reason] is null when the cause is not one the user can act on. */
    data class Failed(val reason: String?) : ImportState
}

class LibraryViewModel(application: Application) : AndroidViewModel(application) {
    private val database = (application as MusicoreApplication).database

    val trackCount = database.musicDao().trackCount()
    val playlistCount = database.musicDao().playlistCount()

    var importState: ImportState by mutableStateOf(ImportState.Idle)
        private set

    fun importBackup(uri: Uri) {
        if (importState == ImportState.Running) return
        importState = ImportState.Running
        viewModelScope.launch {
            importState = try {
                val library = withContext(Dispatchers.IO) {
                    val app = getApplication<Application>()
                    val zip = app.contentResolver.openInputStream(uri) ?: throw IOException("No content at the picked file")
                    zip.use { MetrolistBackupReader(app.cacheDir).read(it) }
                }
                ImportState.Done(database.importDao().importLibrary(library))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("Musicore", "Backup import failed", e)
                ImportState.Failed((e as? InvalidBackupException)?.message)
            }
        }
    }
}
