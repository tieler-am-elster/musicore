package com.vldrzh.musicore.youtube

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
)

/**
 * Looks songs up the way YouTube Music's own website does, without an account or a key. The interface
 * isn't a public one and can change, so a missing detail is left out instead of failing the search.
 */
object YouTubeMusic {
    private const val BASE = "https://music.youtube.com/youtubei/v1"

    /** Limits a search to songs, leaving out videos, albums and artists. */
    private const val SONGS_ONLY = "EgWKAQIIAWoKEAkQBRAKEAMQBA%3D%3D"

    private val VIDEO_ID = Regex("[A-Za-z0-9_-]{11}")
    private val LINK_ID = Regex("""(?:youtube\.com/(?:watch\?(?:\S*&)?v=|shorts/|live/|embed/)|youtu\.be/)([A-Za-z0-9_-]{11})(?![A-Za-z0-9_-])""")
    private val DURATION = Regex("""(?:(\d+):)?(\d{1,2}):(\d{2})""")
    private val YEAR = Regex("""(?:19|20)\d{2}""")

    /** The song ID in a YouTube or YouTube Music link, also when an app shared it with text around it. */
    fun videoId(text: String): String? = LINK_ID.find(text)?.groupValues?.get(1)

    suspend fun search(query: String): List<FoundSong> =
        parseSearch(request("search", JSONObject().put("query", query).put("params", SONGS_ONLY)))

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

    fun parseSearch(text: String): List<FoundSong> = all(text, "musicResponsiveListItemRenderer").mapNotNull { item ->
        val columns = item.optJSONArray("flexColumns") ?: return@mapNotNull null
        fun runs(index: Int) =
            columns.optJSONObject(index)?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")?.optJSONObject("text").runs()
        song(item.optJSONObject("playlistItemData")?.optString("videoId"), runs(0), runs(1))
    }.distinctBy { it.videoId }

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
    private fun all(text: String, name: String): List<JSONObject> {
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
        try {
            walk(JSONObject(text))
        } catch (e: JSONException) {
            throw IOException("YouTube Music sent an answer Musicore can't read", e)
        }
        return found
    }
}
