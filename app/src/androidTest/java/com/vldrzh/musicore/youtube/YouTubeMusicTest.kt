package com.vldrzh.musicore.youtube

import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class YouTubeMusicTest {
    private fun run(text: String, link: String? = null) =
        if (link == null) """{"text":"$text"}""" else """{"text":"$text","navigationEndpoint":{"browseEndpoint":{"browseId":"$link"}}}"""

    private fun column(vararg runs: String) = """{"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[${runs.joinToString(",")}]}}}"""

    private fun item(videoId: String?, vararg columns: String): String {
        val data = videoId?.let { ""","playlistItemData":{"videoId":"$it"}""" }.orEmpty()
        return """{"musicResponsiveListItemRenderer":{"flexColumns":[${columns.joinToString(",")}]$data}}"""
    }

    private fun answer(vararg items: String) = """{"contents":{"tabs":[{"shelf":{"contents":[${items.joinToString(",")}]}}]}}"""

    @Test
    fun readsSearchResults() {
        val songs = YouTubeMusic.parseSearch(
            answer(
                item(
                    "BSTsnWoslP4",
                    column(run("Bohemian Rhapsody")),
                    column(run("Queen", "UC1"), run(" • "), run("A Night At The Opera", "MPREb_1"), run(" • "), run("5:55")),
                    column(run("2.7B plays")),
                ),
                item(
                    "Lg_xNy68q68",
                    column(run("Long One")),
                    column(run("First", "UC2"), run(" & "), run("Second", "UC3"), run(" • "), run("1:02:03")),
                ),
            ),
        )
        assertEquals(
            listOf(
                FoundSong("BSTsnWoslP4", "Bohemian Rhapsody", "Queen", "UC1", "A Night At The Opera", "MPREb_1", null, 355_000),
                FoundSong("Lg_xNy68q68", "Long One", "First", "UC2", null, null, null, 3_723_000),
            ),
            songs,
        )
    }

    @Test
    fun readsCovers() {
        val columns = """"flexColumns":[${column(run("Panopticon"))},${column(run("Album"), run(" • "), run("ISIS", "UC1"), run(" • "), run("2004"))}]"""
        fun row(address: String) = """{"musicResponsiveListItemRenderer":{$columns,"thumbnail":{"musicThumbnailRenderer":{"thumbnail":{"thumbnails":[
            {"url":"https://yt3.googleusercontent.com/small=w60-h60"},{"url":"$address"}]}}}}}"""
        val found = YouTubeMusic.parsePictures(answer(row("https://yt3.googleusercontent.com/a=w120-h120-l90-rj"), row("https://example.com/a"), item("BSTsnWoslP4", column(run("No picture")))))
        assertEquals(listOf(FoundPicture("Panopticon", listOf("Album", "•", "ISIS", "•", "2004"), "https://yt3.googleusercontent.com/a=w544-h544-l90-rj")), found)
    }

    @Test
    fun skipsWhatIsNotASong() {
        val songs = YouTubeMusic.parseSearch(
            answer(
                item(null, column(run("No ID")), column(run("Someone"))),
                item("BSTsnWoslP4", column(run("No artist"))),
                """{"messageRenderer":{}}""",
            ),
        )
        assertEquals(emptyList<FoundSong>(), songs)
        assertThrows(IOException::class.java) { YouTubeMusic.parseSearch("<html>") }
    }

    @Test
    fun readsTheSongBehindALink() {
        val byline = listOf(run("Queen", "UC1"), run(" • "), run("A Night At The Opera", "MPREb_1"), run(" • "), run("1975")).joinToString(",")
        val next = """{"queue":[{"playlistPanelVideoRenderer":{"videoId":"BSTsnWoslP4","title":{"runs":[${run("Bohemian Rhapsody")}]},
            "lengthText":{"runs":[{"text":"5:55"}]},"longBylineText":{"runs":[$byline]}}}]}"""
        assertEquals(
            FoundSong("BSTsnWoslP4", "Bohemian Rhapsody", "Queen", "UC1", "A Night At The Opera", "MPREb_1", 1975, 355_000),
            YouTubeMusic.parseSong(next, "BSTsnWoslP4"),
        )
        assertNull(YouTubeMusic.parseSong("{}", "BSTsnWoslP4"))
    }

    @Test
    fun findsTheSongIdInLinks() {
        val links = listOf(
            "https://music.youtube.com/watch?v=BSTsnWoslP4&si=abc",
            "https://www.youtube.com/watch?list=PL1&v=BSTsnWoslP4",
            "Listen to this: https://youtu.be/BSTsnWoslP4?t=5",
            "youtube.com/shorts/BSTsnWoslP4",
        )
        for (link in links) assertEquals(link, "BSTsnWoslP4", YouTubeMusic.videoId(link))
        val others = listOf("bohemian rhapsody", "BSTsnWoslP4", "https://music.youtube.com/playlist?list=PL1", "https://youtu.be/short")
        for (text in others) assertNull(text, YouTubeMusic.videoId(text))
    }

    @Test
    fun readsAnAlbumPage() {
        fun row(id: String, name: String) =
            """{"musicResponsiveListItemRenderer":{"flexColumns":[${column(run(name))}],"playlistItemData":{"videoId":"$id"},
            "fixedColumns":[{"musicResponsiveListItemFixedColumnRenderer":{"text":{"runs":[{"text":"3:00"}]}}}]}}"""
        val page = """{"header":{"musicResponsiveHeaderRenderer":{"title":{"runs":[${run("Panopticon")}]},
            "straplineTextOne":{"runs":[${run("ISIS", "UC1")}]},"subtitle":{"runs":[${run("Album")},${run(" • ")},${run("2004")}]}}},
            "contents":[${row("BSTsnWoslP4", "Syndrome")},${row("Lg_xNy68q68", "Backlit")}]}"""
        val album = YouTubeMusic.parseAlbum(page, "MPREb_1")!!
        assertEquals(listOf("Syndrome", "Backlit"), album.songs.map { it.title })
        assertEquals(listOf(1, 2), album.songs.map { it.trackNumber })
        assertEquals(FoundSong("BSTsnWoslP4", "Syndrome", "ISIS", "UC1", "Panopticon", "MPREb_1", 2004, 180_000, 1), album.songs[0])
        assertEquals("ISIS", album.artist)
        assertEquals(2004, album.year)
    }

    @Test
    fun picksTheAlbumByTitleAndArtist() {
        val hits = listOf(
            AlbumHit("MPREb_a", "Panopticon", listOf("Album", "Other Band")),
            AlbumHit("MPREb_b", "Panopticon", listOf("Album", "ISIS")),
        )
        assertEquals("MPREb_b", YouTubeMusic.pickAlbum(hits, "panopticon", "ISIS")?.browseId)
        assertEquals("MPREb_a", YouTubeMusic.pickAlbum(hits, "Panopticon", null)?.browseId)
    }
}
