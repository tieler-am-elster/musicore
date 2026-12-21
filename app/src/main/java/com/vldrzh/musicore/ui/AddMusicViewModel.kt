package com.vldrzh.musicore.ui

import android.app.Application
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.vldrzh.musicore.MusicoreApplication
import com.vldrzh.musicore.youtube.AlbumHit
import com.vldrzh.musicore.youtube.ArtistHit
import com.vldrzh.musicore.youtube.FoundAlbum
import com.vldrzh.musicore.youtube.FoundSong
import com.vldrzh.musicore.youtube.YouTubeMusic
import java.io.IOException
import com.vldrzh.musicore.R
import com.vldrzh.musicore.data.SongInfo
import com.vldrzh.musicore.data.SongSort
import com.vldrzh.musicore.data.albumKey
import com.vldrzh.musicore.sorting.AiTagger
import com.vldrzh.musicore.sorting.ModelException
import com.vldrzh.musicore.sorting.OpenRouter
import com.vldrzh.musicore.sorting.SortSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

sealed interface SearchState {
    data object Idle : SearchState
    data object Searching : SearchState
    data class Found(val songs: List<FoundSong>) : SearchState
    data class FoundAlbums(val albums: List<AlbumHit>) : SearchState
    data class FoundArtists(val artists: List<ArtistHit>) : SearchState
    data object Failed : SearchState
}

/** What a search looks for. */
enum class SearchKind { SONGS, ALBUMS, ARTISTS }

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

/** Where adding the selected songs stands. */
sealed interface BulkState {
    data object Idle : BulkState
    data object Working : BulkState
    data class Failed(val reason: String) : BulkState
}

class AddMusicViewModel(application: Application) : AndroidViewModel(application) {
    private val dao = (application as MusicoreApplication).database.addDao()
    private val sortDao = (application as MusicoreApplication).database.sortDao()
    private val settings = SortSettings(application)

    /** The songs picked from search results, in the order they were picked. They stay while the user searches for something else. */
    var selection by mutableStateOf(emptyList<FoundSong>())
        private set
    /** Albums and artists picked from search results, by their browse IDs; artists stand for all their albums. */
    var pickedAlbums by mutableStateOf(emptyList<AlbumHit>())
        private set
    var pickedArtists by mutableStateOf(emptyList<ArtistHit>())
        private set
    var bulk: BulkState by mutableStateOf(BulkState.Idle)
        private set
    var kind by mutableStateOf(SearchKind.SONGS)
        private set

    /** Switches what the search looks for and, when there are words to search, looks again. */
    fun showKind(next: SearchKind) {
        if (next == kind) return
        kind = next
        if (query.isBlank()) search = SearchState.Idle else search()
    }

    fun toggle(album: AlbumHit) {
        pickedAlbums = if (pickedAlbums.any { it.browseId == album.browseId }) pickedAlbums.filter { it.browseId != album.browseId } else pickedAlbums + album
        bulk = BulkState.Idle
    }

    fun toggle(artist: ArtistHit) {
        pickedArtists = if (pickedArtists.any { it.channelId == artist.channelId }) pickedArtists.filter { it.channelId != artist.channelId } else pickedArtists + artist
        bulk = BulkState.Idle
    }

    /** How many things are picked in the list that shows. */
    val pickedCount: Int get() = when (kind) {
        SearchKind.SONGS -> selection.size
        SearchKind.ALBUMS -> pickedAlbums.size
        SearchKind.ARTISTS -> pickedArtists.size
    }

    fun clearPicked() {
        when (kind) {
            SearchKind.SONGS -> clearSelection()
            SearchKind.ALBUMS -> pickedAlbums = emptyList()
            SearchKind.ARTISTS -> pickedArtists = emptyList()
        }
        bulk = BulkState.Idle
    }

