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
import com.vldrzh.musicore.assistant.ChangeException
import com.vldrzh.musicore.assistant.ChangeSet
import com.vldrzh.musicore.assistant.Library
import com.vldrzh.musicore.assistant.LibraryChangedException
import com.vldrzh.musicore.data.ImportResult
import com.vldrzh.musicore.data.LibraryGroup
import com.vldrzh.musicore.data.LibrarySong
import com.vldrzh.musicore.data.SongTag
import com.vldrzh.musicore.data.TagKind
import com.vldrzh.musicore.manage.Edit
import com.vldrzh.musicore.manage.LibraryManager
import com.vldrzh.musicore.metrolist.InvalidBackupException
import com.vldrzh.musicore.ui.Place
import com.vldrzh.musicore.metrolist.MetrolistBackupReader
import com.vldrzh.musicore.takeout.TakeoutReader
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
    private val manager = LibraryManager(database.assistantDao(), dao)
    private val prefs = application.getSharedPreferences("ui", Context.MODE_PRIVATE)

    // Null until the first read, so that screens don't flash their empty state.
    val playlists: StateFlow<List<LibraryGroup>?> = dao.playlists().shared()
    val artists: StateFlow<List<LibraryGroup>?> = dao.artists().shared()
    val moods: StateFlow<List<LibraryGroup>?> = dao.tags(TagKind.MOOD).shared()
    val genres: StateFlow<List<LibraryGroup>?> = dao.tags(TagKind.GENRE).shared()
    val albums: StateFlow<List<LibraryGroup>?> = dao.albums().shared()
    val songs: StateFlow<List<LibrarySong>?> = dao.songs().shared()
    val savedSongs: StateFlow<List<LibrarySong>?> = dao.savedSongs().shared()

    val trackCount = database.musicDao().trackCount()

    fun playlistSongs(id: Long) = dao.playlistSongs(id)
    fun artistSongs(id: Long) = dao.artistSongs(id)
    fun tagSongs(id: Long) = dao.tagSongs(id)
    fun albumSongs(id: Long) = dao.albumSongs(id)

    fun createCollection(name: String) {
        viewModelScope.launch { dao.createPlaylist(name.trim()) }
    }

    /** Makes an empty collection inside [parent], and hands [done] a function that takes it away again. */
    fun createSubCollection(parent: Long, name: String, done: (undo: () -> Unit) -> Unit) {
        viewModelScope.launch {
            val id = dao.createPlaylist(name.trim(), parent)
            done { viewModelScope.launch { dao.deletePlaylists(listOf(id)) } }
        }
    }

    /** Deletes collections, keeping their songs, and hands [done] a function that brings them back. */
    fun deleteCollections(ids: List<Long>, done: (undo: () -> Unit) -> Unit) {
        viewModelScope.launch {
            val gone = dao.deletePlaylists(ids)
            done { viewModelScope.launch { dao.restorePlaylists(gone) } }
        }
    }

    /**
     * Makes an edit by hand: [plan] works out what to change from the library as it is (see
     * [com.vldrzh.musicore.manage.LibraryEdits]) and it is written all or nothing. [done] gets a function that takes
     * the edit back; [failed] gets what to tell the user if the edit, or its undo, can't be made.
     */
    fun edit(
        plan: (Library) -> ChangeSet,
        failed: (String) -> Unit,
        /** Genres or moods (kind, name) that this edit deletes, renames or merges away, which the AI then doesn't write again. */
        retired: List<Pair<String, String>> = emptyList(),
        done: (undo: () -> Unit) -> Unit,
    ) = run(failed, done) { manager.edit(retired, plan) }

    /** Like [deleteCollections], but for any failure it calls [failed]. */
    fun deleteCollectionsEdit(ids: List<Long>, failed: (String) -> Unit, done: (undo: () -> Unit) -> Unit) = run(failed, done) { manager.deleteCollections(ids) }

    private fun run(failed: (String) -> Unit, done: (undo: () -> Unit) -> Unit, make: suspend () -> Edit) {
        viewModelScope.launch {
            try {
                val edit = make()
                done { viewModelScope.launch { attempt(failed) { edit.undo() } } }
            } catch (e: ChangeException) {
                failed(e.message.orEmpty())
            } catch (_: LibraryChangedException) {
                failed(getApplication<Application>().getString(R.string.edit_changed))
            }
        }
    }

    private suspend fun attempt(failed: (String) -> Unit, block: suspend () -> Unit) {
        try {
            block()
        } catch (_: LibraryChangedException) {
            failed(getApplication<Application>().getString(R.string.edit_changed))
        }
    }

    /**
     * Puts every song of the chosen collections, albums, artists, moods and genres in Saved. [done] gets how many
     * were new, and a function that takes just those out again, or null if there were none.
     */
    fun saveGroups(groups: List<Pair<Place, Long>>, done: (added: Int, undo: (() -> Unit)?) -> Unit) {
        viewModelScope.launch {
            val ids = mutableSetOf<Long>()
            for ((place, group) in groups.groupBy({ it.first }, { it.second })) {
                for (chunk in group.chunked(500)) {
                    ids += when (place) {
                        Place.PLAYLIST -> dao.playlistTrackIds(chunk)
                        Place.ALBUM -> dao.albumTrackIds(chunk)
                        Place.ARTIST -> dao.artistTrackIds(chunk)
                        Place.MOOD, Place.GENRE -> dao.tagTrackIds(chunk)
                        else -> emptyList()
                    }
                }
            }
            val fresh = ids.chunked(500).flatMap { dao.unsaved(it) }
            fresh.chunked(500).forEach { dao.setLiked(it, true) }
            val undo: (() -> Unit)? = if (fresh.isEmpty()) null else ({
                viewModelScope.launch { fresh.chunked(500).forEach { dao.setLiked(it, false) } }
            })
            done(fresh.size, undo)
        }
    }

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

    fun importTakeout(uri: Uri) {
        if (importState == ImportState.Running) return
        importState = ImportState.Running
        viewModelScope.launch {
            importState = try {
                val takeout = withContext(Dispatchers.IO) {
                    val app = getApplication<Application>()
                    val zip = app.contentResolver.openInputStream(uri) ?: throw IOException("No content at the picked file")
                    zip.use { TakeoutReader().read(it) }
                }
                ImportState.Done(database.importDao().importLibrary(takeout.library, likesAreComplete = false))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("Musicore", "Takeout import failed", e)
                ImportState.Failed((e as? InvalidBackupException)?.message)
            }
        }
    }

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
