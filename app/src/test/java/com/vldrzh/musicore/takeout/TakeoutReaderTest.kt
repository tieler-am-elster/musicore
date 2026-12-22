package com.vldrzh.musicore.takeout

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Test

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
                    "Video ID,Playlist Video Creation Timestamp\naaaaaaaaaaa,2020\n"
            ),
        )
        assertEquals(listOf("aaaaaaaaaaa"), result.library.songs.map { it.videoId })
        assertEquals("Hello, World", result.library.songs[0].title)
        assertEquals(true, result.library.songs[0].liked)
        assertEquals(listOf("Road trip"), result.library.playlists.map { it.name })
        assertEquals(2, result.unresolved)
    }
}
