package com.vldrzh.musicore.assistant

import com.vldrzh.musicore.data.TagKind
import com.vldrzh.musicore.data.Track
import com.vldrzh.musicore.youtube.FoundSong
import java.io.IOException
import kotlin.math.roundToInt
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** An ID as the model sees it: a letter for the kind, then the number in the database. */
data class Ref(val kind: Char, val id: Long) {
    override fun toString() = "$kind$id"

    companion object {
        const val SONG = 's'
        const val ALBUM = 'b'
        const val ARTIST = 'a'
        const val COLLECTION = 'c'
        private val FORM = Regex("([sbac])(\\d{1,18})")

        fun parse(text: String): Ref? = FORM.matchEntire(text.trim().lowercase())?.destructured?.let { (kind, id) -> Ref(kind[0], id.toLong()) }
    }
}

/** What the user chose on the Assistant behaviour and Privacy pages. */
data class AssistantOptions(
    val lockEdits: Boolean = true,
    val suggestOutside: Boolean = true,
    val showSearched: Boolean = true,
    /** Whether the model may know which songs are saved. */
    val includeSaved: Boolean = true,
    /** Whether the model can search the web. */
    val webSearch: Boolean = false,
)

/**
 * The tools of one answer. Remembers every ID it handed out, because the model may only use those:
 * an ID that happens to exist but that the model made up would point at the wrong music.
 */
