package com.vldrzh.musicore.youtube

import com.vldrzh.musicore.data.Suggestion
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** A song as YouTube Music describes it. Search doesn't give the [year]. */
data class FoundSong(
    val videoId: String,
    val title: String,
    val artist: String,
    val channelId: String?,
    val album: String?,
    val albumId: String?,
    val year: Int?,
    val durationMs: Long?,
    /** Where the song stands on its album, when that is known. */
    val trackNumber: Int? = null,
)

/** An album with its songs in order, as YouTube Music's album page gives it. */
data class FoundAlbum(
    val browseId: String,
    val title: String,
    val artist: String,
    val channelId: String?,
    val year: Int?,
    val songs: List<FoundSong>,
)

/** An artist in search results, before the artist's page is read. [channelId] is the browse ID of the page. */
data class ArtistHit(val channelId: String, val name: String, val details: List<String>, val picture: String? = null)

/** An album in search results, before its page is read. */
data class AlbumHit(val browseId: String, val title: String, val details: List<String>, val picture: String? = null)

/**
 * Looks songs up the way YouTube Music's own website does, without an account or a key. The interface
 * isn't a public one and can change, so a missing detail is left out instead of failing the search.
 */
object YouTubeMusic {
    private const val ROW = "musicResponsiveListItemRenderer"
    private const val BASE = "https://music.youtube.com/youtubei/v1"

    /** Limits a search to songs, leaving out videos, albums and artists. */
    private const val SONGS_ONLY = "EgWKAQIIAWoKEAkQBRAKEAMQBA%3D%3D"

    private const val ALBUMS_ONLY = "EgWKAQIYAWoKEAkQBRAKEAMQBA%3D%3D"
    private const val ARTISTS_ONLY = "EgWKAQIgAWoKEAkQBRAKEAMQBA%3D%3D"

    private val ALBUM_SHELVES = setOf("albums", "singles & eps", "singles and eps", "singles")

    private val VIDEO_ID = Regex("[A-Za-z0-9_-]{11}")
    private val LINK_ID = Regex("""(?:youtube\.com/(?:watch\?(?:\S*&)?v=|shorts/|live/|embed/)|youtu\.be/)([A-Za-z0-9_-]{11})(?![A-Za-z0-9_-])""")
    private val DURATION = Regex("""(?:(\d+):)?(\d{1,2}):(\d{2})""")
    private val YEAR = Regex("""(?:19|20)\d{2}""")

    /** The song ID in a YouTube or YouTube Music link, also when an app shared it with text around it. */
    fun videoId(text: String): String? = LINK_ID.find(text)?.groupValues?.get(1)

    suspend fun search(query: String): List<FoundSong> =
        parseSearch(request("search", JSONObject().put("query", query).put("params", SONGS_ONLY)))

    /** The address of the cover, or of an artist's photo; null when YouTube Music doesn't have this music. */
    suspend fun picture(wanted: Suggestion.Outside): String? {
        val filter = when (wanted.kind) {
            Suggestion.Kind.SONG -> SONGS_ONLY
            Suggestion.Kind.ALBUM -> ALBUMS_ONLY
            Suggestion.Kind.ARTIST -> ARTISTS_ONLY
        }
        val query = listOfNotNull(wanted.artist, wanted.title).joinToString(" ")
        return Pictures.pick(wanted, parsePictures(request("search", JSONObject().put("query", query).put("params", filter))))
    }

    suspend fun searchAlbums(query: String): List<AlbumHit> =
        parseAlbumSearch(request("search", JSONObject().put("query", query).put("params", ALBUMS_ONLY)))

    suspend fun searchArtists(query: String): List<ArtistHit> =
        parseArtistSearch(request("search", JSONObject().put("query", query).put("params", ARTISTS_ONLY)))

