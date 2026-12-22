package com.vldrzh.musicore.manage

import com.vldrzh.musicore.assistant.ChangeException
import com.vldrzh.musicore.assistant.Fixture
import com.vldrzh.musicore.assistant.TagRow
import com.vldrzh.musicore.data.Origin
import com.vldrzh.musicore.data.TagKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryEditsTest {
    private val library = Fixture.library
    private val focus = library.collections.getValue(1)
    private val mono = Fixture.by("Mono")

    @Test
    fun renamesACollectionAndRefusesATakenName() {
        val change = LibraryEdits.renameCollection(library, 1, "  Deep   focus ").collections.single()
        assertEquals("Deep focus", change.after!!.name)
        assertEquals(focus, change.before)
        assertThrows(ChangeException::class.java) { LibraryEdits.renameCollection(library, 1, "running") }
        assertThrows(ChangeException::class.java) { LibraryEdits.renameCollection(library, 1, "Focus") }
        assertThrows(ChangeException::class.java) { LibraryEdits.renameCollection(library, 1, "  ") }
    }

    @Test
    fun makesACollectionWithSongsAndRefusesATakenName() {
        val made = LibraryEdits.createCollection(library, " Night  drive ", mono + mono).collections.single()
        assertEquals(null, made.id)
        assertEquals(null, made.before)
        assertEquals("Night drive", made.after!!.name)
        assertEquals(mono, made.after!!.songs)
        assertThrows(ChangeException::class.java) { LibraryEdits.createCollection(library, "focus", emptyList()) }
    }

    @Test
    fun addsOnlyNewSongsAndRemovesEveryPlaceOfAnother() {
        val battery = Fixture.id("Battery")
        val added = LibraryEdits.addToCollection(library, 1, mono + battery).collections.single().after!!
        assertEquals(focus.songs + battery, added.songs)
        assertThrows(ChangeException::class.java) { LibraryEdits.addToCollection(library, 1, mono) }
        val removed = LibraryEdits.removeFromCollection(library, 1, mono + battery).collections.single().after!!
        assertEquals(focus.songs - mono.toSet(), removed.songs)
        assertThrows(ChangeException::class.java) { LibraryEdits.removeFromCollection(library, 1, listOf(battery)) }
    }

    @Test
    fun reordersAndMovesButKeepsTheSameSongs() {
        val moved = LibraryEdits.moveInCollection(library, 1, 0, 2).collections.single().after!!
        assertEquals(listOf(focus.songs[1], focus.songs[2], focus.songs[0]), moved.songs.take(3))
        assertEquals(focus.songs.sorted(), moved.songs.sorted())
        assertThrows(ChangeException::class.java) { LibraryEdits.reorderCollection(library, 1, focus.songs.drop(1)) }
        assertThrows(ChangeException::class.java) { LibraryEdits.reorderCollection(library, 1, focus.songs) }
        assertThrows(ChangeException::class.java) { LibraryEdits.moveInCollection(library, 1, 0, 99) }
    }

    @Test
    fun collectionEditsUndoByTheirInverse() {
        val change = LibraryEdits.renameCollection(library, 1, "Deep focus")
        assertEquals(focus, change.inverse().collections.single().after)
    }

    @Test
    fun addedTagsAreTheUsersAndTakeOverTheAisCopy() {
        val song = Fixture.id("Roads") // melancholic and dark, both from the AI
        val change = LibraryEdits.addTag(library, TagKind.MOOD, " Dark ", listOf(song, Fixture.id("Battery")))
        assertTrue(change.addedTags.all { it.origin == Origin.USER })
        assertEquals(listOf(TagRow(song, TagKind.MOOD, "dark", Origin.AI)), change.removedTags)
        assertEquals(2, change.addedTags.size)
    }

    @Test
    fun aTagTheUserAlreadySetIsLeftAlone() {
        val drifter = Fixture.id("Drifter") // post-metal and sludge metal are the user's
        assertThrows(ChangeException::class.java) { LibraryEdits.addTag(library, TagKind.GENRE, "post-metal", listOf(drifter)) }
    }

    @Test
    fun makesUpAMoodOfItsOwn() {
        val change = LibraryEdits.addTag(library, TagKind.MOOD, "rainy day", listOf(Fixture.id("Roads")))
        assertEquals("rainy day", change.addedTags.single().name)
        assertThrows(ChangeException::class.java) { LibraryEdits.addTag(library, TagKind.MOOD, "x".repeat(41), listOf(1)) }
    }

    @Test
    fun removesATagWhoeverSetIt() {
        val roads = Fixture.id("Roads")
        assertEquals(listOf("melancholic"), LibraryEdits.removeTag(library, TagKind.MOOD, "Melancholic", listOf(roads)).removedTags.map { it.name })
        val drifter = Fixture.id("Drifter")
        assertEquals(Origin.USER, LibraryEdits.removeTag(library, TagKind.GENRE, "post-metal", listOf(drifter)).removedTags.single().origin)
        assertThrows(ChangeException::class.java) { LibraryEdits.removeTag(library, TagKind.MOOD, "epic", listOf(roads)) }
    }

    @Test
    fun renamesATagForEverySongAndLocksIt() {
        val change = LibraryEdits.renameTag(library, TagKind.GENRE, "post-rock", "instrumental rock")
        val holders = library.tags.values.flatten().filter { it.kind == TagKind.GENRE && it.name == "post-rock" }
        assertEquals(holders.toSet(), change.removedTags.toSet())
        assertEquals(holders.map { it.trackId }.toSet(), change.addedTags.map { it.trackId }.toSet())
        assertTrue(change.addedTags.all { it.name == "instrumental rock" && it.origin == Origin.USER })
    }

    @Test
    fun mergingGivesASongThatHasBothOnlyOneCopy() {
        // Afrika is post-metal and post-rock.
        val afrika = Fixture.id("Afrika")
        val change = LibraryEdits.mergeTags(library, TagKind.GENRE, listOf("post-rock"), "post-metal")
        assertEquals(null, change.addedTags.find { it.trackId == afrika && it.name == "post-metal" && it.origin == Origin.AI })
        // The copy that was there is the AI's, so it is swapped for the user's.
        assertTrue(change.removedTags.contains(TagRow(afrika, TagKind.GENRE, "post-metal", Origin.AI)))
        assertTrue(change.addedTags.contains(TagRow(afrika, TagKind.GENRE, "post-metal", Origin.USER)))
        assertTrue(change.removedTags.contains(TagRow(afrika, TagKind.GENRE, "post-rock", Origin.AI)))
    }

    @Test
    fun deletesATagFromEverySongAndRefusesNothingToDelete() {
        val change = LibraryEdits.deleteTag(library, TagKind.MOOD, "aggressive")
        assertTrue(change.removedTags.isNotEmpty() && change.removedTags.all { it.name == "aggressive" })
        assertEquals(change.removedTags, change.inverse().addedTags)
        assertThrows(ChangeException::class.java) { LibraryEdits.deleteTag(library, TagKind.MOOD, "no such mood") }
    }

    @Test
    fun movesSongsOutOfACollectionIntoANewOneInOneChange() {
        val change = LibraryEdits.moveSongs(library, LibraryEdits.Spot.Collection(1), LibraryEdits.Spot.NewCollection(" Night "), mono)
        val made = change.collections.single { it.before == null }.after!!
        assertEquals("Night", made.name)
        assertEquals(mono, made.songs)
        assertEquals(focus.songs - mono.toSet(), change.collections.single { it.id == 1L }.after!!.songs)
        assertThrows(ChangeException::class.java) { LibraryEdits.moveSongs(library, LibraryEdits.Spot.Collection(1), LibraryEdits.Spot.Collection(1), mono) }
    }

    @Test
    fun movesSongsFromOneMoodToAnother() {
        val from = library.tags.entries.first { (_, rows) -> rows.any { it.kind == TagKind.MOOD && it.name == "aggressive" } }.key
        val change = LibraryEdits.moveSongs(library, LibraryEdits.Spot.Tag(TagKind.MOOD, "aggressive"), LibraryEdits.Spot.Tag(TagKind.MOOD, "calm"), listOf(from))
        assertTrue(change.removedTags.any { it.trackId == from && it.name == "aggressive" })
        assertTrue(change.addedTags.any { it.trackId == from && it.name == "calm" && it.origin == Origin.USER })
    }
}
