package com.vldrzh.musicore.data

import java.net.URI

/** Where the app hears about money spent on the model and about links handed to the player. */
object AiSpend {
    /** Set once by the application; called from whatever thread asked the model. */
    @Volatile
    var sink: ((model: String, usd: Double) -> Unit)? = null

    fun record(model: String, usd: Double) {
        if (usd > 0.0) sink?.invoke(model, usd)
    }
}

/** An item the player was asked to open. */
data class OpenTarget(val kind: String, val key: String) {
    companion object {
        /** What a YouTube Music link points at, or null for a search or anything else. */
        fun parse(link: String): OpenTarget? {
            val uri = try {
                URI(link)
            } catch (e: Exception) {
                return null
            }
            if (uri.host?.endsWith("youtube.com") != true) return null
            val parts = uri.path.orEmpty().split('/').filter { it.isNotEmpty() }
            val query = uri.rawQuery.orEmpty().split('&').mapNotNull { pair ->
                pair.split('=', limit = 2).takeIf { it.size == 2 }?.let { it[0] to it[1] }
            }.toMap()
            return when (parts.firstOrNull()) {
                "watch" -> query["v"]?.let { OpenTarget(OpenKind.TRACK, it) }
                "playlist" -> query["list"]?.let { OpenTarget(OpenKind.PLAYLIST, it) }
                "browse" -> parts.getOrNull(1)?.let { OpenTarget(OpenKind.ALBUM, it) }
                "channel" -> parts.getOrNull(1)?.let { OpenTarget(OpenKind.ARTIST, it) }
                else -> null
            }
        }
    }
}
