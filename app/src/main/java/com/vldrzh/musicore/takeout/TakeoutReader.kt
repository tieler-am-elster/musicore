package com.vldrzh.musicore.takeout

import android.util.JsonReader
import android.util.JsonToken
import com.vldrzh.musicore.metrolist.InvalidBackupException
import com.vldrzh.musicore.metrolist.MetrolistLibrary
import java.io.InputStream
import java.io.InputStreamReader
import java.util.zip.ZipException
import java.util.zip.ZipInputStream

/** What a Takeout zip yielded, besides the library itself. */
data class TakeoutLibrary(
    val library: MetrolistLibrary,
    /** Playlist songs that are in neither the library file nor the music history, so they can't be added. */
    val unresolved: Int,
    /** Music history entries seen. Not imported yet. */
    val historyEntries: Int,
)

/**
 * Reads the YouTube Music part of a Google Takeout zip: the library songs file, the playlist files
 * (video IDs only) and, to name songs the library file lacks, the music watch history. Files are
 * recognised by their shape rather than their folder or header names, which Takeout translates.
 */
class TakeoutReader {

    fun read(zip: InputStream): TakeoutLibrary {
        val librarySongs = LinkedHashMap<String, MetrolistLibrary.Song>()
        val playlists = ArrayList<Pair<String, List<String>>>()
        val history = HashMap<String, MetrolistLibrary.Song>()
        var historyEntries = 0
        var liked = emptySet<String>()
        try {
            ZipInputStream(zip).use { entries ->
                while (true) {
                    val entry = entries.nextEntry ?: break
                    if (entry.isDirectory) continue
                    val name = entry.name.substringAfterLast('/')
                    when {
                        name.endsWith(".csv", ignoreCase = true) -> {
                            // The reader must not close the zip stream.
                            val rows = parseCsv(entries.readBytes().toString(Charsets.UTF_8))
                            val data = rows.drop(1).filter { it.isNotEmpty() && ID.matches(it[0]) }
                            when {
                                data.isEmpty() -> Unit
                                data.first().size >= 3 -> data.forEach { row -> song(row)?.let { librarySongs.putIfAbsent(it.videoId, it) } }
                                else -> {
                                    val title = playlistName(name)
                                    val ids = data.map { it[0] }.distinct()
                                    if (title in LIKED_NAMES) liked = liked + ids else playlists += title to ids
                                }
                            }
                        }
                        name.equals("watch-history.json", ignoreCase = true) ->
                            historyEntries += readHistory(JsonReader(InputStreamReader(NoClose(entries), Charsets.UTF_8)), history)
                    }
                }
            }
        } catch (e: ZipException) {
            throw InvalidBackupException("This zip file is damaged.", e)
        }
        if (librarySongs.isEmpty() && playlists.isEmpty() && liked.isEmpty()) {
            throw InvalidBackupException("This isn't a YouTube Music Takeout: it has no library songs or playlists inside.")
        }

        val songs = LinkedHashMap<String, MetrolistLibrary.Song>()
        librarySongs.values.forEach { songs[it.videoId] = it.copy(liked = it.videoId in liked) }
        var unresolved = 0
        val resolved = playlists.map { (title, ids) ->
            title to ids.filter { id ->
                val known = songs[id] ?: history[id]?.copy(liked = id in liked)?.also { songs[id] = it }
                if (known == null) unresolved++
                known != null
            }
        }
        // Liked songs outside the library file: keep them if the history knows them.
        liked.forEach { id -> if (id !in songs) history[id]?.let { songs[id] = it.copy(liked = true) } }
        return TakeoutLibrary(
            library = MetrolistLibrary(
                songs = songs.values.toList(),
                playlists = resolved.filter { it.second.isNotEmpty() }
                    .map { (title, ids) -> MetrolistLibrary.Playlist("takeout:$title", title, null, ids) },
            ),
            unresolved = unresolved,
            historyEntries = historyEntries,
        )
    }

    /** Takeout's library row: video ID, title, album, then one column per artist. */
    private fun song(row: List<String>): MetrolistLibrary.Song? {
        val title = row[1].trim().takeIf { it.isNotEmpty() } ?: return null
        val artist = row.drop(3).map { it.trim() }.firstOrNull { it.isNotEmpty() } ?: return null
        val album = row.getOrNull(2)?.trim()?.takeIf { it.isNotEmpty() }
        return MetrolistLibrary.Song(
            videoId = row[0],
            title = title,
            artist = MetrolistLibrary.Artist(artist, null),
            // Takeout has no album IDs; the title under the artist identifies it well enough.
            album = album?.let { MetrolistLibrary.Album("takeout:$artist:$it", it, null, MetrolistLibrary.Artist(artist, null)) },
            trackNumber = null,
            durationMs = null,
            liked = false,
        )
    }

