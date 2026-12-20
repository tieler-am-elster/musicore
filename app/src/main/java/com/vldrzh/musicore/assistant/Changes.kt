package com.vldrzh.musicore.assistant

import com.vldrzh.musicore.data.Origin
import com.vldrzh.musicore.data.TagKind
import com.vldrzh.musicore.youtube.FoundSong
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

data class CollectionState(val name: String, val songs: List<Long>)

/** One scale of one song going from [before] to [after]. */
data class ScoreChange(val trackId: Long, val scale: Scale, val before: Int, val after: Int)

/** A song that comes into the library ([added], with the [trackId] it got once it was) or goes out of it again. */
data class SongChange(val song: FoundSong, val trackId: Long?, val added: Boolean)

/** [before] is null for a new collection, whose [id] is null until it is made; [after] is null when it goes away. */
data class CollectionChange(val id: Long?, val before: CollectionState?, val after: CollectionState?)

/**
 * What a proposal does to the library, as the difference between before and after. That makes undoing
 * it the same operation the other way round, and shows when the library has changed in between.
 */
data class ChangeSet(
    val collections: List<CollectionChange> = emptyList(),
    val addedTags: List<TagRow> = emptyList(),
    val removedTags: List<TagRow> = emptyList(),
    /** Songs that get a heart, and songs that lose it. */
    val saved: List<Long> = emptyList(),
    val unsaved: List<Long> = emptyList(),
    val scores: List<ScoreChange> = emptyList(),
    val songs: List<SongChange> = emptyList(),
) {
    val isEmpty: Boolean get() = this == ChangeSet()

    fun inverse() = ChangeSet(collections.map { CollectionChange(it.id, it.after, it.before) }, removedTags, addedTags, unsaved, saved,
        scores.map { it.copy(before = it.after, after = it.before) }, songs.map { it.copy(added = !it.added) })

    /** The same change, ready to be applied again after it was undone: what it made is gone and will be made anew. */
    fun again() = copy(
        collections = collections.map { if (it.before == null) it.copy(id = null) else it },
        songs = songs.map { if (it.added) it.copy(trackId = null) else it },
    )
}

enum class ChangeKind { NEW, RENAME, ADD, REMOVE, MOVE, ORDER, TAG, SAVE, DELETE, SCORE, LIBRARY }

/** One line of the preview. */
data class ChangeLine(val kind: ChangeKind, val title: String, val detail: String)

enum class ProposalStatus { PENDING, APPLIED, DISCARDED }

data class Proposal(val lines: List<ChangeLine>, val changes: ChangeSet, val status: ProposalStatus = ProposalStatus.PENDING) {

    fun toJson(): String = buildJsonObject {
        put("status", status.name)
        put("lines", buildJsonArray { lines.forEach { add(buildJsonObject { put("kind", it.kind.name); put("title", it.title); put("detail", it.detail) }) } })
        put("collections", buildJsonArray {
            for (change in changes.collections) {
                add(buildJsonObject {
                    put("id", change.id)
                    change.before?.let { put("before", it.json()) }
                    change.after?.let { put("after", it.json()) }
                })
            }
        })
        put("addedTags", tags(changes.addedTags))
        put("removedTags", tags(changes.removedTags))
        put("saved", ids(changes.saved))
        put("unsaved", ids(changes.unsaved))
        put("scores", buildJsonArray {
            for (c in changes.scores) add(buildJsonObject { put("song", c.trackId); put("scale", c.scale.key); put("before", c.before); put("after", c.after) })
        })
        put("songs", buildJsonArray {
            for (c in changes.songs) add(buildJsonObject { put("song", c.song.json()); put("id", c.trackId); put("added", c.added) })
        })
    }.toString()