class Tools(
    private val library: Library,
    private val moods: List<String>,
    private val options: AssistantOptions,
    seen: Collection<String>,
    /** The user's message that is being answered. Adding music has to be asked for in it. */
    private val request: String = "",
    private val catalog: Catalog? = null,
) {
    private val seen = seen.toHashSet().apply { library.collections.keys.forEach { add("c$it") } }
    private var changes: List<JsonObject> = emptyList()
    private var saves: List<JsonObject> = emptyList()
    private var music: List<Pair<String, List<FoundSong>>> = emptyList()

    /** What was searched for, for the line under the answer. */
    val searches = LinkedHashSet<String>()

    /** The changes to show with the answer. Each call replaces what the same tool proposed before. */
    var proposal: Proposal? = null
        private set

    fun knows(ref: Ref): Boolean = ref.toString() in seen && when (ref.kind) {
        Ref.SONG -> ref.id in library.songs
        Ref.ALBUM -> ref.id in library.songsByAlbum
        Ref.ARTIST -> ref.id in library.songsByArtist
        else -> ref.id in library.collections
    }

    /** Runs a tool and returns what the model gets to read. Throws [ChangeException] with what is wrong with the call. */
    suspend fun run(name: String, args: JsonObject): JsonObject = when (name) {
        SEARCH -> search(args)
        GET_COLLECTION -> collection(args)
        GET_ITEM -> item(args)
        PROPOSE -> propose(args)
        SAVE -> save(args)
        ADD_MUSIC -> addMusic(args)
        else -> throw ChangeException("There is no tool called \"$name\".")
    }

    // Reading

    private fun search(args: JsonObject): JsonObject {
        val filter = filter(args)
        val limit = (args.int("limit") ?: DEFAULT_LIMIT).coerceIn(1, MAX_LIMIT)
        val skip = (args.int("offset") ?: 0).coerceAtLeast(0)
        searches += describe(filter)
        val matches = library.find(filter)
        val kind = args.text("kind")?.takeIf { it == "albums" || it == "artists" } ?: "songs"
        // Only the rows on this page are described: that also marks their IDs as handed out.
        val rows: List<() -> JsonObject> = when (kind) {
            "albums" -> matches.songs.filter { it.albumId != null }.groupBy { Ref(Ref.ALBUM, it.albumId!!) }.entries
                .sortedByDescending { it.value.size }.map { (ref, songs) -> { albumRow(ref, songs) } }
            "artists" -> matches.songs.groupBy { Ref(Ref.ARTIST, it.artistId) }.entries
                .sortedByDescending { it.value.size }.map { (ref, songs) -> { artistRow(ref, songs) } }
            else -> matches.songs.map { song -> { songRow(song) } }
        }
        return buildJsonObject {
            put("found", rows.size)
            if (rows.isEmpty()) {
                put("note", "Nothing matches. Try fewer conditions or other genres and moods.")
            } else if (matches.loose) {
                put("note", "Nothing has all the words of the text. These have some of them.")
            }
            put(kind, JsonArray(rows.drop(skip).take(limit).map { it() }))
        }
    }

    private fun collection(args: JsonObject): JsonObject {
        val ref = known(args.text("id"), Ref.COLLECTION)
        val state = library.collections.getValue(ref.id)
        val skip = (args.int("offset") ?: 0).coerceAtLeast(0)
        return buildJsonObject {
            put("id", ref.toString())
            put("name", state.name)
            put("songs_total", state.songs.size)
            summary(state.songs)
            put("songs", JsonArray(state.songs.drop(skip).take(MAX_LIMIT).mapNotNull { library.songs[it] }.map(::songRow)))
        }
    }

    private fun item(args: JsonObject): JsonObject {
        val ref = known(args.text("id"), null)
        if (ref.kind == Ref.COLLECTION) return collection(args)
        val songs = songsOf(ref)
        val ids = songs.map { it.id }.toSet()
        val row = when (ref.kind) {
            Ref.SONG -> songRow(songs.single())
            Ref.ALBUM -> albumRow(ref, songs)
            else -> artistRow(ref, songs)
        }
        return buildJsonObject {
            row.forEach { (key, value) -> put(key, value) }
            if (ref.kind == Ref.SONG) library.profiles[ref.id]?.description?.ifEmpty { null }?.let { put("description", it) }
            put("in_collections", strings(library.collections.filterValues { state -> state.songs.any { it in ids } }.map { (id, state) -> "c$id ${state.name}" }))
            if (ref.kind != Ref.SONG) put("songs", JsonArray(songs.take(MAX_LIMIT).map(::songRow)))
        }
    }

    private fun songRow(song: Track) = buildJsonObject {
        put("id", hand(Ref(Ref.SONG, song.id)))
        put("title", song.title)
        put("artist", library.artistOf(song))
        song.albumId?.let { library.albums[it] }?.let { put("album", it.title) }
        put("genres", library.names(song.id, TagKind.GENRE).joinToString(", "))
        put("moods", library.names(song.id, TagKind.MOOD).joinToString(", "))
        sound(listOf(song.id))?.let { put("sound", it) }
        if (options.includeSaved && song.liked) put("saved", true)
    }

    private fun albumRow(ref: Ref, matching: List<Track>) = buildJsonObject {
        val album = library.albums.getValue(ref.id)
        put("id", hand(ref))
        put("title", album.title)
        put("artist", library.artists[album.artistId]?.name)
        album.year?.let { put("year", it) }
        put("songs_matching", matching.size)
        put("songs_total", library.songsByAlbum.getValue(ref.id).size)
        summary(matching.map { it.id })
    }

    private fun artistRow(ref: Ref, matching: List<Track>) = buildJsonObject {
        put("id", hand(ref))
        put("name", library.artists.getValue(ref.id).name)
        put("songs_matching", matching.size)
        put("songs_total", library.songsByArtist.getValue(ref.id).size)
        summary(matching.map { it.id })
    }

    private fun JsonObjectBuilder.summary(songs: List<Long>) {
        put("genres", library.common(songs, TagKind.GENRE).take(SHOWN_TAGS).joinToString(", ") { it.first })
        put("moods", library.common(songs, TagKind.MOOD).take(SHOWN_TAGS).joinToString(", ") { it.first })
        sound(songs)?.let { put("sound", it) }
    }

    /** The average of each scale, such as "energy 2, tempo 1"; null when none of the songs has been sorted. */
    private fun sound(songs: List<Long>): String? {
        val profiles = songs.mapNotNull { library.profiles[it] }.ifEmpty { return null }
        return Scale.entries.joinToString(", ") { scale -> "${scale.key} ${profiles.map(scale.of).average().roundToInt()}" }
    }

    private fun hand(ref: Ref): String = ref.toString().also { seen += it }

    // Proposing

    private fun propose(args: JsonObject): JsonObject {
        val operations = args.objects("operations").ifEmpty { throw ChangeException("\"operations\" has to be a list with at least one operation.") }
        return preview(operations, saves, music).also { changes = operations }
    }

    private fun save(args: JsonObject): JsonObject = preview(changes, listOf(args), music).also { saves = listOf(args) }

    /** Looks the music up on YouTube Music and previews bringing it into the library. Only for music the user asked to add. */
    private suspend fun addMusic(args: JsonObject): JsonObject {
        val quote = Library.fold(args.text("user_words") ?: throw ChangeException("\"user_words\" is missing: quote the words of the user's message in which they ask to add music to the library."))
        if (quote.isEmpty() || quote !in Library.fold(request)) {
            throw ChangeException("\"user_words\" isn't a quote of the user's latest message. Add music to the library only when the user asks for it in that message. Otherwise suggest it in your reply and let them ask.")
        }
        val source = catalog ?: throw ChangeException("Adding music from outside the library isn't available right now.")
        val wanted = args.objects("music").take(MAX_ADDED).ifEmpty { throw ChangeException("\"music\" has to list at least one song or album.") }
        val found = mutableListOf<Pair<String, List<FoundSong>>>()
        val missing = mutableListOf<String>()
        for (item in wanted) {
            val artist = item.text("artist")
            val title = item.text("title")
            val album = item.text("kind") == "album"
            if (title == null || artist == null && !album) throw ChangeException("Each item needs a \"title\" and an \"artist\".")
            val label = if (artist == null) title else "$title by $artist"
            val songs = try {
                if (album) source.album(title, artist)?.songs else source.song(title, artist!!)?.let { listOf(it) }
            } catch (e: IOException) {
                throw ChangeException("YouTube Music couldn't be reached, so nothing can be added now. Tell the user.")
            }
            if (songs.isNullOrEmpty()) missing += label else found += label to songs
        }
        if (missing.isNotEmpty()) throw ChangeException("YouTube Music has no match for: ${missing.joinToString("; ")}. Check the names, or tell the user.")
        return preview(changes, saves, found).also { music = found }
    }

    private fun preview(changes: List<JsonObject>, saves: List<JsonObject>, music: List<Pair<String, List<FoundSong>>>): JsonObject {
        val planner = Planner(library, moods, options.lockEdits)
        val problems = mutableListOf<String>()
        fun attempt(name: String, step: () -> Unit) = try {
            step()
        } catch (e: ChangeException) {
            problems += "$name: ${e.message}"
        }
        changes.forEachIndexed { index, operation -> attempt("Operation ${index + 1}") { apply(planner, operation) } }
        for (request in saves) attempt("Saving") { planner.save(songs(request)) }
        for ((what, songs) in music) attempt("Adding $what") { planner.addToLibrary(what, songs) }
        if (problems.isNotEmpty()) throw ChangeException("Nothing was proposed. " + problems.joinToString(" "))
        val made = planner.proposal()
        if (made.changes.isEmpty) throw ChangeException("Nothing was proposed: together these operations change nothing.")
        proposal = made
        return buildJsonObject {
            put("status", "The user will see this preview under your reply, with Apply and Discard. Nothing has changed yet, so in your reply say what you suggest, not that you did it.")
            put("preview", strings(made.lines.map { "${it.title}: ${it.detail}" }))
        }
    }

    private fun apply(planner: Planner, args: JsonObject) {
        fun need(key: String) = args.text(key) ?: throw ChangeException("\"$key\" is missing.")
        fun kind() = need("tag_kind").takeIf { it == TagKind.GENRE || it == TagKind.MOOD } ?: throw ChangeException("\"tag_kind\" is genre or mood.")
        when (val op = need("op")) {
            "create_collection" -> planner.create(need("name"), songs(args, optional = true))
            "rename_collection" -> planner.rename(need("collection"), need("name"))
            "add_songs" -> planner.add(need("collection"), songs(args))
            "remove_songs" -> planner.remove(need("collection"), songs(args))
            "delete_collection" -> planner.delete(need("collection"))
            "set_score" -> planner.score(
                Scale.entries.find { it.key == need("scale").lowercase() } ?: throw ChangeException("\"scale\" is one of ${Scale.entries.joinToString(", ") { it.key }}."),
                args.int("value") ?: throw ChangeException("\"value\" is missing: a whole number from 1 to 5."),
                songs(args),
            )
            "move_songs" -> planner.move(need("collection"), need("to"), songs(args))
            "reorder_songs" -> planner.order(need("collection"), songs(args))
            "add_tag" -> planner.addTag(kind(), need("name"), songs(args))
            "remove_tag" -> planner.removeTag(kind(), need("name"), songs(args))
            else -> throw ChangeException("\"$op\" isn't an operation.")
        }
    }

    /** The songs an operation is about: the listed ones, with albums and artists standing for their songs, and those a filter finds. */
    private fun songs(args: JsonObject, optional: Boolean = false): List<Long> {
        val listed = args.texts("items").flatMap { id -> songsOf(known(id, null)).map { it.id } }
        val match = args.child("match")?.let(::filter)?.takeUnless { it.isEmpty }
        if (match == null) {
            if (listed.isEmpty() && !optional) throw ChangeException("\"items\" or \"match\" has to say which songs.")
            return listed.distinct()
        }
        val found = library.find(match)
        if (found.loose) throw ChangeException("No song has all the words \"${match.text}\".")
        if (found.songs.isEmpty()) throw ChangeException("No song fits \"match\".")
        return (listed + found.songs.map { it.id }).distinct()
    }

    private fun songsOf(ref: Ref): List<Track> = when (ref.kind) {
        Ref.SONG -> listOf(library.songs.getValue(ref.id))
        Ref.ALBUM -> library.songsByAlbum.getValue(ref.id)
        Ref.ARTIST -> library.songsByArtist.getValue(ref.id)
        else -> library.collections.getValue(ref.id).songs.distinct().mapNotNull { library.songs[it] }
    }

    private fun known(text: String?, kind: Char?): Ref {
        val ref = text?.let(Ref::parse)
        if (ref == null || kind != null && ref.kind != kind) throw ChangeException("\"$text\" isn't ${if (kind == null) "an" else "a collection's"} ID. Take IDs from tool results.")
        if (!knows(ref)) throw ChangeException("The ID $ref didn't come from a tool. Search first, and never make up IDs.")
        return ref
    }

    private fun filter(args: JsonObject): Filter {
        val named = args.texts("moods").map { it.lowercase() }
        val unknown = named - moods.toSet()
        if (unknown.isNotEmpty()) throw ChangeException("Not a mood: ${unknown.joinToString(", ")}. The moods are: ${moods.joinToString(", ")}.")
        return Filter(
            text = args.text("text"),
            genres = args.texts("genres").filter { Library.fold(it).isNotEmpty() },
            moods = named,
            artist = args.text("artist"),
            collection = args.text("collection")?.let { known(it, Ref.COLLECTION).id },
            saved = if (options.includeSaved) args.flag("saved") else null,
            scales = Scale.entries.mapNotNull { scale ->
                val low = (args.int("min_${scale.key}") ?: 1).coerceIn(1, 5)
                val high = (args.int("max_${scale.key}") ?: 5).coerceIn(1, 5)
                // The full range is no condition, and would leave out songs that haven't been sorted.
                if (low == 1 && high == 5) null else scale to low..high
            }.toMap(),
        )
    }

    private fun describe(filter: Filter): String = buildList {
        filter.text?.let { add("“$it”") }
        addAll(filter.genres)
        addAll(filter.moods)
        filter.artist?.let { add(it) }
        filter.collection?.let { add("in ${library.collections.getValue(it).name}") }
        filter.saved?.let { add(if (it) "saved" else "not saved") }
        for ((scale, range) in filter.scales) {
            add(
                when {
                    range.first == 1 -> "${scale.key} up to ${range.last}"
                    range.last == 5 -> "${scale.key} from ${range.first}"
                    else -> "${scale.key} ${range.first} to ${range.last}"
                },
            )
        }
    }.joinToString(", ").ifEmpty { "everything" }

    companion object {
        const val SEARCH = "search_library"
        const val GET_COLLECTION = "get_collection"
        const val GET_ITEM = "get_item"
        const val PROPOSE = "propose_changes"
        const val SAVE = "save_song"
        const val ADD_MUSIC = "add_to_library"
        const val REPLY = "reply"

        /** Tools whose result the model has to read before it can answer. */
        val READING = setOf(SEARCH, GET_COLLECTION, GET_ITEM)

        private const val DEFAULT_LIMIT = 20
        private const val MAX_LIMIT = 50
        private const val SHOWN_TAGS = 4
        private const val MAX_ADDED = 10

        internal fun strings(items: List<String>) = JsonArray(items.map(::JsonPrimitive))
    }
}