    private fun playlistName(file: String): String {
        val base = file.removeSuffix(".csv").removeSuffix(".CSV")
        return base.replace(Regex("[- ]videos$", RegexOption.IGNORE_CASE), "").trim().ifEmpty { base }
    }

    /** Streams the history, keeping only YouTube Music entries that name a channel. Returns how many it saw. */
    private fun readHistory(json: JsonReader, into: MutableMap<String, MetrolistLibrary.Song>): Int {
        var seen = 0
        json.beginArray()
        while (json.hasNext()) {
            var header: String? = null
            var title: String? = null
            var url: String? = null
            var channel: String? = null
            var channelUrl: String? = null
            json.beginObject()
            while (json.hasNext()) {
                when (json.nextName()) {
                    "header" -> header = json.stringOrSkip()
                    "title" -> title = json.stringOrSkip()
                    "titleUrl" -> url = json.stringOrSkip()
                    "subtitles" -> if (json.peek() == JsonToken.BEGIN_ARRAY) {
                        json.beginArray()
                        while (json.hasNext()) {
                            json.beginObject()
                            var n: String? = null
                            var u: String? = null
                            while (json.hasNext()) when (json.nextName()) {
                                "name" -> n = json.stringOrSkip()
                                "url" -> u = json.stringOrSkip()
                                else -> json.skipValue()
                            }
                            json.endObject()
                            if (channel == null) { channel = n; channelUrl = u }
                        }
                        json.endArray()
                    } else json.skipValue()
                    else -> json.skipValue()
                }
            }
            json.endObject()
            if (header != "YouTube Music") continue
            seen++
            val id = url?.substringAfter("v=", "")?.substringBefore('&').orEmpty()
            if (!ID.matches(id) || id in into || title == null || channel == null) continue
            val artist = channel.removeSuffix(" - Topic")
            into[id] = MetrolistLibrary.Song(
                videoId = id,
                title = title.removePrefix("Watched ").trim(),
                artist = MetrolistLibrary.Artist(artist, channelUrl?.substringAfter("/channel/", "")?.takeIf { it.isNotEmpty() }),
                album = null, trackNumber = null, durationMs = null, liked = false,
            )
        }
        json.endArray()
        return seen
    }

    private fun JsonReader.stringOrSkip(): String? =
        if (peek() == JsonToken.STRING) nextString() else { skipValue(); null }

    /** Lets a reader consume a zip entry without closing the zip. */
    private class NoClose(private val inner: InputStream) : InputStream() {
        override fun read() = inner.read()
        override fun read(b: ByteArray, off: Int, len: Int) = inner.read(b, off, len)
        override fun close() {}
    }

    private companion object {
        val ID = Regex("[A-Za-z0-9_-]{11}")
        val LIKED_NAMES = setOf("Liked videos", "Liked music", "Liked Music", "Liked songs")
    }
}

/** Minimal RFC 4180 reader: quoted fields, doubled quotes, embedded newlines, optional BOM. */
internal fun parseCsv(text: String): List<List<String>> {
    val rows = ArrayList<List<String>>()
    var row = ArrayList<String>()
    val field = StringBuilder()
    var quoted = false
    var i = if (text.startsWith("\uFEFF")) 1 else 0
    while (i < text.length) {
        val c = text[i]
        when {
            quoted -> if (c == '"') {
                if (text.getOrNull(i + 1) == '"') { field.append('"'); i++ } else quoted = false
            } else field.append(c)
            c == '"' -> quoted = true
            c == ',' -> { row.add(field.toString()); field.setLength(0) }
            c == '\n' || c == '\r' -> {
                if (c == '\r' && text.getOrNull(i + 1) == '\n') i++
                row.add(field.toString()); field.setLength(0)
                rows.add(row); row = ArrayList()
            }
            else -> field.append(c)
        }
        i++
    }
    if (field.isNotEmpty() || row.isNotEmpty()) { row.add(field.toString()); rows.add(row) }
    return rows
}
