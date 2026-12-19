package com.vldrzh.musicore.metrolist

/** The user's own library as read from a Metrolist backup. */
data class MetrolistLibrary(
    val songs: List<Song>,
    val playlists: List<Playlist>,
) {
    data class Artist(val name: String, val channelId: String?)

    data class Album(val browseId: String, val title: String, val year: Int?, val artist: Artist)

    data class Song(
        val videoId: String,
        val title: String,
        val artist: Artist,
        val album: Album?,
        val trackNumber: Int?,
        val durationMs: Long?,
        val liked: Boolean,
    )

    data class Playlist(val id: String, val name: String, val youtubeId: String?, val videoIds: List<String>)
}