    companion object {
        /** Null when [text] isn't a proposal this version can read. */
        fun parse(text: String): Proposal? = try {
            val json = Json.parseToJsonElement(text).jsonObject
            Proposal(
                json.objects("lines").map { ChangeLine(ChangeKind.valueOf(it.text("kind")!!), it.text("title").orEmpty(), it.text("detail").orEmpty()) },
                ChangeSet(
                    json.objects("collections").map { CollectionChange(it.long("id"), it.child("before")?.state(), it.child("after")?.state()) },
                    json.objects("addedTags").map { it.tag() },
                    json.objects("removedTags").map { it.tag() },
                    json.longs("saved"),
                    json.longs("unsaved"),
                    json.objects("scores").map { ScoreChange(it.long("song")!!, Scale.valueOf(it.text("scale")!!.uppercase()), it.int("before")!!, it.int("after")!!) },
                    json.objects("songs").map { SongChange(it.child("song")!!.found(), it.long("id"), it.flag("added")!!) },
                ),
                ProposalStatus.valueOf(json.text("status")!!),
            )
        } catch (_: IllegalArgumentException) { // Kotlin's JSON errors are of this kind too.
            null
        } catch (_: NullPointerException) {
            null
        }

        private fun FoundSong.json() = buildJsonObject {
            put("videoId", videoId); put("title", title); put("artist", artist); put("channelId", channelId); put("album", album)
            put("albumId", albumId); put("year", year); put("durationMs", durationMs); put("trackNumber", trackNumber)
        }

        private fun JsonObject.found() = FoundSong(
            text("videoId")!!, text("title")!!, text("artist")!!, text("channelId"), text("album"), text("albumId"), int("year"), long("durationMs"), int("trackNumber"),
        )

        private fun CollectionState.json() = buildJsonObject { put("name", name); put("songs", ids(songs)) }
        private fun JsonObject.state() = CollectionState(text("name").orEmpty(), longs("songs"))
        private fun JsonObject.tag() = TagRow(long("song")!!, text("kind")!!, text("name")!!, text("origin")!!)
        private fun JsonObject.longs(key: String) = list(key).mapNotNull { (it as? JsonPrimitive)?.longOrNull }
        private fun ids(ids: List<Long>): JsonElement = buildJsonArray { ids.forEach { add(JsonPrimitive(it)) } }
        private fun tags(rows: List<TagRow>) = buildJsonArray {
            for (row in rows) add(buildJsonObject { put("song", row.trackId); put("kind", row.kind); put("name", row.name); put("origin", row.origin) })
        }
    }
}

/** Says, for the model, why an operation can't be done. */
class ChangeException(message: String) : Exception(message)

/** Says, for the user, why a proposal can't be applied or undone any more. */
class LibraryChangedException : Exception("The library has changed since")

/** Where an operation points: an existing collection, or one that the same proposal makes. */
private class Place(val id: Long?, var state: CollectionState)

/**
 * Works out a proposal from the model's operations on a copy of the library. Nothing is written.
 * [lockEdits] keeps the tags the user set by hand.
 */
class Planner(private val library: Library, private val moods: List<String>, private val lockEdits: Boolean) {
    private val places = library.collections.map { (id, state) -> Place(id, state) }.toMutableList()
    private val tags = HashMap<Long, List<TagRow>>()
    private val saved = LinkedHashSet<Long>()
    private val gone = mutableListOf<Place>()
    private val scores = LinkedHashMap<Pair<Long, Scale>, ScoreChange>()
    private val arrivals = LinkedHashMap<String, FoundSong>()
    private val lines = mutableListOf<ChangeLine>()

    fun create(name: String, songs: List<Long>) {
        val clean = freeName(name, null)
        places += Place(null, CollectionState(clean, songs.distinct()))
        lines += ChangeLine(ChangeKind.NEW, "New collection: $clean", if (songs.isEmpty()) "Empty for now" else describe(songs.distinct()))
    }

    fun rename(collection: String, name: String) {
        val place = place(collection)
        val old = place.state.name
        val clean = freeName(name, place)
        if (clean == old) throw ChangeException("It is already called \"$clean\".")
        place.state = place.state.copy(name = clean)
        lines += ChangeLine(ChangeKind.RENAME, "Rename collection", "$old → $clean")
    }

    /** The songs stay in the library; only the collection goes. */
    fun delete(collection: String) {
        val place = place(collection)
        places -= place
        // One that this proposal made itself never existed, so there is nothing to delete.
        if (place.id != null) gone += place
        lines += ChangeLine(ChangeKind.DELETE, "Delete collection: ${place.state.name}", "${count(place.state.songs)}. They stay in your library.")
    }

    /** Gives [songs] the score [value] on [scale]. Songs that haven't been sorted have no scores to change. */
    fun score(scale: Scale, value: Int, songs: List<Long>) {
        if (value !in 1..5) throw ChangeException("A score is from 1 to 5.")
        val sorted = songs.distinct().filter { library.profiles.containsKey(it) }
        if (sorted.isEmpty()) throw ChangeException("None of these songs has been sorted yet, so it has no scores to change.")
        val changed = sorted.filter { id -> (scores[id to scale]?.after ?: scale.of(library.profiles.getValue(id))) != value }
        if (changed.isEmpty()) throw ChangeException("All of these songs already have ${scale.key} $value.")
        for (id in changed) {
            val first = scores[id to scale]?.before ?: scale.of(library.profiles.getValue(id))
            if (first == value) scores -= id to scale else scores[id to scale] = ScoreChange(id, scale, first, value)
        }
        val skipped = songs.distinct().size - sorted.size
        val note = if (skipped > 0) ". $skipped not sorted yet, left as they are" else ""
        lines += ChangeLine(ChangeKind.SCORE, "Set ${scale.key} to $value", describe(changed) + note)
    }

