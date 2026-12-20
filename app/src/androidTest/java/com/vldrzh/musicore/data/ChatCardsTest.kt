package com.vldrzh.musicore.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ChatCardsTest {
    private val song = Suggestion.Song("BSTsnWoslP4", "Bohemian Rhapsody", "Queen", "A Night At The Opera", 355_000, "A classic.")
    private val album = Suggestion.Album("Station", "Russian Circles", "E22dmoQqSX4", 2008, "Heavy and patient.")
    private val artist = Suggestion.Artist("Pelican", "hZpcDvxjyvk", "UCTWUa-nIZgN8rlN1qxgZBew", "Close in sound.")

    @Test
    fun repliesSurviveJson() {
        val blocks = listOf(
            ReplyBlock.Text("Here you go.", "Searched your library"),
            ReplyBlock.One(song),
            ReplyBlock.One(album),
            ReplyBlock.One(artist),
            ReplyBlock.Carousel(listOf(album, song, artist)),
            ReplyBlock.One(Suggestion.Song("BSTsnWoslP4", "Bare", "Queen")),
            ReplyBlock.Carousel(
                listOf(
                    Suggestion.Outside(Suggestion.Kind.ALBUM, "Cult of Luna", "Salvation", 2004, "Slow and heavy.", "https://yt3.googleusercontent.com/abc=w544-h544"),
                    Suggestion.Outside(Suggestion.Kind.ARTIST, "Cult of Luna"),
                ),
            ),
        )
        assertEquals(blocks, ReplyBlock.parse(ReplyBlock.toJson(blocks)))
    }

    @Test
    fun blocksThatAreWrongAreLeftOut() {
        val reply = """[
            {"type":"song","videoId":"short","title":"No real ID","artist":"X"},
            {"type":"song","videoId":"BSTsnWoslP4","title":"No artist"},
            {"type":"text","text":"  Kept  ","source":null},
            {"type":"nope"},
            {"type":"album","title":"A","artist":"B","coverId":"not an ID, and it must not reach an address","year":-3,"reason":" "},
            {"type":"artist","name":"C","channelId":"nonsense"},
            {"type":"outside","kind":"song","artist":"No title"},
            {"type":"outside","kind":"artist","artist":"A","title":"An artist has none"},
            {"type":"outside","kind":"artist","artist":"D","picture":"https://example.com/a.jpg"},
            {"type":"outside","kind":"film","artist":"A","title":"B"},
            {"type":"carousel","items":[{"type":"text","text":"not a suggestion"}]},
            {"type":"carousel","items":[{"type":"song","videoId":"BSTsnWoslP4","title":"T","artist":"A","durationMs":0}, 5]},
            "text"
        ]"""
        assertEquals(
            listOf(
                ReplyBlock.Text("Kept"),
                ReplyBlock.One(Suggestion.Album("A", "B")),
                ReplyBlock.One(Suggestion.Artist("C")),
                ReplyBlock.One(Suggestion.Outside(Suggestion.Kind.ARTIST, "D")),
                ReplyBlock.Carousel(listOf(Suggestion.Song("BSTsnWoslP4", "T", "A"))),
            ),
            ReplyBlock.parse(reply),
        )
    }

    @Test
    fun somethingThatIsNotAReplyGivesNothing() {
        assertEquals(emptyList<ReplyBlock>(), ReplyBlock.parse("I can't help with that."))
        assertEquals(emptyList<ReplyBlock>(), ReplyBlock.parse("{}"))
    }
}
