package com.vldrzh.musicore.manage

import com.vldrzh.musicore.assistant.ChangeException
import com.vldrzh.musicore.assistant.ChangeSet
import com.vldrzh.musicore.assistant.CollectionChange
import com.vldrzh.musicore.assistant.CollectionState
import com.vldrzh.musicore.assistant.Library
import com.vldrzh.musicore.assistant.TagRow
import com.vldrzh.musicore.data.Origin

/**
 * Edits of the library that the user makes by hand, worked out on a copy of the library as the [ChangeSet] they
 * make. Nothing is written here. The same change set can be applied and undone by the assistant's own machinery,
 * and these functions are for the assistant's tools too.
 *
 * Every tag written here is the user's ([Origin.USER]), which an AI sort or the assistant leaves alone.
 */
object LibraryEdits {
    const val MAX_NAME = 60
    const val MAX_TAG = 40

    // ---- Collections ----

    /** Makes a collection, with [songs] in it if there are any. */
    fun createCollection(library: Library, name: String, songs: List<Long>): ChangeSet {
        val clean = cleanName(name)
        library.collections.values.find { it.name.trim().equals(clean, ignoreCase = true) }?.let {
            throw ChangeException("There is already a collection \"${it.name}\".")
        }
        if (songs.any { it !in library.songs }) throw ChangeException("Some of these songs aren't in the library.")
        return ChangeSet(collections = listOf(CollectionChange(null, null, CollectionState(clean, songs.distinct()))))
    }

    fun renameCollection(library: Library, id: Long, name: String): ChangeSet {
        val before = collection(library, id)
        val clean = cleanName(name)
        if (clean == before.name) throw ChangeException("It is already called \"$clean\".")
        library.collections.entries.find { it.key != id && it.value.name.trim().equals(clean, ignoreCase = true) }?.let {
            throw ChangeException("There is already a collection \"${it.value.name}\".")
        }
        return change(id, before, before.copy(name = clean))
    }

    /** Adds the songs that aren't in the collection yet to its end. */
    fun addToCollection(library: Library, id: Long, songs: List<Long>): ChangeSet {
        val before = collection(library, id)
        val unknown = songs.filter { it !in library.songs }
        if (unknown.isNotEmpty()) throw ChangeException("Some of these songs aren't in the library.")
        val new = songs.distinct() - before.songs.toSet()
        if (new.isEmpty()) throw ChangeException("All of these songs are already in \"${before.name}\".")
        return change(id, before, before.copy(songs = before.songs + new))
    }

    /** Takes every place of the songs out of the collection. They stay in the library. */
    fun removeFromCollection(library: Library, id: Long, songs: List<Long>): ChangeSet {
        val before = collection(library, id)
        val gone = songs.toSet()
        if (before.songs.none { it in gone }) throw ChangeException("None of these songs is in \"${before.name}\".")
        return change(id, before, before.copy(songs = before.songs.filter { it !in gone }))
    }

    /** Puts the collection in [order], which has to hold the same songs as it does now, as many times as it has them. */
    fun reorderCollection(library: Library, id: Long, order: List<Long>): ChangeSet {
        val before = collection(library, id)
        if (order.sorted() != before.songs.sorted()) throw ChangeException("The new order has to hold the same songs as \"${before.name}\".")
        if (order == before.songs) throw ChangeException("\"${before.name}\" is already in this order.")
        return change(id, before, before.copy(songs = order))
    }

    /** Moves the song at position [from] (counted from 0) to position [to]. */
    fun moveInCollection(library: Library, id: Long, from: Int, to: Int): ChangeSet {
        val songs = collection(library, id).songs
        if (from !in songs.indices || to !in songs.indices) throw ChangeException("There is no such place in the collection.")
        val order = songs.toMutableList().apply { add(to, removeAt(from)) }
        return reorderCollection(library, id, order)
    }

    private fun collection(library: Library, id: Long) = library.collections[id] ?: throw ChangeException("There is no such collection.")

    private fun change(id: Long, before: CollectionState, after: CollectionState) = ChangeSet(collections = listOf(CollectionChange(id, before, after)))

    private fun cleanName(name: String): String {
        val clean = name.trim().replace(Regex("\\s+"), " ")
        if (clean.isEmpty() || clean.length > MAX_NAME) throw ChangeException("A collection needs a name of 1 to $MAX_NAME characters.")
        return clean
    }

    // ---- Moving songs ----

    /** Where songs are taken from, or put: a collection, or a genre or mood by name. */
    sealed interface Spot {
        data class Collection(val id: Long) : Spot
        data class NewCollection(val name: String) : Spot
        data class Tag(val kind: String, val name: String) : Spot
    }