    /** Brings [found] into the library. Songs that are there already are left out; if all are, nothing is proposed. */
    fun addToLibrary(what: String, found: List<FoundSong>) {
        val have = library.songs.values.map { it.videoId }.toSet()
        val new = found.filter { it.videoId !in have && it.videoId !in arrivals }
        if (new.isEmpty()) throw ChangeException("$what is in the library already.")
        new.forEach { arrivals[it.videoId] = it }
        val detail = if (new.size == 1) "${new.single().title} by ${new.single().artist}" else "${count(new.map { 0L })} by ${new.map { it.artist }.distinct().take(SHOWN_ARTISTS).joinToString(", ")}"
        lines += ChangeLine(ChangeKind.LIBRARY, "Add to your library: $what", detail)
    }

    fun add(collection: String, songs: List<Long>) {
        val place = place(collection)
        val new = songs.distinct() - place.state.songs.toSet()
        if (new.isEmpty()) throw ChangeException("All of these songs are already in \"${place.state.name}\".")
        place.state = place.state.copy(songs = place.state.songs + new)
        lines += ChangeLine(ChangeKind.ADD, "Add ${count(new)} to ${place.state.name}", describe(new))
    }

    fun remove(collection: String, songs: List<Long>) {
        val place = place(collection)
        val gone = present(place, songs)
        place.state = place.state.copy(songs = place.state.songs - gone.toSet())
        lines += ChangeLine(ChangeKind.REMOVE, "Remove ${count(gone)} from ${place.state.name}", describe(gone) + ". They stay in your library.")
    }

    fun move(from: String, to: String, songs: List<Long>) {
        val source = place(from)
        val target = place(to)
        if (source === target) throw ChangeException("\"from\" and \"to\" are the same collection.")
        val moved = present(source, songs)
        source.state = source.state.copy(songs = source.state.songs - moved.toSet())
        target.state = target.state.copy(songs = target.state.songs + (moved - target.state.songs.toSet()))
        lines += ChangeLine(ChangeKind.MOVE, "Move ${count(moved)} to ${target.state.name}", "From ${source.state.name}: ${describe(moved)}")
    }

    /** Puts [songs] first, in this order, and leaves the others behind them as they are. */
    fun order(collection: String, songs: List<Long>) {
        val place = place(collection)
        val first = present(place, songs)
        val rank = first.withIndex().associate { (index, song) -> song to index }
        // Sorting keeps a song that is in the collection more than once.
        val result = place.state.songs.sortedBy { rank[it] ?: Int.MAX_VALUE }
        if (result == place.state.songs) throw ChangeException("\"${place.state.name}\" is already in this order.")
        place.state = place.state.copy(songs = result)
        lines += ChangeLine(ChangeKind.ORDER, "Reorder ${place.state.name}", "First: ${describe(first)}")
    }

    fun addTag(kind: String, name: String, songs: List<Long>) {
        val clean = tagName(kind, name)
        if (lockEdits && kind to clean in library.blockedTags) {
            throw ChangeException("The user deleted the $kind \"$clean\", so it stays gone. They can add it back by hand, or turn off \"Keep my edits locked\" in Settings.")
        }
        val new = songs.distinct().filter { id -> tagsOf(id).none { it.kind == kind && it.name == clean } }
        if (new.isEmpty()) throw ChangeException("All of these songs already have the $kind \"$clean\".")
        // The user asks for it and confirms it, so it counts as theirs and a later AI sort leaves it alone.
        for (id in new) tags[id] = tagsOf(id) + TagRow(id, kind, clean, Origin.USER)
        lines += ChangeLine(ChangeKind.TAG, "Add the $kind “$clean”", describe(new))
    }

