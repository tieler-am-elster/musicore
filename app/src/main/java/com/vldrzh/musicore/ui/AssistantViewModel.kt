package com.vldrzh.musicore.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import com.vldrzh.musicore.data.Chat
import com.vldrzh.musicore.data.ChatStore
import com.vldrzh.musicore.data.Chats
import java.io.File

/** The prototype's three sample conversations. They stand in until a model is connected. */
enum class Example(val title: String, val request: String) {
    PICKS("Writing focus", "Music to concentrate on a writing task"),
    DISCOVER("Similar to Russian Circles", "Anything similar to Russian Circles?"),
    CHANGES("Rename Writing", "Rename Writing to Deep writing and move the drone albums out of it"),
}

class Pick(val artist: String, val album: String, val reason: String)

val EXAMPLE_PICKS = listOf(
    Pick("Mono", "Hymn to the Immortal Wind", "Orchestral swells that build slowly and never demand attention."),
    Pick("Explosions in the Sky", "The Earth Is Not a Cold Dead Place", "Guitar-led and wordless, with long, patient crescendos."),
    Pick("Stars of the Lid", "And Their Refinement of the Decline", "Drone and ambient washes. Almost no change from bar to bar."),
)

/** The sample this chat starts with. Its first message is the sample's request. */
val Chat.sample: Example? get() = Example.entries.find { it.name == example }

class AssistantViewModel(application: Application) : AndroidViewModel(application) {
    private val store = ChatStore(File(application.filesDir, "chats.json"))
    private var state by mutableStateOf(store.load() ?: samples())

    /** Pinned chats first, then the latest. */
    val chats: List<Chat> get() = state.all

    /** The chat on screen; null for a new one that has no message yet. */
    val current: Chat? get() = state.all.find { it.id == state.openId }

    fun open(id: Long) = update(state.all, id)

    fun newChat() = update(state.all, null)

    /** Where the library's "ask the AI" buttons lead. */
    fun organise() = update(state.all, state.all.find { it.sample == Example.CHANGES }?.id)

    fun ask(text: String) {
        val message = text.trim()
        if (message.isEmpty()) return
        val now = System.currentTimeMillis()
        val chat = current
        if (chat != null) {
            change(chat.id) { it.copy(messages = it.messages + message, updatedAt = now) }
        } else {
            val id = maxOf(now, (state.all.maxOfOrNull { it.id } ?: 0) + 1)
            update(state.all + Chat(id, message.lineSequence().first().take(TITLE_LENGTH).trim(), listOf(message), now), id)
        }
    }

    fun rename(id: Long, title: String) {
        if (title.isNotBlank()) change(id) { it.copy(title = title.trim()) }
    }

    fun setPinned(ids: Collection<Long>, pinned: Boolean) =
        update(state.all.map { if (it.id in ids) it.copy(pinned = pinned) else it }, state.openId)

    /** Deletes the chats and returns what brings them back. */
    fun delete(ids: Collection<Long>): () -> Unit {
        val (deleted, kept) = state.all.partition { it.id in ids }
        val openId = state.openId
        update(kept, openId.takeIf { it !in ids })
        return { update(state.all + deleted, if (openId in ids && state.openId == null) openId else state.openId) }
    }

    private fun change(id: Long, transform: (Chat) -> Chat) = update(state.all.map { if (it.id == id) transform(it) else it }, state.openId)

    private fun update(all: List<Chat>, openId: Long?) {
        state = Chats(all.sortedWith(compareByDescending<Chat> { it.pinned }.thenByDescending { it.updatedAt }), openId)
        store.save(state)
    }

    private fun samples(): Chats {
        val now = System.currentTimeMillis()
        val chats = Example.entries.map { Chat(now - it.ordinal, it.title, listOf(it.request), now - it.ordinal, example = it.name) }
        return Chats(chats, chats.first().id)
    }

    private companion object {
        const val TITLE_LENGTH = 40
    }
}
