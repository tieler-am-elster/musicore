package com.vldrzh.musicore.manage

import com.vldrzh.musicore.assistant.ChangeSet
import com.vldrzh.musicore.assistant.Library
import com.vldrzh.musicore.data.AssistantDao
import com.vldrzh.musicore.data.LibraryDao

/** What was done, and how to take it back. Undoing throws [com.vldrzh.musicore.assistant.LibraryChangedException] if the library has changed in the meantime. */
class Edit(private val done: ChangeSet, private val takeBack: suspend () -> Unit) {
    val changes: ChangeSet get() = done
    suspend fun undo() = takeBack()
}

/**
 * Where the user's own edits are written, all or nothing, with an undo for each. The screens and the
 * assistant's tools both go through here, so the library changes the same way whoever asks.
 */
class LibraryManager(private val assistant: AssistantDao, private val library: LibraryDao) {
    /** Works out an edit on the library as it is now with [plan] (see [LibraryEdits]) and writes it. */
    suspend fun edit(retired: List<Pair<String, String>> = emptyList(), plan: (Library) -> ChangeSet): Edit {
        val done = assistant.apply(plan(assistant.library()))
        // What the user edits by hand is theirs: the assistant leaves a collection they changed alone.
        val touched = done.collections.filter { it.after != null }.mapNotNull { it.id }
        if (touched.isNotEmpty()) assistant.setLocked(touched, true)
        // A tag the user adds again is wanted again, and one they delete, rename or merge away stays gone.
        val wanted = done.addedTags.map { it.kind to it.name }.distinct()
        wanted.forEach { (kind, name) -> assistant.unblock(kind, name) }
        val blocked = if (done.isEmpty) emptyList() else retired.filter { it !in wanted }
        blocked.forEach { (kind, name) -> assistant.block(kind, name) }
        return Edit(done) {
            assistant.apply(done.inverse())
            blocked.forEach { (kind, name) -> assistant.unblock(kind, name) }
        }
    }

    /** Deletes the collections, not their songs, and gives them back under their old IDs on undo. */
    suspend fun deleteCollections(ids: List<Long>): Edit {
        val gone = library.deletePlaylists(ids)
        return Edit(ChangeSet()) { library.restorePlaylists(gone) }
    }
}