    /** Adds what is picked in the list that shows; [done] is as in [addSelected]. */
    fun addPicked(sortWithAi: Boolean, done: (added: Int, sorted: Int, undo: (() -> Unit)?) -> Unit) {
        when (kind) {
            SearchKind.SONGS -> addSelected(sortWithAi, done)
            SearchKind.ALBUMS -> addPickedAlbums(sortWithAi, done)
            SearchKind.ARTISTS -> addPickedArtists(sortWithAi, done)
        }
    }

    private fun addPickedAlbums(sortWithAi: Boolean, done: (Int, Int, (() -> Unit)?) -> Unit) {
        val wanted = pickedAlbums
        runBulk(done, onDone = { pickedAlbums = emptyList() }) {
            val albums = wanted.mapNotNull { YouTubeMusic.album(it.browseId) }
            if (albums.isEmpty()) throw IOException("No album could be read")
            addSongs(albums, sortWithAi)
        }
    }

    /** An artist stands for the albums, singles and EPs on their YouTube Music page. */
    private fun addPickedArtists(sortWithAi: Boolean, done: (Int, Int, (() -> Unit)?) -> Unit) {
        val wanted = pickedArtists
        runBulk(done, onDone = { pickedArtists = emptyList() }) {
            val hits = wanted.flatMap { YouTubeMusic.artistAlbums(it.channelId) }.distinctBy { it.browseId }
            if (hits.isEmpty()) throw ModelException(getApplication<Application>().getString(R.string.artist_no_albums), retry = false)
            // One album that can't be read doesn't stop the others.
            val albums = hits.mapNotNull { try { YouTubeMusic.album(it.browseId) } catch (e: IOException) { null } }
            if (albums.isEmpty()) throw IOException("No album could be read")
            addSongs(albums, sortWithAi)
        }
    }

    /** What a bulk add gave: the IDs of the songs added and how many the AI sorted. */
    private class Added(val ids: List<Long>, val sorted: Int)

    private fun runBulk(done: (Int, Int, (() -> Unit)?) -> Unit, onDone: () -> Unit, work: suspend () -> Added) {
        if (bulk == BulkState.Working) return
        bulk = BulkState.Working
        viewModelScope.launch {
            try {
                val result = work()
                onDone()
                bulk = BulkState.Idle
                done(result.ids.size, result.sorted, if (result.ids.isEmpty()) null else ({
                    viewModelScope.launch { result.ids.forEach { dao.remove(it) } }
                }))
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                Log.w("Musicore", "Adding music failed", e)
                bulk = BulkState.Failed(reasonOf(e))
            }
        }
    }

    /**
     * Adds the songs of [albums] the library lacks. With [sortWithAi] the model first gives them genres, moods and
     * scales, so a failure of the model adds nothing.
     */
    private suspend fun addSongs(albums: List<FoundAlbum>, sortWithAi: Boolean): Added {
        val have = dao.videoIds().first().toHashSet()
        val fresh = albums.flatMap { it.songs }.filter { it.videoId !in have }.distinctBy { it.videoId }
        val sorts = if (sortWithAi && fresh.isNotEmpty()) askModel(fresh.mapIndexed { i, s -> SongInfo(i.toLong(), s.title, s.artist, s.album, s.year) }) else emptyMap()
        val ids = fresh.map { dao.add(it, emptyList(), emptyList(), liked = false) }
        sortDao.save(ids.mapIndexedNotNull { i, id -> id?.let { sorts[i.toLong()]?.let { sort -> id to sort } } }.toMap(), settings.model)
        addedAlbums += albums.map { albumKey(it.title, it.artist) }
        return Added(ids.filterNotNull(), ids.indices.count { ids[it] != null && sorts.containsKey(it.toLong()) })
    }

    /** True while the AI writes the tags for the song in the form. */
    var writingTags by mutableStateOf(false)
        private set
    var tagProblem: String? by mutableStateOf(null)
        private set

    fun toggle(song: FoundSong) {
        selection = if (selection.any { it.videoId == song.videoId }) selection.filter { it.videoId != song.videoId } else selection + song
        bulk = BulkState.Idle
    }

