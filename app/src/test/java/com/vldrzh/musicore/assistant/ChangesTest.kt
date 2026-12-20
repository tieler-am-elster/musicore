package com.vldrzh.musicore.assistant

import com.vldrzh.musicore.data.Origin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ChangesTest {
    private val library = Fixture.library
    private val focus = library.collections.getValue(1)

    private fun plan(lock: Boolean = true, steps: Planner.() -> Unit) = Planner(library, MOODS, lock).apply(steps).proposal()
    private fun refuses(steps: Planner.() -> Unit): String = assertThrows(ChangeException::class.java) { plan(steps = steps) }.message!!

    @Test
    fun movesSongsIntoACollectionItMakes() {
        val postRock = Fixture.by("Mono") + Fixture.by("Explosions in the Sky")
        val made = plan {
            create("Night drive", emptyList())
            move("c1", "night drive", postRock + Fixture.id("Battery"))
        }
        val (old, new) = made.changes.collections
        assertEquals(CollectionChange(1, focus, CollectionState("Focus", focus.songs - postRock.toSet())), old)
        assertNull(new.id)
        assertNull(new.before)
        assertEquals(CollectionState("Night drive", postRock), new.after)
        assertEquals(listOf(ChangeKind.NEW, ChangeKind.MOVE), made.lines.map { it.kind })
        assertEquals("From Focus: 4 songs by Mono, Explosions in the Sky", made.lines[1].detail)
    }

    @Test
    fun undoIsTheSameChangeTheOtherWayRound() {
        val changes = plan { rename("c1", "Deep focus"); addTag("mood", "Calm", listOf(Fixture.id("Roads"))); save(Fixture.by("Portishead")) }.changes
        val undo = changes.inverse()
        assertEquals(focus, undo.collections.single().after)
        assertEquals(changes.addedTags, undo.removedTags)
        assertEquals(changes.saved, undo.unsaved)
        assertEquals(changes, undo.inverse())
    }

    @Test
    fun aChangeThatWasUndoneMakesItsCollectionAnew() {
        val applied = plan { create("New", listOf(101)); rename("c2", "Run") }.changes.let { set ->
            set.copy(collections = set.collections.map { it.copy(id = it.id ?: 77) })
        }
        assertEquals(listOf(2L, null), applied.again().collections.map { it.id })
    }

    @Test
    fun stepsThatCancelOutChangeNothing() {
        assertTrue(plan { addTag("genre", "noise", listOf(101)); removeTag("genre", "noise", listOf(101)) }.let { it.changes.addedTags.isEmpty() || it.changes.isEmpty })
        assertTrue(plan { rename("c1", "X"); rename("c1", "Focus") }.changes.isEmpty)
    }

    @Test
    fun tagsTheUserSetAreLocked() {
        val pelican = Fixture.by("Pelican")
        assertTrue(refuses { removeTag("genre", "sludge metal", pelican) }.contains("locked"))
        assertEquals(2, plan(lock = false) { removeTag("genre", "sludge metal", pelican) }.changes.removedTags.size)

        val mixed = plan { removeTag("genre", "post-metal", pelican + Fixture.by("Russian Circles")) }
        assertEquals(Fixture.by("Russian Circles"), mixed.changes.removedTags.map { it.trackId })
        assertTrue(mixed.lines.single().detail.contains("2 songs with your own tag stay"))
    }

    @Test
    fun tagsTheUserConfirmedCountAsTheirs() {
        assertEquals(Origin.USER, plan { addTag("genre", " Shoegaze ", listOf(101)) }.changes.addedTags.single().origin)
        assertEquals("shoegaze", plan { addTag("genre", " Shoegaze ", listOf(101)) }.changes.addedTags.single().name)
    }

    @Test
    fun saysWhatIsWrong() {
        assertTrue(refuses { create("focus ", emptyList()) }.contains("already a collection \"Focus\" (c1)"))
        assertTrue(refuses { rename("c1", "Running") }.contains("already"))
        assertTrue(refuses { rename("c1", "Focus") }.contains("already called"))
        assertTrue(refuses { rename("c9", "X") }.contains("no collection \"c9\""))
        assertTrue(refuses { create("  ", emptyList()) }.contains("1 to 60"))
        assertTrue(refuses { add("c1", focus.songs) }.contains("already in"))
        assertTrue(refuses { remove("c2", focus.songs) }.contains("None of these songs"))
        assertTrue(refuses { move("c1", "c1", focus.songs) }.contains("same collection"))
        assertTrue(refuses { order("c1", focus.songs.take(2)) }.contains("already in this order"))
        assertTrue(refuses { addTag("mood", "sleepy", listOf(101)) }.contains("isn't a mood"))
        assertTrue(refuses { save(listOf(Fixture.id("Battery"))) }.contains("already in Saved"))
    }

    @Test
    fun proposalsSurviveJson() {
        val proposal = plan {
            create("“Odd” → name", listOf(101))
            rename("c1", "Deep focus")
            addTag("genre", "noise", listOf(101))
            save(Fixture.by("Portishead"))
        }.copy(status = ProposalStatus.APPLIED)
        assertEquals(proposal, Proposal.parse(proposal.toJson()))
        assertNull(Proposal.parse("{}"))
        assertNull(Proposal.parse("nonsense"))
    }
}
