package com.vldrzh.musicore.data

import com.vldrzh.musicore.youtube.Pictures
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * Something the assistant suggests. [coverId] is the video ID of one of its songs, whose image stands
 * in as the cover; nothing but IDs and text is stored, so a model can write one in a few lines.
 */
sealed interface Suggestion {
    val coverId: String?

    /** Why the assistant picked it, in a sentence or two. */
    val reason: String?

    data class Song(
        val videoId: String,
        val title: String,
        val artist: String,
        val album: String? = null,
        val durationMs: Long? = null,
        override val reason: String? = null,
    ) : Suggestion {
        override val coverId: String get() = videoId
    }

    data class Album(
        val title: String,
        val artist: String,
        override val coverId: String? = null,
        val year: Int? = null,
        override val reason: String? = null,
    ) : Suggestion

    data class Artist(
        val name: String,
        override val coverId: String? = null,
        /** YouTube Music channel ID, for a link to the artist's page. */
        val channelId: String? = null,
        override val reason: String? = null,
    ) : Suggestion

    /**
     * Music that isn't in the library, known only by name. The model may be wrong about it, so it has no
     * ID, and its card opens a search. [title] is null for an artist. [picture] is the address of its
     * cover, once YouTube Music was asked for it.
     */
    data class Outside(
        val kind: Kind,
        val artist: String,
        val title: String? = null,
        val year: Int? = null,
        override val reason: String? = null,
        val picture: String? = null,
    ) : Suggestion {
        override val coverId: String? get() = null
    }

    enum class Kind { SONG, ALBUM, ARTIST }
}

/** One part of an assistant reply, in the order it is shown. */
sealed interface ReplyBlock {
    val suggestions: List<Suggestion>
        get() = when (this) {
            is Text -> emptyList()
            is One -> listOf(suggestion)
            is Carousel -> items
        }

    fun replace(old: Suggestion, new: Suggestion): ReplyBlock = when (this) {
        is Text -> this
        is One -> if (suggestion == old) One(new) else this
        is Carousel -> Carousel(items.map { if (it == old) new else it })
    }

    data class Text(val text: String, val source: String? = null) : ReplyBlock

    /** A single suggestion, in a card of its own. */
    data class One(val suggestion: Suggestion) : ReplyBlock

    /** Several suggestions to swipe through. */
    data class Carousel(val items: List<Suggestion>) : ReplyBlock

    companion object {
        private val VIDEO_ID = Regex("[A-Za-z0-9_-]{11}")
        private val CHANNEL_ID = Regex("UC[A-Za-z0-9_-]{22}")

        /** The reply as JSON, in the form [parse] reads and a model can be asked to write. */
        fun toJson(blocks: List<ReplyBlock>): String = JSONArray(blocks.map { it.toJson() }).toString()

        /**
         * The blocks in [text], a JSON array. A block that is missing something it needs, or that the app
         * doesn't know, is left out instead of failing the whole reply, since a model may get one wrong.
         */
        fun parse(text: String): List<ReplyBlock> {
            val array = try {
                JSONArray(text)
            } catch (_: JSONException) {
                return emptyList()
            }
            return (0 until array.length()).mapNotNull { array.optJSONObject(it)?.block() }
        }

        private fun ReplyBlock.toJson(): JSONObject = when (this) {
            is Text -> JSONObject().put("type", "text").put("text", text).putOpt("source", source)
            is One -> suggestion.toJson()
            is Carousel -> JSONObject().put("type", "carousel").put("items", JSONArray(items.map { it.toJson() }))
        }

        private fun Suggestion.toJson(): JSONObject = when (this) {
            is Suggestion.Song -> JSONObject().put("type", "song").put("videoId", videoId).put("title", title).put("artist", artist)
                .putOpt("album", album).putOpt("durationMs", durationMs).putOpt("reason", reason)
            is Suggestion.Album -> JSONObject().put("type", "album").put("title", title).put("artist", artist)
                .putOpt("coverId", coverId).putOpt("year", year).putOpt("reason", reason)
            is Suggestion.Artist -> JSONObject().put("type", "artist").put("name", name)
                .putOpt("coverId", coverId).putOpt("channelId", channelId).putOpt("reason", reason)
            is Suggestion.Outside -> JSONObject().put("type", "outside").put("kind", kind.name.lowercase()).put("artist", artist)
                .putOpt("title", title).putOpt("year", year).putOpt("reason", reason).putOpt("picture", picture)
        }

        private fun JSONObject.block(): ReplyBlock? = when (optString("type")) {
            "text" -> text("text")?.let { Text(it, text("source")) }
            "carousel" -> optJSONArray("items")?.let { items ->
                (0 until items.length()).mapNotNull { items.optJSONObject(it)?.suggestion() }.takeIf { it.isNotEmpty() }?.let(::Carousel)
            }
            else -> suggestion()?.let(::One)
        }

        private fun JSONObject.suggestion(): Suggestion? = when (optString("type")) {
            "song" -> {
                val videoId = text("videoId")?.takeIf { VIDEO_ID.matches(it) }
                val title = text("title")
                val artist = text("artist")
                if (videoId == null || title == null || artist == null) {
                    null
                } else {
                    Suggestion.Song(videoId, title, artist, text("album"), number("durationMs"), text("reason"))
                }
            }
            "album" -> {
                val title = text("title")
                val artist = text("artist")
                if (title == null || artist == null) null else Suggestion.Album(title, artist, cover(), number("year")?.toInt(), text("reason"))
            }
            "artist" -> text("name")?.let { Suggestion.Artist(it, cover(), text("channelId")?.takeIf { id -> CHANNEL_ID.matches(id) }, text("reason")) }
            "outside" -> {
                val kind = Suggestion.Kind.entries.find { it.name.equals(text("kind"), ignoreCase = true) }
                val artist = text("artist")
                val title = text("title")
                if (kind == null || artist == null || (title == null) != (kind == Suggestion.Kind.ARTIST)) {
                    null
                } else {
                    Suggestion.Outside(kind, artist, title, number("year")?.toInt(), text("reason"), text("picture")?.takeIf(Pictures::isAddress))
                }
            }
            else -> null
        }

        /** The text under [key], without the blanks around it; null if there is none. */
        private fun JSONObject.text(key: String): String? = if (isNull(key)) null else optString(key).trim().ifEmpty { null }

        private fun JSONObject.number(key: String): Long? = if (isNull(key)) null else optLong(key).takeIf { it > 0 }

        /** A cover ID ends up in an address, so it has to look like a video ID. */
        private fun JSONObject.cover(): String? = text("coverId")?.takeIf { VIDEO_ID.matches(it) }
    }
}
