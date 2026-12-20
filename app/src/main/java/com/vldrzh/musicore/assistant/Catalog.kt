package com.vldrzh.musicore.assistant

import com.vldrzh.musicore.youtube.FoundAlbum
import com.vldrzh.musicore.youtube.FoundSong
import com.vldrzh.musicore.youtube.YouTubeMusic
import java.io.IOException

/** Where music that isn't in the library yet can be looked up. Throws [IOException] when it can't be reached. */
interface Catalog {
    suspend fun song(title: String, artist: String): FoundSong?

    suspend fun album(title: String, artist: String?): FoundAlbum?
}

/** YouTube Music, which is also where the library's songs come from. */
object YouTubeCatalog : Catalog {
    override suspend fun song(title: String, artist: String): FoundSong? {
        val wanted = Library.fold(title)
        val who = Library.fold(artist)
        val hits = YouTubeMusic.search("$artist $title")
        return hits.firstOrNull { Library.fold(it.title) == wanted && Library.fold(it.artist) == who }
            ?: hits.firstOrNull { Library.fold(it.title).contains(wanted) && Library.fold(it.artist).contains(who) }
    }

    override suspend fun album(title: String, artist: String?): FoundAlbum? = YouTubeMusic.findAlbum(title, artist)
}
