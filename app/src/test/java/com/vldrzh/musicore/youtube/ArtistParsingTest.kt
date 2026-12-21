package com.vldrzh.musicore.youtube

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ArtistParsingTest {
    private fun runs(text: String) = """{"runs":[{"text":"$text"}]}"""

    @Test
    fun readsArtistsFromSearch() {
        val text = """{"a":[{"musicResponsiveListItemRenderer":{
            "navigationEndpoint":{"browseEndpoint":{"browseId":"UCabc"}},
            "flexColumns":[
              {"musicResponsiveListItemFlexColumnRenderer":{"text":${runs("Boards of Canada")}}},
              {"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Artist"},{"text":" • "},{"text":"1.2M subscribers"}]}}}]}}]}"""
        val hits = YouTubeMusic.parseArtistSearch(text)
        assertEquals(1, hits.size)
        assertEquals("UCabc", hits[0].channelId)
        assertEquals("Boards of Canada", hits[0].name)
    }

    @Test
    fun readsAlbumShelvesAndTheirMoreButton() {
        fun tile(id: String, title: String) = """{"musicTwoRowItemRenderer":{"title":${runs(title)},
            "navigationEndpoint":{"browseEndpoint":{"browseId":"$id"}},"subtitle":{"runs":[{"text":"Album"},{"text":"1998"}]}}}"""
        val text = """{"x":[
          {"musicCarouselShelfRenderer":{"header":{"musicCarouselShelfBasicHeaderRenderer":{"title":${runs("Albums")},
            "moreContentButton":{"buttonRenderer":{"navigationEndpoint":{"browseEndpoint":{"browseId":"UCabc","params":"P1"}}}}}},
            "contents":[${tile("MPREa", "One")},${tile("MPREb", "Two")}]}},
          {"musicCarouselShelfRenderer":{"header":{"musicCarouselShelfBasicHeaderRenderer":{"title":${runs("Fans might also like")}}},
            "contents":[${tile("MPREz", "Other")}]}}]}"""
        val shelves = YouTubeMusic.artistShelves(text)
        assertEquals(1, shelves.size)
        assertEquals(listOf("MPREa", "MPREb"), shelves[0].albums.map { it.browseId })
        assertEquals("UCabc" to "P1", shelves[0].more)
        assertNull(YouTubeMusic.artistShelves("""{"x":[]}""").firstOrNull())
    }
}
