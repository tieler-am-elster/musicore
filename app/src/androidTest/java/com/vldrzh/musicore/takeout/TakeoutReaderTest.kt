package com.vldrzh.musicore.takeout

import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TakeoutReaderTest {
    private fun zip(vararg files: Pair<String, String>): ByteArrayInputStream {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z -> files.forEach { (n, c) -> z.putNextEntry(ZipEntry(n)); z.write(c.toByteArray()); z.closeEntry() } }
        return ByteArrayInputStream(out.toByteArray())
    }

    @Test
    fun readsLibraryPlaylistsLikesAndHistoryNames() {
        val result = TakeoutReader().read(
            zip(
                "Takeout/YouTube and YouTube Music/music (library and uploads)/music library songs.csv" to
                    "Video ID,Song Title,Album Title,Artist Name 1\naaaaaaaaaaa,\"Hello, World\",Album,Artist\n",
                "Takeout/YouTube and YouTube Music/playlists/Road trip-videos.csv" to
                    "Video ID,Playlist Video Creation Timestamp\naaaaaaaaaaa,2020\nbbbbbbbbbbb,2020\nccccccccccc,2020\n",
                "Takeout/YouTube and YouTube Music/playlists/Liked videos-videos.csv" to
                    "Video ID,Playlist Video Creation Timestamp\naaaaaaaaaaa,2020\n",
                "Takeout/YouTube and YouTube Music/history/watch-history.json" to
                    """[{"header":"YouTube Music","title":"Watched Other","titleUrl":"https://music.youtube.com/watch?v=bbbbbbbbbbb",
                    "subtitles":[{"name":"Band - Topic","url":"https://www.youtube.com/channel/UC1"}]}]""",
            ),
        )
        assertEquals(listOf("aaaaaaaaaaa", "bbbbbbbbbbb"), result.library.songs.map { it.videoId })
        assertEquals("Hello, World", result.library.songs[0].title)
        assertEquals(true, result.library.songs[0].liked)
        assertEquals("Band", result.library.songs[1].artist.name)
        assertEquals(listOf("Road trip"), result.library.playlists.map { it.name })
        assertEquals(1, result.unresolved)
        assertEquals(1, result.historyEntries)
    }
}
