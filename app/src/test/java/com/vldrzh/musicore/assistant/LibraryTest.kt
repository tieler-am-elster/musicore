package com.vldrzh.musicore.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryTest {
    private val library = Fixture.library

    private fun find(filter: Filter) = library.find(filter).songs.map { it.title }

    @Test
    fun wordsMatchWithoutAccentsAndPunctuation() {
        assertEquals(listOf("Mladić"), find(Filter(text = "MLADIC russian")))
        assertEquals(listOf("Группа крови"), find(Filter(text = "кровИ")))
        assertEquals(listOf("Harder, Better, Faster, Stronger"), find(Filter(text = "harder better")))
        assertFalse(library.find(Filter(text = "mladic")).loose)
    }

    @Test
    fun textWithoutAFullMatchFindsTheClosestAndSaysSo() {
        val matches = library.find(Filter(text = "mono unicorns"))
        assertTrue(matches.loose)
        assertTrue(matches.songs.any { library.artistOf(it) == "Mono" })
        assertTrue(library.find(Filter(text = "zzzz")).songs.isEmpty())
    }

    @Test
    fun genresMatchWholeWordsOnly() {
        assertTrue("Ashes in the Snow" in find(Filter(genres = listOf("Post Rock"))))
        assertTrue("Bohemian Rhapsody" in find(Filter(genres = listOf("rock"))))
        assertTrue(find(Filter(genres = listOf("roc"))).isEmpty())
    }

    @Test
    fun conditionsHoldTogether() {
        val found = library.find(Filter(genres = listOf("ambient"), moods = listOf("calm"), scales = mapOf(Scale.VARIATION to 1..1))).songs
        assertEquals(listOf("1/1"), found.map { it.title })
        assertEquals(listOf("1/1"), find(Filter(collection = 1, saved = true, moods = listOf("calm"))))
    }

    @Test
    fun artistsTakeTurns() {
        val artists = library.find(Filter(genres = listOf("ambient", "post-rock"))).songs.take(6).map(library::artistOf)
        assertEquals(artists.distinct(), artists)
    }

    @Test
    fun namesFindTheLibrarysOwnItems() {
        val eno = library.artistNamed("brian eno")!!
        assertNotNull(library.songNamed("An Ending", eno.id))
        assertNotNull(library.albumNamed("Apollo (Remastered)", eno.id))
        assertNull(library.albumNamed("Another Green World", eno.id))
        assertNull(library.artistNamed("Brian"))
    }
}