    /**
     * The albums, singles and EPs on an artist's page. The page shows only the first few of each, so when a shelf has a
     * button for more, that page is read too.
     */
    suspend fun artistAlbums(channelId: String): List<AlbumHit> {
        val page = request("browse", JSONObject().put("browseId", channelId))
        val hits = mutableListOf<AlbumHit>()
        for (shelf in artistShelves(page)) {
            val more = shelf.more
            if (more == null) {
                hits += shelf.albums
                continue
            }
            val body = JSONObject().put("browseId", more.first)
            more.second?.let { body.put("params", it) }
            hits += parseAlbumGrid(request("browse", body)).ifEmpty { shelf.albums }
        }
        return hits.distinctBy { it.browseId }
    }

    /** The album that best fits the title and artist, with all its songs; null when YouTube Music has none. */
    suspend fun findAlbum(title: String, artist: String?): FoundAlbum? {
        val query = listOfNotNull(artist, title).joinToString(" ")
        val hits = parseAlbumSearch(request("search", JSONObject().put("query", query).put("params", ALBUMS_ONLY)))
        val hit = pickAlbum(hits, title, artist) ?: return null
        return album(hit.browseId)
    }

    suspend fun album(browseId: String): FoundAlbum? =
        parseAlbum(request("browse", JSONObject().put("browseId", browseId)), browseId)

    /** The song with this ID, or null when YouTube Music doesn't have it. */
    suspend fun song(videoId: String): FoundSong? {
        require(VIDEO_ID.matches(videoId))
        return parseSong(request("next", JSONObject().put("videoId", videoId)), videoId)
    }

