package com.vldrzh.musicore.youtube

import com.vldrzh.musicore.assistant.Library
import com.vldrzh.musicore.data.Suggestion

/** A search result with its picture. [details] are the parts of the line below the title, such as "Album", "Mono" and "2009". */
data class FoundPicture(val title: String, val details: List<String>, val address: String)

object Pictures {
    private val ADDRESS = Regex("""https://[a-z0-9-]+\.(?:googleusercontent|ggpht|ytimg)\.com/[^\s"]+""")
    private val SIZE = Regex("""=w\d+-h\d+""")

    /** Whether this is an address of YouTube's own picture servers, the only ones pictures are loaded from. */
    fun isAddress(text: String): Boolean = ADDRESS.matches(text)

    /** The same picture in the size of a large card. Search gives artists only in a small one. */
    fun large(address: String): String = SIZE.replace(address, "=w544-h544")

    /** The picture of [wanted], or null when none of the results is surely it: letters are better than a wrong cover. */
    fun pick(wanted: Suggestion.Outside, found: List<FoundPicture>): String? {
        val title = wanted.title
        if (title == null) return found.find { same(it.title, wanted.artist) }?.address
        val byArtist = found.filter { result -> result.details.any { same(it, wanted.artist) } }
        val match = byArtist.find { same(it.title, title) }
            // Some titles have more around them, such as "Station (Remastered)" or "Year Of No Light 'Ausserwelt'".
            ?: byArtist.find { Library.fold(title).isNotEmpty() && " ${Library.fold(title)} " in " ${Library.fold(it.title)} " }
        return match?.address
    }

    private fun same(a: String, b: String): Boolean = a.trim().equals(b.trim(), ignoreCase = true) || Library.fold(a).let { it.isNotEmpty() && it == Library.fold(b) }
}
