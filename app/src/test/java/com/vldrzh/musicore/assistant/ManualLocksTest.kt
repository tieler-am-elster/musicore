package com.vldrzh.musicore.assistant

import com.vldrzh.musicore.data.Playlist
import com.vldrzh.musicore.data.PlaylistTrack
import com.vldrzh.musicore.data.TagKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the assistant may not do to what the user edited or deleted by hand. */
class ManualLocksTest {
    private val base = Fixture.library
    private val library = Library(
        base.songs.values.toList(),
        base.artists.values.toList(),
        base.albums.values.toList(),
        base.collections.map { (id, state) -> Playlist(id, state.name, "LP$id", locked = id == 1L) },
        base.collections.flatMap { (id, state) -> state.songs.mapIndexed { position, song -> PlaylistTrack(id, position, song) } },
        base.tags.values.flatten(),
        base.profiles.values.toList(),
        setOf(TagKind.MOOD to "dreamy"),
    )

    private fun plan(lock: Boolean = true, steps: Planner.() -> Unit) = Planner(library, MOODS, lock).apply(steps).proposal()

    @Test
    fun aCollectionTheUserEditedIsLockedForTheAssistant() {
        assertTrue(library.lockedCollections == setOf(1L))
        for (step in listOf<Planner.() -> Unit>({ rename("c1", "Other") }, { delete("c1") }, { remove("c1", listOf(Fixture.id("Roygbiv"))) }, { add("c1", listOf(Fixture.id("Battery"))) })) {
            val message = assertThrows(ChangeException::class.java) { plan(steps = step) }.message!!
            assertTrue(message, message.contains("locked"))
        }
        // The other collections are open, and so is this one when the user turns the lock off.
        assertEquals(1, plan { rename("c2", "Run") }.changes.collections.size)
        assertEquals(1, plan(lock = false) { rename("c1", "Other") }.changes.collections.size)
    }

    @Test
    fun aGenreOrMoodTheUserDeletedStaysGoneForTheAssistant() {
        val song = Fixture.id("Roads")
        val message = assertThrows(ChangeException::class.java) { plan { addTag(TagKind.MOOD, "dreamy", listOf(song)) } }.message!!
        assertTrue(message, message.contains("stays gone"))
        assertEquals(1, plan(lock = false) { addTag(TagKind.MOOD, "dreamy", listOf(song)) }.changes.addedTags.size)
        assertEquals(1, plan { addTag(TagKind.MOOD, "calm", listOf(Fixture.id("Battery"))) }.changes.addedTags.size)
    }
}
