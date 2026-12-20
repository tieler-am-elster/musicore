package com.vldrzh.musicore.assistant

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** Deleting collections, changing scores and adding music: the changes, their undo, and the rules for asking. */
class LibraryEditTest {
    private val library = Fixture.library
    private val running = library.collections.getValue(2)
    private val dopesmoker = Fixture.id("Dopesmoker")

    private fun plan(steps: Planner.() -> Unit) = Planner(library, MOODS, true).apply(steps).proposal()
    private fun refuses(steps: Planner.() -> Unit): String = assertThrows(ChangeException::class.java) { plan(steps) }.message!!

    @Test
    fun deletingACollectionKeepsItsSongsAndCanBeUndone() {
        val made = plan { delete("c2") }
        assertEquals(CollectionChange(2, running, null), made.changes.collections.single())
        assertEquals(ChangeKind.DELETE, made.lines.single().kind)
        // Undoing brings it back as a new collection with the same songs; the same change can then be applied again.
        val undo = made.changes.inverse().collections.single()
        assertNull(undo.before)
        assertEquals(running, undo.after)
        assertEquals(made.changes, made.changes.inverse().inverse())
    }

    @Test
    fun aCollectionMadeAndDeletedInOneProposalChangesNothing() {
        assertTrue(plan { create("Temp", emptyList()); delete("temp") }.changes.isEmpty)
        assertTrue(refuses { delete("c2"); rename("c2", "X") }.contains("no collection"))
        assertTrue(refuses { delete("c9") }.contains("no collection"))
    }

    @Test
    fun scoresChangeOnlyForSortedSongsAndUndoRestoresThem() {
        val made = plan { score(Scale.ENERGY, 1, listOf(dopesmoker, Fixture.id("1/1"))) }
        // 1/1 has energy 1 already.
        assertEquals(listOf(ScoreChange(dopesmoker, Scale.ENERGY, 3, 1)), made.changes.scores)
        assertEquals(listOf(ScoreChange(dopesmoker, Scale.ENERGY, 1, 3)), made.changes.inverse().scores)
        assertEquals(ChangeKind.SCORE, made.lines.single().kind)
    }

    @Test
    fun scoresAreCheckedAndStepsThatCancelOutChangeNothing() {
        assertTrue(refuses { score(Scale.ENERGY, 6, listOf(dopesmoker)) }.contains("1 to 5"))
        assertTrue(refuses { score(Scale.ENERGY, 1, listOf(Fixture.id("1/1"))) }.contains("already have energy 1"))
        assertTrue(refuses { score(Scale.ENERGY, 1, listOf(9999)) }.contains("been sorted"))
        assertTrue(plan { score(Scale.ENERGY, 1, listOf(dopesmoker)); score(Scale.ENERGY, 3, listOf(dopesmoker)) }.changes.isEmpty)
        val twice = plan { score(Scale.ENERGY, 1, listOf(dopesmoker)); score(Scale.ENERGY, 2, listOf(dopesmoker)) }
        assertEquals(listOf(ScoreChange(dopesmoker, Scale.ENERGY, 3, 2)), twice.changes.scores)
    }

    @Test
    fun musicComesIntoTheLibraryAndGoesAgainOnUndo() {
        val album = FakeCatalog.OK_COMPUTER
        val made = plan { addToLibrary("OK Computer by Radiohead", album.songs) }
        assertEquals(ChangeKind.LIBRARY, made.lines.single().kind)
        assertEquals(album.songs.map { SongChange(it, null, true) }, made.changes.songs)
        val applied = made.changes.copy(songs = made.changes.songs.mapIndexed { i, c -> c.copy(trackId = 500L + i) })
        assertTrue(applied.inverse().songs.all { !it.added && it.trackId != null })
        assertTrue(applied.again().songs.all { it.added && it.trackId == null })
    }

    @Test
    fun musicThatIsThereAlreadyIsLeftOut() {
        val have = library.songs.getValue(Fixture.id("Roads"))
        val song = FakeCatalog.OK_COMPUTER.songs.first().copy(videoId = have.videoId)
        assertTrue(refuses { addToLibrary("Roads", listOf(song)) }.contains("already"))
        val made = plan { addToLibrary("OK Computer", listOf(song) + FakeCatalog.OK_COMPUTER.songs.drop(1)) }
        assertEquals(2, made.changes.songs.size)
    }

    @Test
    fun newProposalPartsSurviveJson() {
        val made = plan {
            delete("c2")
            score(Scale.TEMPO, 5, listOf(dopesmoker))
            addToLibrary("OK Computer", FakeCatalog.OK_COMPUTER.songs)
        }.copy(status = ProposalStatus.APPLIED)
        assertEquals(made, Proposal.parse(made.toJson()))
    }

    // Through the assistant

    private fun answer(request: String, model: ScriptedModel, catalog: Catalog? = FakeCatalog) =
        runBlocking { Assistant(model, library, MOODS, AssistantOptions(), 1.0, retryDelayMs = 1, catalog = catalog).answer(emptyList(), request) }

    private val reply = calls("reply" to """{"text":"Here is what I suggest."}""")

    @Test
    fun musicIsAddedOnlyWhenTheUserAskedInTheirMessage() {
        val add = """{"user_words":"add it to my library","music":[{"kind":"album","artist":"Radiohead","title":"OK Computer"}]}"""
        val model = ScriptedModel(calls("add_to_library" to add), reply)
        val proposal = answer("Great, Add it to my library please", model).proposal!!
        assertEquals(3, proposal.changes.songs.size)

        // The model quotes words the user never wrote: refused, and nothing is proposed.
        val unasked = ScriptedModel(calls("add_to_library" to add), reply)
        assertNull(answer("Recommend me a Radiohead album", unasked).proposal)
        assertTrue(unasked.result(1).text("error")!!.contains("isn't a quote"))
    }

    @Test
    fun theModelHearsWhyMusicCantBeAdded() {
        fun error(request: String, args: String, catalog: Catalog? = FakeCatalog): String {
            val model = ScriptedModel(calls("add_to_library" to args), reply)
            assertNull(answer(request, model, catalog).proposal)
            return model.result(1).text("error")!!
        }
        val missing = """{"user_words":"add","music":[{"kind":"album","artist":"Nobody","title":"Nothing"}]}"""
        assertTrue(error("add Nothing", missing).contains("no match"))
        assertTrue(error("add Nothing", """{"music":[]}"""). contains("user_words"))
        assertTrue(error("add Nothing", missing, catalog = null).contains("isn't available"))
        assertTrue(error("add it", """{"user_words":"add it","music":[]}""").contains("at least one"))
    }

    @Test
    fun changesAndAdditionsMakeOneProposal() {
        val model = ScriptedModel(
            calls("search_library" to """{"text":"dopesmoker"}"""),
            calls("propose_changes" to """{"operations":[{"op":"delete_collection","collection":"c2"},{"op":"set_score","scale":"energy","value":1,"items":["s$dopesmoker"]}]}"""),
            calls("add_to_library" to """{"user_words":"add the song Airbag","music":[{"kind":"song","artist":"Radiohead","title":"Airbag"}]}"""),
            reply,
        )
        val proposal = answer("Delete Running, mark Dopesmoker low energy and add the song Airbag by Radiohead", model).proposal!!
        assertEquals(listOf(ChangeKind.DELETE, ChangeKind.SCORE, ChangeKind.LIBRARY), proposal.lines.map { it.kind })
        assertEquals(1, proposal.changes.songs.size)
    }
}
