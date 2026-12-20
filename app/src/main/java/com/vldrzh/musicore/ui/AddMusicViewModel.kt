package com.vldrzh.musicore.ui

import android.app.Application
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.vldrzh.musicore.MusicoreApplication
import com.vldrzh.musicore.youtube.FoundSong
import com.vldrzh.musicore.youtube.YouTubeMusic
import java.io.IOException
import com.vldrzh.musicore.data.albumKey
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

sealed interface SearchState {
    data object Idle : SearchState
    data object Searching : SearchState
    data class Found(val songs: List<FoundSong>) : SearchState
    data object Failed : SearchState
}

/** What the user fills in before a song is added. */
data class SongDraft(
    /** Null when the user types everything in, starting from a link. */
    val found: FoundSong? = null,
    val link: String = "",
    val title: String = found?.title.orEmpty(),
    val artist: String = found?.artist.orEmpty(),
    val album: String = found?.album.orEmpty(),
    val tags: TagDraft = TagDraft(),
    val liked: Boolean = false,
) {
    val videoId: String? get() = found?.videoId ?: YouTubeMusic.videoId(link)
    val complete: Boolean get() = videoId != null && title.isNotBlank() && artist.isNotBlank()

    fun toSong(videoId: String): FoundSong {
        val name = album.trim()
        // IDs from YouTube Music belong to the names it gave, not to what the user changed them to.
        val sameArtist = artist.trim() == found?.artist
        val sameAlbum = sameArtist && name == found.album
        return FoundSong(
            videoId = videoId,
            title = title.trim(),
            artist = artist.trim(),
            channelId = found?.channelId.takeIf { sameArtist },
            album = name.ifEmpty { null },
            albumId = found?.albumId.takeIf { sameAlbum },
            year = found?.year.takeIf { sameAlbum },
            durationMs = found?.durationMs,
        )
    }
}

class AddMusicViewModel(application: Application) : AndroidViewModel(application) {
    private val dao = (application as MusicoreApplication).database.addDao()

    val videoIds = dao.videoIds()
    val genres = dao.genres()
    val albumKeys = dao.albumKeys().map { keys ->
        keys.map { key -> key.substringBefore('\u001f').let { albumKey(it, key.substringAfter('\u001f')) } }.toHashSet()
    }

    /** Albums added from a card, by [albumKey]. Their names on YouTube Music may differ slightly from the assistant's. */
    var addedAlbums by mutableStateOf(emptySet<String>())
        private set

    var query by mutableStateOf("")
    var search: SearchState by mutableStateOf(SearchState.Idle)
        private set
    var draft by mutableStateOf(SongDraft())

    private var searching: Job? = null
    private var adding = false

    fun startOver() {
        searching?.cancel()
        query = ""
        search = SearchState.Idle
    }

    /** Looks for the typed words, or for the one song a pasted link points to. */
    fun search() {
        val text = query.trim()
        if (text.isEmpty()) return
        searching?.cancel()
        search = SearchState.Searching
        searching = viewModelScope.launch {
            search = try {
                val id = YouTubeMusic.videoId(text)
                SearchState.Found(if (id == null) YouTubeMusic.search(text) else listOfNotNull(YouTubeMusic.song(id)))
            } catch (e: IOException) {
                Log.w("Musicore", "YouTube Music search failed", e)
                SearchState.Failed
            }
        }
    }

    fun pick(song: FoundSong) {
        draft = SongDraft(song)
        if (song.year != null) return
        viewModelScope.launch {
            val year = try {
                YouTubeMusic.song(song.videoId)?.year
            } catch (e: IOException) {
                null // The song is fine without its year.
            }
            if (draft.found == song) draft = draft.copy(found = song.copy(year = year))
        }
    }

    /** A blank form, with the link filled in when the user searched for one. */
    fun typeIn() {
        draft = SongDraft(link = query.trim().takeIf { YouTubeMusic.videoId(it) != null }.orEmpty())
    }

    /** Adds a song the assistant suggested, with no tags yet. Like [add], it tells [done] how to undo it. */
    fun addSuggested(song: FoundSong, done: (undo: (() -> Unit)?) -> Unit) {
        viewModelScope.launch {
            val id = dao.add(song, emptyList(), emptyList(), liked = false)
            done(if (id == null) null else ({ viewModelScope.launch { dao.remove(id) } }))
        }
    }

    /**
     * Adds every song of an album to the library, so that it shows in Albums. Looks the album up by [browseId], or by
     * title and artist when there is none. [done] gets how many songs were new, or null when YouTube Music doesn't
     * have the album or can't be reached, with a function that takes the added songs out again.
     */
    fun addAlbum(browseId: String?, title: String, artist: String?, done: (added: Int?, undo: (() -> Unit)?) -> Unit) {
        viewModelScope.launch {
            val album = try {
                if (browseId != null) YouTubeMusic.album(browseId) else YouTubeMusic.findAlbum(title, artist)
            } catch (e: IOException) {
                Log.w("Musicore", "YouTube Music album lookup failed", e)
                null
            }
            if (album == null) {
                done(null, null)
                return@launch
            }
            val ids = dao.addAlbum(album, liked = false)
            val key = albumKey(title, artist.orEmpty())
            addedAlbums += key
            done(
                ids.size,
                if (ids.isEmpty()) null else ({
                    addedAlbums -= key
                    viewModelScope.launch { ids.forEach { dao.remove(it) } }
                }),
            )
        }
    }

    /** Calls [done] with a function that takes the song out again, or with null if the library already had it. */
    fun add(done: (undo: (() -> Unit)?) -> Unit) {
        val ready = draft
        val tags = ready.tags.withTypedGenres()
        val videoId = ready.videoId ?: return
        if (adding) return
        adding = true
        viewModelScope.launch {
            try {
                val id = dao.add(ready.toSong(videoId), tags.genres, tags.moods, ready.liked)
                done(if (id == null) null else ({ viewModelScope.launch { dao.remove(id) } }))
            } finally {
                adding = false
            }
        }
    }
}
