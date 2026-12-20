package com.vldrzh.musicore

import android.app.Application
import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.vldrzh.musicore.data.ImportResult
import com.vldrzh.musicore.data.LibraryGroup
import com.vldrzh.musicore.data.LibrarySong
import com.vldrzh.musicore.data.SongTag
import com.vldrzh.musicore.data.TagKind
import com.vldrzh.musicore.metrolist.InvalidBackupException
import com.vldrzh.musicore.metrolist.MetrolistBackupReader
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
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

    private val dao = database.libraryDao()
    private val prefs = application.getSharedPreferences("ui", Context.MODE_PRIVATE)

    // Null until the first read, so that screens don't flash their empty state.
    val playlists: StateFlow<List<LibraryGroup>?> = dao.playlists().shared()
    val artists: StateFlow<List<LibraryGroup>?> = dao.artists().shared()
    val moods: StateFlow<List<LibraryGroup>?> = dao.tags(TagKind.MOOD).shared()
    val genres: StateFlow<List<LibraryGroup>?> = dao.tags(TagKind.GENRE).shared()
    val songs: StateFlow<List<LibrarySong>?> = dao.songs().shared()
    val savedSongs: StateFlow<List<LibrarySong>?> = dao.savedSongs().shared()

    val trackCount = database.musicDao().trackCount()

    fun playlistSongs(id: Long) = dao.playlistSongs(id)
    fun artistSongs(id: Long) = dao.artistSongs(id)
    fun tagSongs(id: Long) = dao.tagSongs(id)

    fun setSaved(songs: List<LibrarySong>, saved: Boolean) {
        // SQLite limits how many values one statement takes.
        viewModelScope.launch { songs.map { it.id }.chunked(500).forEach { dao.setLiked(it, saved) } }
    }

    suspend fun songTags(id: Long): List<SongTag> = dao.songTags(id)

    fun setTags(id: Long, tags: List<SongTag>) {
        viewModelScope.launch { dao.setTags(id, tags) }
    }

    var player: Player by mutableStateOf(Player.entries.find { it.name == prefs.getString("player", null) } ?: Player.METROLIST)
        private set

    fun choosePlayer(value: Player) {
        player = value
        prefs.edit { putString("player", value.name) }
    }

    var importState: ImportState by mutableStateOf(ImportState.Idle)
        private set

    fun resetImport() {
        if (importState != ImportState.Running) importState = ImportState.Idle
    }

    private fun <T> Flow<T>.shared(): StateFlow<T?> = stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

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