    /**
     * Puts the songs in [target] and, if they come from a collection or a genre or mood ([from]), takes them out of it,
     * which is what moving is. Songs that are already in the target are just taken out of the source.
     */
    fun moveSongs(library: Library, from: Spot?, target: Spot, songs: List<Long>): ChangeSet {
        val ids = songs.distinct()
        if (from == target) throw ChangeException("The songs are already there.")
        val parts = mutableListOf<ChangeSet>()
        fun part(make: () -> ChangeSet) { try { parts += make() } catch (_: ChangeException) { /* nothing to do for this part */ } }
        when (target) {
            is Spot.Collection -> part { addToCollection(library, target.id, ids) }
            is Spot.NewCollection -> parts += createCollection(library, target.name, ids)
            is Spot.Tag -> part { addTag(library, target.kind, target.name, ids) }
        }
        when (from) {
            is Spot.Collection -> part { removeFromCollection(library, from.id, ids) }
            is Spot.Tag -> part { removeTag(library, from.kind, from.name, ids) }
            else -> Unit
        }
        val whole = ChangeSet(
            collections = parts.flatMap { it.collections },
            addedTags = parts.flatMap { it.addedTags },
            removedTags = parts.flatMap { it.removedTags },
        )
        if (whole.isEmpty) throw ChangeException("The songs are already there.")
        return whole
    }

    // ---- Genres and moods ----

    /** Gives the songs the genre or mood, making it if it doesn't exist. A copy that the AI wrote becomes the user's, so it is locked. */
    fun addTag(library: Library, kind: String, name: String, songs: List<Long>): ChangeSet {
        val clean = cleanTag(kind, name)
        val removed = mutableListOf<TagRow>()
        val added = mutableListOf<TagRow>()
        for (song in songs.distinct()) {
            if (song !in library.songs) continue
            val has = library.tags[song].orEmpty().find { it.kind == kind && it.name == clean }
            if (has?.origin == Origin.USER) continue
            if (has != null) removed += has
            added += TagRow(song, kind, clean, Origin.USER)
        }
        if (added.isEmpty()) throw ChangeException("All of these songs already have the $kind \"$clean\" set by you.")
        return ChangeSet(addedTags = added, removedTags = removed)
    }

    /** Takes the genre or mood off the songs, whoever set it. */
    fun removeTag(library: Library, kind: String, name: String, songs: List<Long>): ChangeSet {
        val clean = name.trim().lowercase()
        val rows = songs.distinct().mapNotNull { song -> library.tags[song].orEmpty().find { it.kind == kind && it.name == clean } }
        if (rows.isEmpty()) throw ChangeException("None of these songs has the $kind \"$clean\".")
        return ChangeSet(removedTags = rows)
    }

    /** Renames a genre or mood. If [to] exists, the songs join it, which is how two are merged. */
    fun renameTag(library: Library, kind: String, from: String, to: String): ChangeSet = mergeTags(library, kind, listOf(from), to)

    /** Moves every song of the genres or moods [from] to [to], which may be new, and drops [from]. */
    fun mergeTags(library: Library, kind: String, from: List<String>, to: String): ChangeSet {
        val target = cleanTag(kind, to)
        val sources = from.map { it.trim().lowercase() }.filter { it != target }.distinct()
        if (sources.isEmpty()) throw ChangeException("Pick at least one $kind other than \"$target\".")
        val removed = mutableListOf<TagRow>()
        val added = LinkedHashMap<Long, TagRow>()
        for ((song, rows) in library.tags) {
            val old = rows.filter { it.kind == kind && it.name in sources }
            if (old.isEmpty()) continue
            removed += old
            val has = rows.find { it.kind == kind && it.name == target }
            if (has != null) {
                if (has.origin != Origin.USER) { // The merge is the user's act, so the song's tag is theirs now.
                    removed += has
                    added[song] = TagRow(song, kind, target, Origin.USER)
                }
            } else {
                added[song] = TagRow(song, kind, target, Origin.USER)
            }
        }
        if (removed.isEmpty()) throw ChangeException("No song has ${if (sources.size == 1) "the $kind \"${sources[0]}\"" else "these ${kind}s"}.")
        return ChangeSet(addedTags = added.values.toList(), removedTags = removed)
    }

    /** Takes the genre or mood off every song, which removes it. */
    fun deleteTag(library: Library, kind: String, name: String): ChangeSet {
        val clean = name.trim().lowercase()
        val rows = library.tags.values.flatten().filter { it.kind == kind && it.name == clean }
        if (rows.isEmpty()) throw ChangeException("No song has the $kind \"$clean\".")
        return ChangeSet(removedTags = rows)
    }

    /** A genre or mood is lowercase, as the AI writes them. Moods the user makes up are as good as the AI's. */
    private fun cleanTag(kind: String, name: String): String {
        val clean = name.trim().lowercase().replace(Regex("\\s+"), " ")
        if (clean.isEmpty() || clean.length > MAX_TAG) throw ChangeException("A $kind needs a name of 1 to $MAX_TAG characters.")
        return clean
    }
}
