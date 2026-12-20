package com.vldrzh.musicore.sorting

import com.vldrzh.musicore.data.DescriptionStore
import com.vldrzh.musicore.data.Subject
import com.vldrzh.musicore.data.SubjectKind
import com.vldrzh.musicore.data.ToDescribe
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class DescriptionWriterTest {
    private class Store(vararg items: ToDescribe) : DescriptionStore {
        val all = items.toList()
        val saved = LinkedHashMap<Subject, String>()
        val locked = HashSet<Subject>()
        override suspend fun missing() = all.filter { it.subject !in saved && it.subject !in locked }
        override suspend fun saveAi(texts: Map<Subject, String>) {
            for ((subject, text) in texts) if (subject !in locked) saved[subject] = text
        }
        override suspend fun describe(subject: Subject) = all.find { it.subject == subject }
    }

    private fun item(kind: SubjectKind, id: Long, name: String, vararg related: String) =
        ToDescribe(Subject(kind, id), name, related.toList())

    private val price = Price(0.000001, 0.000002)
    private val radiohead = item(SubjectKind.ARTIST, 1, "Radiohead", "OK Computer", "alternative rock")
    private val run = item(SubjectKind.PLAYLIST, 2, "Running", "Daft Punk", "Justice")
    private val calm = item(SubjectKind.MOOD, 3, "calm", "Brian Eno")

    @Test
    fun promptListsNamesAndRelatedNamesOnly() {
        val text = DescriptionPrompt.user(listOf(radiohead, run))
        assertTrue(text.contains("1. artist: Radiohead (albums and genres: OK Computer, alternative rock)"))
        assertTrue(text.contains("2. collection: Running (artists: Daft Punk, Justice)"))
    }

    @Test
    fun parseMatchesAnswersToSubjectsByNumber() {
        val answer = """{"items":[{"n":2,"description":"  Fast electronic.\n Good for runs. "},{"n":1,"description":"British band."}]}"""
        val texts = DescriptionPrompt.parse(answer, listOf(radiohead, run))
        assertEquals("British band.", texts[radiohead.subject])
        assertEquals("Fast electronic. Good for runs.", texts[run.subject])
    }

    @Test
    fun parseSkipsWhatIsNotUsable() {
        val answer = """{"items":[{"n":9,"description":"Nobody"},{"n":1,"description":"  "},{"description":"No number"},{"n":"x","description":"Bad"},"junk",{"n":2,"description":"Fine."}]}"""
        assertEquals(mapOf(run.subject to "Fine."), DescriptionPrompt.parse(answer, listOf(radiohead, run)))
        assertTrue(DescriptionPrompt.parse("not json", listOf(radiohead)).isEmpty())
        assertTrue(DescriptionPrompt.parse("[1,2]", listOf(radiohead)).isEmpty())
    }

    @Test
    fun parseCutsRunawayText() {
        val long = List(500) { "word" }.joinToString(" ")
        val text = DescriptionPrompt.parse("""{"items":[{"n":1,"description":"$long"}]}""", listOf(radiohead)).getValue(radiohead.subject)
        assertEquals(DescriptionPrompt.MAX_WORDS * 2, text.split(" ").size)
    }

    private fun answering(vararg texts: String) = DescribeModel { _, user, _ ->
        // Answers the first item of whatever batch it gets, so tests can follow the batches.
        val items = Regex("""(?m)^(\d+)\. """).findAll(user).map { it.groupValues[1].toInt() }.toList()
        Completion("""{"items":[${items.zip(texts.toList()).joinToString(",") { (n, t) -> """{"n":$n,"description":"$t"}""" }}]}""", 0.001)
    }

    @Test
    fun runSavesEveryDescriptionAndCountsTheCost() {
        val store = Store(radiohead, run, calm)
        val progress = mutableListOf<DescribeProgress>()
        val end = runBlocking { DescriptionWriter(store, answering("a", "b", "c"), price, 1.0).run { progress += it } }
        assertEquals(SortEnd.FINISHED, end)
        assertEquals(mapOf(radiohead.subject to "a", run.subject to "b", calm.subject to "c"), store.saved)
        assertEquals(DescribeProgress(3, 3, 0.001), progress.last())
    }

    @Test
    fun runStopsAtTheCapBeforeSpendingMore() {
        val store = Store(radiohead)
        var asked = false
        val end = runBlocking {
            DescriptionWriter(store, { _, _, _ -> asked = true; Completion(null, 0.0) }, price, cap = 0.0000001).run()
        }
        assertEquals(SortEnd.CAP_REACHED, end)
        assertFalse(asked)
        assertTrue(store.saved.isEmpty())
    }

    @Test
    fun runLeavesLockedTextAlone() {
        val store = Store(radiohead, run)
        store.locked += run.subject
        runBlocking { DescriptionWriter(store, answering("a", "b"), price, 1.0).run() }
        assertEquals(mapOf(radiohead.subject to "a"), store.saved)
    }

    @Test
    fun runGivesUpOnAModelThatNeverFitsTheSchema() {
        val items = List(DescriptionWriter.BATCH * 2) { item(SubjectKind.ARTIST, it + 1L, "Artist $it") }
        try {
            runBlocking { DescriptionWriter(Store(*items.toTypedArray()), { _, _, _ -> Completion("{}", 0.0) }, price, 1.0).run() }
            fail("expected a ModelException")
        } catch (e: ModelException) {
            assertFalse(e.retry)
        }
    }

    @Test
    fun againReplacesAnAiTextButNotAUserText() {
        val store = Store(radiohead)
        store.saved[radiohead.subject] = "old"
        runBlocking { DescriptionWriter(store, answering("new"), price, 1.0, retryDelayMs = 0).again(radiohead.subject) }
        assertEquals("new", store.saved[radiohead.subject])

        store.locked += radiohead.subject
        runBlocking { DescriptionWriter(store, answering("newer"), price, 1.0, retryDelayMs = 0).again(radiohead.subject) }
        assertEquals("new", store.saved[radiohead.subject])
    }

    @Test
    fun againOfSomethingThatIsGoneCostsNothing() {
        val cost = runBlocking { DescriptionWriter(Store(), answering("x"), price, 1.0).again(Subject(SubjectKind.ARTIST, 99)) }
        assertEquals(0.0, cost, 0.0)
        assertNull(Store().all.firstOrNull())
    }

    @Test
    fun retriesTroubleThatMayPass() {
        var calls = 0
        val model = DescribeModel { s, u, m ->
            if (++calls == 1) throw ModelException("busy", retry = true)
            answering("ok").describe(s, u, m)
        }
        val store = Store(radiohead)
        runBlocking { DescriptionWriter(store, model, price, 1.0, retryDelayMs = 0).run() }
        assertEquals(2, calls)
        assertEquals("ok", store.saved[radiohead.subject])
    }

    @Test
    fun doesNotRetryTroubleThatWillNotPass() {
        var calls = 0
        val model = DescribeModel { _, _, _ -> calls++; throw ModelException("key refused", retry = false) }
        try {
            runBlocking { DescriptionWriter(Store(radiohead), model, price, 1.0, retryDelayMs = 0).run() }
            fail("expected a ModelException")
        } catch (e: ModelException) {
            assertEquals(1, calls)
        }
    }
}
