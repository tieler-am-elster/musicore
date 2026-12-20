package com.vldrzh.musicore.youtube

import com.vldrzh.musicore.data.Suggestion
import com.vldrzh.musicore.data.Suggestion.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PicturesTest {
    private fun album(title: String, artist: String, address: String) = FoundPicture(title, listOf("Album", "•", artist, "•", "2010"), address)

    @Test
    fun takesOnlyTheRightAlbum() {
        val wanted = Suggestion.Outside(Kind.ALBUM, "Neurosis", "Through Silver in Blood")
        // What a search really gave: a cover version by someone else, and another album.
        val others = listOf(album("Through Silver in Blood (Neurosis)", "Pumpkin Skull", "a"), album("Enemy of the Sun", "Neurosis", "b"))
        assertNull(Pictures.pick(wanted, others))
        assertEquals("c", Pictures.pick(wanted, others + album("Through Silver In Blood", "NEUROSIS", "c")))
    }

    @Test
    fun allowsMoreAroundTheTitleButPrefersTheExactOne() {
        val wanted = Suggestion.Outside(Kind.ALBUM, "Year of No Light", "Ausserwelt")
        val long = album("Year Of No Light 'Ausserwelt'", "Year Of No Light", "a")
        assertEquals("a", Pictures.pick(wanted, listOf(long)))
        assertEquals("b", Pictures.pick(wanted, listOf(long, album("Ausserwelt", "Year of no light", "b"))))
        assertNull(Pictures.pick(Suggestion.Outside(Kind.ALBUM, "Mono", "Pilgrim"), listOf(album("Pilgrimage", "Mono", "a"))))
    }

    @Test
    fun findsArtistsByTheirWholeName() {
        val found = listOf(FoundPicture("Isis Salam", listOf("Artist"), "a"), FoundPicture("ISIS", listOf("Artist"), "b"))
        assertEquals("b", Pictures.pick(Suggestion.Outside(Kind.ARTIST, "Isis"), found))
    }

    @Test
    fun loadsOnlyFromYouTubesPictureServers() {
        assertTrue(Pictures.isAddress("https://yt3.googleusercontent.com/abc=w544-h544-l90-rj"))
        assertFalse(Pictures.isAddress("http://yt3.googleusercontent.com/abc"))
        assertFalse(Pictures.isAddress("https://example.com/yt3.googleusercontent.com/abc"))
        assertFalse(Pictures.isAddress("https://googleusercontent.com.example.com/abc"))
        assertEquals("https://x.ggpht.com/a=w544-h544-p-l90-rj", Pictures.large("https://x.ggpht.com/a=w120-h120-p-l90-rj"))
    }
}