    private suspend fun request(path: String, body: JSONObject): String = runInterruptible(Dispatchers.IO) {
        val client = JSONObject().put("clientName", "WEB_REMIX").put("clientVersion", "1.20261201.01.00").put("hl", "en")
        body.put("context", JSONObject().put("client", client))
        val connection = URL("$BASE/$path?prettyPrint=false").openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 15_000
            connection.readTimeout = 20_000
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            // Android's own name gets search results without the links that identify artists and albums.
            connection.setRequestProperty("User-Agent", "Mozilla/5.0")
            connection.outputStream.use { it.write(body.toString().toByteArray()) }
            if (connection.responseCode != 200) throw IOException("YouTube Music answered with error ${connection.responseCode}")
            connection.inputStream.use { it.readBytes().decodeToString() }
        } finally {
            connection.disconnect()
        }
    }

    fun parseSearch(text: String): List<FoundSong> = all(text, ROW).mapNotNull { item ->
        song(item.optJSONObject("playlistItemData")?.optString("videoId"), item.column(0), item.column(1))
    }.distinctBy { it.videoId }

    fun parseAlbumSearch(text: String): List<AlbumHit> = all(text, ROW).mapNotNull { item ->
        val id = item.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")?.optString("browseId")
        val title = item.column(0).joinToString("") { it.text }.trim()
        if (id == null || !id.startsWith("MPRE") || title.isEmpty()) return@mapNotNull null
        AlbumHit(id, title, item.column(1).map { it.text.trim() }, pictureOf(item))
    }.distinctBy { it.browseId }

    fun parseArtistSearch(text: String): List<ArtistHit> = all(text, ROW).mapNotNull { item ->
        val id = item.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")?.optString("browseId")
        val name = item.column(0).joinToString("") { it.text }.trim()
        if (id == null || !id.startsWith("UC") || name.isEmpty()) return@mapNotNull null
        ArtistHit(id, name, item.column(1).map { it.text.trim() }.filter { it.isNotEmpty() && it != "•" }, pictureOf(item))
    }.distinctBy { it.channelId }

    /** An album shelf of an artist page: what it shows, and where the full list is (browse ID and parameters). */
    class ArtistShelf(val albums: List<AlbumHit>, val more: Pair<String, String?>?)

    fun artistShelves(text: String): List<ArtistShelf> = all(text, "musicCarouselShelfRenderer").mapNotNull { shelf ->
        val header = shelf.optJSONObject("header")?.optJSONObject("musicCarouselShelfBasicHeaderRenderer") ?: return@mapNotNull null
        val title = header.optJSONObject("title").runs().joinToString("") { it.text }.trim().lowercase()
        if (title !in ALBUM_SHELVES) return@mapNotNull null
        val endpoint = header.optJSONObject("moreContentButton")?.optJSONObject("buttonRenderer")
            ?.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")
        val more = endpoint?.optString("browseId")?.takeIf { it.isNotEmpty() }?.let { it to endpoint.optString("params").ifEmpty { null } }
        ArtistShelf(parseAlbumGrid(shelf), more)
    }

    /** Every album tile in [root], in the shelf of an artist page or in the grid behind its "more" button. */
    private fun parseAlbumGrid(root: Any): List<AlbumHit> = all(root, "musicTwoRowItemRenderer").mapNotNull { item ->
        val id = item.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")?.optString("browseId")
        val title = item.optJSONObject("title").runs().joinToString("") { it.text }.trim()
        if (id == null || !id.startsWith("MPRE") || title.isEmpty()) return@mapNotNull null
        AlbumHit(id, title, item.optJSONObject("subtitle").runs().map { it.text.trim() }, pictureOf(item))
    }.distinctBy { it.browseId }

    private fun parseAlbumGrid(text: String): List<AlbumHit> = parseAlbumGrid(parse(text))

    /** The hit with this title, preferring one by the artist; failing that, the first hit. */
    fun pickAlbum(hits: List<AlbumHit>, title: String, artist: String?): AlbumHit? {
        val sameTitle = hits.filter { it.title.equals(title.trim(), ignoreCase = true) }
        return sameTitle.firstOrNull { hit -> artist != null && hit.details.any { it.equals(artist.trim(), ignoreCase = true) } }
            ?: sameTitle.firstOrNull() ?: hits.firstOrNull()
    }

    /** Reads an album page: the header says who made it, the rows are the songs. */
    fun parseAlbum(text: String, browseId: String): FoundAlbum? {
        val header = all(text, "musicResponsiveHeaderRenderer").firstOrNull() ?: all(text, "musicDetailHeaderRenderer").firstOrNull() ?: return null
        val title = header.optJSONObject("title").runs().joinToString("") { it.text }.trim()
        val strapline = header.optJSONObject("straplineTextOne").runs()
        val details = strapline + header.optJSONObject("subtitle").runs() + header.optJSONObject("secondSubtitle").runs()
        val artist = details.firstOrNull { it.link?.startsWith("UC") == true } ?: strapline.firstOrNull()
        if (title.isEmpty() || artist == null) return null
        val year = details.firstNotNullOfOrNull { run -> run.text.trim().takeIf { YEAR.matches(it) }?.toInt() }
        val rows = all(text, ROW).filter { it.optJSONObject("playlistItemData")?.optString("videoId").orEmpty().let(VIDEO_ID::matches) }
        val songs = rows.mapIndexedNotNull { index, row ->
            val videoId = row.optJSONObject("playlistItemData")!!.optString("videoId")
            val name = row.column(0).joinToString("") { it.text }.trim()
            if (name.isEmpty()) return@mapIndexedNotNull null
            // On a compilation the rows name their own artists.
            val own = row.column(1).firstOrNull { it.link?.startsWith("UC") == true }
            val length = row.optJSONArray("fixedColumns")?.optJSONObject(0)
                ?.optJSONObject("musicResponsiveListItemFixedColumnRenderer")?.optJSONObject("text").runs().firstOrNull()?.let { duration(it.text) }
            FoundSong(
                videoId = videoId,
                title = name,
                artist = (own ?: artist).text.trim(),
                channelId = (own ?: artist).link?.takeIf { it.startsWith("UC") },
                album = title,
                albumId = browseId,
                year = year,
                durationMs = length,
                trackNumber = index + 1,
            )
        }.distinctBy { it.videoId }
        if (songs.isEmpty()) return null
        return FoundAlbum(browseId, title, artist.text.trim(), artist.link?.takeIf { it.startsWith("UC") }, year, songs)
    }

    fun parsePictures(text: String): List<FoundPicture> = all(text, ROW).mapNotNull { item ->
        val pictures = item.optJSONObject("thumbnail")?.optJSONObject("musicThumbnailRenderer")?.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
        // The largest comes last.
        val address = pictures?.optJSONObject(pictures.length() - 1)?.optString("url")?.let(Pictures::large)
        val title = item.column(0).joinToString("") { it.text }.trim()
        if (title.isEmpty() || address == null || !Pictures.isAddress(address)) return@mapNotNull null
        FoundPicture(title, item.column(1).map { it.text.trim() }, address)
    }

    /** The largest picture of a search row or album tile, if it has one from YouTube's own picture servers. */
    private fun pictureOf(item: JSONObject): String? {
        val renderer = (item.optJSONObject("thumbnail") ?: item.optJSONObject("thumbnailRenderer"))?.optJSONObject("musicThumbnailRenderer")
        val pictures = renderer?.optJSONObject("thumbnail")?.optJSONArray("thumbnails") ?: return null
        // The largest comes last.
        return pictures.optJSONObject(pictures.length() - 1)?.optString("url")?.let(Pictures::large)?.takeIf(Pictures::isAddress)
    }

    /** The texts in one column of a search result: the title, then the details. */
    private fun JSONObject.column(index: Int): List<Run> =
        optJSONArray("flexColumns")?.optJSONObject(index)?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")?.optJSONObject("text").runs()

    fun parseSong(text: String, videoId: String): FoundSong? =
        all(text, "playlistPanelVideoRenderer").firstOrNull { it.optString("videoId") == videoId }?.let { item ->
            song(videoId, item.optJSONObject("title").runs(), item.optJSONObject("longBylineText").runs())
                ?.copy(durationMs = item.optJSONObject("lengthText").runs().firstOrNull()?.let { duration(it.text) })
        }

    /** [details] reads "Artist, Artist • Album • 5:55" or "Artist • Album • 1975", with links on the names. */
    private fun song(videoId: String?, title: List<Run>, details: List<Run>): FoundSong? {
        val name = title.joinToString("") { it.text }.trim()
        // Like the rest of the library, a song belongs to the artist named first.
        val artist = details.firstOrNull { it.link?.startsWith("UC") == true } ?: details.firstOrNull()
        if (videoId == null || !VIDEO_ID.matches(videoId) || name.isEmpty() || artist == null) return null
        val album = details.firstOrNull { it.link?.startsWith("MPRE") == true }
        val plain = details.drop(1).filter { it.link == null }.map { it.text.trim() }
        return FoundSong(
            videoId = videoId,
            title = name,
            artist = artist.text.trim(),
            channelId = artist.link?.takeIf { it.startsWith("UC") },
            album = album?.text?.trim(),
            albumId = album?.link,
            year = plain.firstOrNull { YEAR.matches(it) }?.toInt(),
            durationMs = plain.firstNotNullOfOrNull(::duration),
        )
    }

    private fun duration(text: String): Long? = DURATION.matchEntire(text.trim())?.let { match ->
        val (hours, minutes, seconds) = match.destructured
        ((hours.toLongOrNull() ?: 0) * 3600 + minutes.toLong() * 60 + seconds.toLong()) * 1000
    }

    private class Run(val text: String, val link: String?)

    private fun JSONObject?.runs(): List<Run> {
        val runs = this?.optJSONArray("runs") ?: return emptyList()
        return (0 until runs.length()).mapNotNull { runs.optJSONObject(it) }.map { run ->
            val link = run.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")?.optString("browseId")
            Run(run.optString("text"), link?.ifEmpty { null })
        }
    }

    /** Every [name] object, wherever it is: the layout around them changes more often than they do. */
    private fun all(text: String, name: String): List<JSONObject> = all(parse(text), name)

    private fun parse(text: String): JSONObject = try {
        JSONObject(text)
    } catch (e: JSONException) {
        throw IOException("YouTube Music sent an answer Musicore can't read", e)
    }

    private fun all(root: Any, name: String): List<JSONObject> {
        val found = mutableListOf<JSONObject>()
        fun walk(value: Any?) {
            when (value) {
                is JSONObject -> value.keys().forEach { key ->
                    val child = value.opt(key)
                    if (key == name && child is JSONObject) found += child else walk(child)
                }
                is JSONArray -> for (i in 0 until value.length()) walk(value.opt(i))
            }
        }
        walk(root)
        return found
    }
}
