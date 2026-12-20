package com.vldrzh.musicore.assistant

import com.vldrzh.musicore.data.Album
import com.vldrzh.musicore.data.Artist
import com.vldrzh.musicore.data.Playlist
import com.vldrzh.musicore.data.PlaylistTrack
import com.vldrzh.musicore.data.TagKind
import com.vldrzh.musicore.data.Track
import com.vldrzh.musicore.data.TrackProfile
import java.text.Normalizer

/** A genre or mood of the song [trackId]. */
data class TagRow(val trackId: Long, val kind: String, val name: String, val origin: String)

/** The five scales a song is judged on, each from 1 to 5. */
enum class Scale(val of: (TrackProfile) -> Int, val set: (TrackProfile, Int) -> TrackProfile) {
    ENERGY(TrackProfile::energy, { p, v -> p.copy(energy = v) }),
    TEMPO(TrackProfile::tempo, { p, v -> p.copy(tempo = v) }),
    COMPLEXITY(TrackProfile::complexity, { p, v -> p.copy(complexity = v) }),
    VARIATION(TrackProfile::variation, { p, v -> p.copy(variation = v) }),
    DENSITY(TrackProfile::density, { p, v -> p.copy(density = v) });

    val key: String = name.lowercase()
}

/** Which songs to look for. Every condition that is set has to hold. */
data class Filter(
    val text: String? = null,
    /** Any of these. "rock" also finds "post-rock". */
    val genres: List<String> = emptyList(),
    /** Any of these. */
    val moods: List<String> = emptyList(),
    val artist: String? = null,
    val collection: Long? = null,
    val saved: Boolean? = null,
    val scales: Map<Scale, IntRange> = emptyMap(),
) {
    val isEmpty: Boolean get() = this == Filter()
}

/** [loose] is true when no song has all the words of the text, and these have only some of them. */
class Matches(val songs: List<Track>, val loose: Boolean)

/** The library as it is at one moment, held in memory for the time of one answer. */
class Library(
    tracks: List<Track>,
    artists: List<Artist>,
    albums: List<Album>,
    playlists: List<Playlist>,
    playlistTracks: List<PlaylistTrack>,
    tags: List<TagRow>,
    profiles: List<TrackProfile>,
    /** Genres and moods (kind, name) that the user deleted, which the AI must not write again. */
    val blockedTags: Set<Pair<String, String>> = emptySet(),
) {
    val songs: Map<Long, Track> = tracks.associateBy { it.id }
    /** Collections the user edited by hand. */
    val lockedCollections: Set<Long> = playlists.filter { it.locked }.map { it.id }.toSet()
    val artists: Map<Long, Artist> = artists.associateBy { it.id }
    val albums: Map<Long, Album> = albums.associateBy { it.id }
    val profiles: Map<Long, TrackProfile> = profiles.associateBy { it.trackId }
    val tags: Map<Long, List<TagRow>> = tags.groupBy { it.trackId }
    val songsByArtist: Map<Long, List<Track>> = tracks.groupBy { it.artistId }
    val songsByAlbum: Map<Long, List<Track>> = tracks.filter { it.albumId != null }.groupBy { it.albumId!! }

    /** The user's playlists, which the app calls collections, by ID. */
    val collections: Map<Long, CollectionState> = playlistTracks.groupBy { it.playlistId }.let { songs ->
        playlists.associate { list -> list.id to CollectionState(list.name, songs[list.id].orEmpty().sortedBy { it.position }.map { it.trackId }) }
    }

    private val searchable: Map<Long, String> by lazy {
        songs.mapValues { (id, song) ->
            val words = listOfNotNull(song.title, artistOf(song), song.albumId?.let { this.albums[it]?.title }, this.profiles[id]?.description)
            fold((words + names(id, TagKind.GENRE) + names(id, TagKind.MOOD)).joinToString(" "))
        }
    }

    fun artistOf(song: Track): String = artists[song.artistId]?.name.orEmpty()

    fun names(song: Long, kind: String): List<String> = tags[song].orEmpty().filter { it.kind == kind }.map { it.name }

    /** Names of genres or moods with their number of songs, the most used first. */
    fun common(songs: Collection<Long>, kind: String): List<Pair<String, Int>> =
        songs.flatMap { names(it, kind) }.groupingBy { it }.eachCount().toList().sortedWith(compareByDescending<Pair<String, Int>> { it.second }.thenBy { it.first })

    fun find(filter: Filter): Matches {
        val genres = filter.genres.map { " ${fold(it)} " }
        val moods = filter.moods.map(::fold)
        val artist = filter.artist?.let(::fold)
        val members = filter.collection?.let { collections[it]?.songs.orEmpty().toHashSet() }
        val candidates = songs.values.filter { song ->
            val profile = profiles[song.id]
            (members == null || song.id in members) &&
                (filter.saved == null || song.liked == filter.saved) &&
                (artist == null || fold(artistOf(song)).contains(artist)) &&
                (genres.isEmpty() || names(song.id, TagKind.GENRE).any { name -> genres.any { " ${fold(name)} ".contains(it) } }) &&
                (moods.isEmpty() || names(song.id, TagKind.MOOD).any { fold(it) in moods }) &&
                filter.scales.all { (scale, range) -> profile != null && scale.of(profile) in range }
        }
        val words = filter.text?.let(::fold)?.split(' ')?.filter { it.isNotEmpty() }.orEmpty()
        if (words.isEmpty()) return Matches(spread(candidates), loose = false)
        val hits = candidates.associateWith { song -> words.count { searchable.getValue(song.id).contains(it) } }
        val best = hits.values.maxOrNull() ?: 0
        if (best == 0) return Matches(emptyList(), loose = false)
        return Matches(spread(candidates.filter { hits[it] == best }), loose = best < words.size)
    }

    /** One song of each artist in turn, so that the first few results aren't all by the same one. */
    private fun spread(found: List<Track>): List<Track> {
        val turns = HashMap<Long, Int>()
        return found.map { song -> turns.merge(song.artistId, 1, Int::plus)!! to song }.sortedBy { it.first }.map { it.second }
    }

    fun artistNamed(name: String): Artist? = fold(name).let { wanted ->
        songsByArtist.keys.firstNotNullOfOrNull { id -> artists[id]?.takeIf { fold(it.name) == wanted } }
    }

    fun albumNamed(title: String, artist: Long): Album? =
        songsByAlbum.keys.firstNotNullOfOrNull { id -> albums[id]?.takeIf { it.artistId == artist && sameTitle(it.title, title) } }

    fun songNamed(title: String, artist: Long): Track? = songsByArtist[artist].orEmpty().find { sameTitle(it.title, title) }

    companion object {
        /** Lower case, without accents and punctuation, so that "Hiérophante" and "hierophante" are the same. */
        fun fold(text: String): String = Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD)
            .replace(MARKS, "").replace(NOT_WORD, " ").trim()

        /** Ignores additions such as "(Remastered)". */
        private fun sameTitle(a: String, b: String): Boolean {
            fun bare(title: String) = fold(title.replace(ADDITION, "")).ifEmpty { title.lowercase().trim() }
            return bare(a) == bare(b)
        }

        private val MARKS = Regex("\\p{Mn}+")
        private val NOT_WORD = Regex("[^\\p{L}\\p{N}]+")
        private val ADDITION = Regex("\\s*[(\\[][^)\\]]*[)\\]]")
    }
}