    fun clearSelection() {
        selection = emptyList()
        bulk = BulkState.Idle
    }

    /**
     * Adds the selected songs the library lacks. With [sortWithAi] the model first gives each its genres, moods and scales,
     * so a failure of the model adds nothing and the selection stays. [done] gets how many were added, how many of those
     * the AI sorted, and a function that takes them out again, or null if all were in the library already.
     */
    fun addSelected(sortWithAi: Boolean, done: (added: Int, sorted: Int, undo: (() -> Unit)?) -> Unit) {
        if (bulk == BulkState.Working || selection.isEmpty()) return
        bulk = BulkState.Working
        viewModelScope.launch {
            try {
                val have = dao.videoIds().first().toHashSet()
                val fresh = selection.filter { it.videoId !in have }.distinctBy { it.videoId }
                val sorts = if (sortWithAi && fresh.isNotEmpty()) askModel(fresh.mapIndexed { i, s -> SongInfo(i.toLong(), s.title, s.artist, s.album, s.year) }) else emptyMap()
                val ids = fresh.map { dao.add(it, emptyList(), emptyList(), liked = false) }
                val added = ids.filterNotNull()
                sortDao.save(ids.mapIndexedNotNull { i, id -> id?.let { sorts[i.toLong()]?.let { sort -> id to sort } } }.toMap(), settings.model)
                selection = emptyList()
                bulk = BulkState.Idle
                done(added.size, ids.indices.count { ids[it] != null && sorts.containsKey(it.toLong()) }, if (added.isEmpty()) null else ({
                    viewModelScope.launch { added.forEach { dao.remove(it) } }
                }))
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                Log.w("Musicore", "Adding the selected songs failed", e)
                bulk = BulkState.Failed(reasonOf(e))
            }
        }
    }

    /** Has the AI fill in genres and moods for a song, for the user to look over; [done] gets them, or null after a failure. */
    fun writeTags(title: String, artist: String, album: String, done: (genres: List<String>, moods: List<String>) -> Unit) {
        if (writingTags) return
        writingTags = true
        tagProblem = null
        viewModelScope.launch {
            try {
                val info = SongInfo(0, title.trim(), artist.trim(), album.trim().ifEmpty { null }, null)
                val sort = askModel(listOf(info))[0L]
                if (sort == null) tagProblem = getApplication<Application>().getString(R.string.ai_tags_failed) else done(sort.genres, sort.moods)
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                Log.w("Musicore", "Writing tags failed", e)
                tagProblem = reasonOf(e)
            } finally {
                writingTags = false
            }
        }
    }

    private suspend fun askModel(songs: List<SongInfo>): Map<Long, SongSort> {
        val key = settings.apiKey ?: throw ModelException(getApplication<Application>().getString(R.string.key_missing), retry = false)
        return AiTagger.tag(OpenRouter(key, settings.model), songs, sortDao.commonGenres(80))
    }

    private fun reasonOf(e: IOException) = (e as? ModelException)?.message ?: getApplication<Application>().getString(R.string.no_connection)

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

    /** A new visit to Add music: nothing searched, nothing selected. */
    fun startOver() {
        clearSearch()
        clearSelection()
        pickedAlbums = emptyList()
        pickedArtists = emptyList()
    }

    /** Empties the search, keeping the selected songs. */
    fun clearSearch() {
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
                // A pasted link is always one song.
                if (id != null) {
                    kind = SearchKind.SONGS
                    SearchState.Found(listOfNotNull(YouTubeMusic.song(id)))
                } else when (kind) {
                    SearchKind.SONGS -> SearchState.Found(YouTubeMusic.search(text))
                    SearchKind.ALBUMS -> SearchState.FoundAlbums(YouTubeMusic.searchAlbums(text))
                    SearchKind.ARTISTS -> SearchState.FoundArtists(YouTubeMusic.searchArtists(text))
                }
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
