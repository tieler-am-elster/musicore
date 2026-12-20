package com.vldrzh.musicore.data

import android.util.AtomicFile
import java.io.File
import java.io.FileNotFoundException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** A conversation with the assistant. Until a model is connected, only the user's side is kept. */
data class Chat(
    val id: Long,
    val title: String,
    val messages: List<String>,
    val updatedAt: Long,
    val pinned: Boolean = false,
    /** The name of the sample conversation this chat starts with, if any. */
    val example: String? = null,
) {
    /** True when every word of [query] is in the title or in a message. */
    fun matches(query: String): Boolean =
        query.words().all { word -> title.contains(word, ignoreCase = true) || messages.any { it.contains(word, ignoreCase = true) } }

    /** The message to show under the title: the one the search found, or else the latest. */
    fun preview(query: String): String {
        val words = query.words()
        return messages.lastOrNull { message -> words.any { message.contains(it, ignoreCase = true) } } ?: messages.lastOrNull().orEmpty()
    }

    private fun String.words() = split(Regex("\\s+")).filter { it.isNotEmpty() }
}

/** The chats, and the one that was open. */
data class Chats(val all: List<Chat>, val openId: Long?)

/** Keeps the chats in one JSON file. They are few and small, so each change writes the whole file. */
class ChatStore(file: File) {
    private val file = AtomicFile(file)

    // One write at a time, in order. Not tied to a screen, so leaving the app can't cut a write short.
    private val writes = CoroutineScope(Dispatchers.IO.limitedParallelism(1))

    /** Null when nothing was saved yet or the file can't be read. */
    fun load(): Chats? = try {
        val root = JSONObject(file.readFully().decodeToString())
        val chats = root.getJSONArray("chats")
        Chats(List(chats.length()) { read(chats.getJSONObject(it)) }, if (root.has("open")) root.getLong("open") else null)
    } catch (_: FileNotFoundException) {
        null
    } catch (_: JSONException) {
        null
    }

    fun save(chats: Chats): Job = writes.launch {
        val root = JSONObject().put("chats", JSONArray(chats.all.map(::write))).putOpt("open", chats.openId)
        val out = file.startWrite()
        try {
            out.write(root.toString().encodeToByteArray())
            file.finishWrite(out)
        } catch (e: java.io.IOException) {
            file.failWrite(out)
        }
    }

    private fun write(chat: Chat) = JSONObject()
        .put("id", chat.id)
        .put("title", chat.title)
        .put("messages", JSONArray(chat.messages))
        .put("updatedAt", chat.updatedAt)
        .put("pinned", chat.pinned)
        .putOpt("example", chat.example)

    private fun read(json: JSONObject): Chat {
        val messages = json.getJSONArray("messages")
        return Chat(
            id = json.getLong("id"),
            title = json.getString("title"),
            messages = List(messages.length()) { messages.getString(it) },
            updatedAt = json.getLong("updatedAt"),
            pinned = json.getBoolean("pinned"),
            example = if (json.has("example")) json.getString("example") else null,
        )
    }
}
