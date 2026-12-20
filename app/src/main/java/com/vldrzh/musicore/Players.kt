package com.vldrzh.musicore

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.net.toUri

/** The apps that can play a song for Musicore. */
enum class Player(val label: String, private val packageName: String) {
    METROLIST("Metrolist", "com.metrolist.music"),
    YT_MUSIC("YT Music", "com.google.android.apps.youtube.music");

    val other: Player get() = if (this == METROLIST) YT_MUSIC else METROLIST

    /**
     * Opens [link] in this player. When the player can't take it, such as when it isn't installed, Android
     * chooses an app if [fallback] is on; if not, nothing opens and the result is false.
     */
    fun open(context: Context, link: Uri, fallback: Boolean = true): Boolean {
        val intent = Intent(Intent.ACTION_VIEW, link).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(Intent(intent).setPackage(packageName))
            true
        } catch (e: ActivityNotFoundException) {
            if (!fallback) return false
            try {
                context.startActivity(intent)
                true
            } catch (e: ActivityNotFoundException) {
                false
            }
        }
    }
}

object Links {
    private const val BASE = "https://music.youtube.com"

    fun song(videoId: String): Uri = link("watch", "v", videoId)
    fun playlist(id: String): Uri = link("playlist", "list", id)
    fun album(browseId: String): Uri = BASE.toUri().buildUpon().appendPath("browse").appendPath(browseId).build()
    fun artist(channelId: String): Uri = BASE.toUri().buildUpon().appendPath("channel").appendPath(channelId).build()
    fun search(query: String): Uri = link("search", "q", query)

    /**
     * A song's cover. The middle square of the image is the album cover, or the middle of the picture
     * for a music video. Every song has the small size, 180 pixels high; some older videos lack the large one.
     */
    fun cover(videoId: String, large: Boolean): String =
        "https://i.ytimg.com/vi/$videoId/${if (large) "maxresdefault" else "mqdefault"}.jpg"

    fun copy(context: Context, link: Uri) {
        context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("link", link.toString()))
    }

    private fun link(path: String, key: String, value: String): Uri =
        BASE.toUri().buildUpon().appendPath(path).appendQueryParameter(key, value).build()
}