    fun removeTag(kind: String, name: String, songs: List<Long>) {
        val clean = name.trim().lowercase()
        val tagged = songs.distinct().filter { id -> tagsOf(id).any { it.kind == kind && it.name == clean } }
        if (tagged.isEmpty()) throw ChangeException("None of these songs has the $kind \"$clean\".")
        // What an earlier step of the same proposal added isn't the user's yet.
        val (locked, open) = tagged.partition { id -> lockEdits && library.tags[id].orEmpty().any { it.kind == kind && it.name == clean && it.origin == Origin.USER } }
        if (open.isEmpty()) {
            throw ChangeException("The user set the $kind \"$clean\" on these songs, and it is locked. They can change it by hand, or turn off \"Keep my edits locked\" in Settings.")
        }
        for (id in open) tags[id] = tagsOf(id).filterNot { it.kind == kind && it.name == clean }
        val kept = if (locked.isEmpty()) "" else ". ${count(locked)} with your own tag stay as they are"
        lines += ChangeLine(ChangeKind.TAG, "Remove the $kind “$clean”", describe(open) + kept)
    }

    fun save(songs: List<Long>) {
        val new = songs.distinct().filter { library.songs[it]?.liked == false && it !in saved }
        if (new.isEmpty()) throw ChangeException("All of these songs are already in Saved.")
        saved += new
        lines += ChangeLine(ChangeKind.SAVE, "Add ${count(new)} to Saved", describe(new))
    }

    fun proposal(): Proposal {
        val collections = places.mapNotNull { place ->
            val before = place.id?.let(library.collections::get)
            if (before == place.state) null else CollectionChange(place.id, before, place.state)
        } + gone.map { CollectionChange(it.id, library.collections[it.id], null) }
        val before = tags.keys.flatMap { library.tags[it].orEmpty() }.toSet()
        val after = tags.values.flatten().toSet()
        return Proposal(lines.toList(), ChangeSet(collections, (after - before).toList(), (before - after).toList(), saved.toList(), scores = scores.values.toList(), songs = arrivals.values.map { SongChange(it, null, true) }))
    }

    private fun tagsOf(song: Long) = tags[song] ?: library.tags[song].orEmpty()

    private fun place(reference: String): Place {
        val ref = Ref.parse(reference)
        val found = (if (ref?.kind == Ref.COLLECTION) places.find { it.id == ref.id } else places.find { it.id == null && same(it.state.name, reference) })
            ?: throw ChangeException("There is no collection \"$reference\". Use an ID such as c12, or the exact name of one you create earlier in the same list.")
        if (lockEdits && found.id in library.lockedCollections) {
            throw ChangeException("\"${found.state.name}\" is locked, because the user edited it by hand. They can change it themselves, or turn off \"Keep my edits locked\" in Settings.")
        }
        return found
    }

    private fun present(place: Place, songs: List<Long>): List<Long> {
        val members = place.state.songs.toSet()
        return songs.distinct().filter { it in members }.ifEmpty { throw ChangeException("None of these songs is in \"${place.state.name}\".") }
    }

    private fun freeName(name: String, self: Place?): String {
        val clean = name.trim().replace(Regex("\\s+"), " ")
        if (clean.isEmpty() || clean.length > MAX_NAME) throw ChangeException("A collection needs a name of 1 to $MAX_NAME characters.")
        places.find { it !== self && same(it.state.name, clean) }?.let {
            throw ChangeException("There is already a collection \"${it.state.name}\"${it.id?.let { id -> " (c$id)" }.orEmpty()}.")
        }
        return clean
    }

    private fun tagName(kind: String, name: String): String {
        val clean = name.trim().lowercase()
        if (kind == TagKind.MOOD && clean !in moods) throw ChangeException("\"$clean\" isn't a mood. The moods are: ${moods.joinToString(", ")}.")
        if (clean.isEmpty() || clean.length > MAX_TAG) throw ChangeException("A genre needs a name of 1 to $MAX_TAG characters.")
        return clean
    }

    private fun same(a: String, b: String) = a.trim().equals(b.trim(), ignoreCase = true)

    private fun count(songs: List<Long>) = if (songs.size == 1) "1 song" else "${songs.size} songs"

    /** "Mono, Pelican and 3 more artists", or the title when there is one song. */
    private fun describe(songs: List<Long>): String {
        songs.singleOrNull()?.let { id -> return library.songs[id]?.let { "${it.title} by ${library.artistOf(it)}" }.orEmpty() }
        val artists = songs.mapNotNull { library.songs[it]?.let(library::artistOf) }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key }
        val more = artists.size - SHOWN_ARTISTS
        return count(songs) + " by " + artists.take(SHOWN_ARTISTS).joinToString(", ") + if (more > 0) " and $more more" else ""
    }

    private companion object {
        const val MAX_NAME = 60
        const val MAX_TAG = 40
        const val SHOWN_ARTISTS = 3
    }
}
