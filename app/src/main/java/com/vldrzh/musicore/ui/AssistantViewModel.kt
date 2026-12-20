package com.vldrzh.musicore.ui

import android.app.Application
import android.content.Context
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.vldrzh.musicore.AppSettingsViewModel
import com.vldrzh.musicore.MusicoreApplication
import com.vldrzh.musicore.R
import com.vldrzh.musicore.assistant.Assistant
import com.vldrzh.musicore.assistant.ChangeSet
import com.vldrzh.musicore.assistant.Exchange
import com.vldrzh.musicore.assistant.LibraryChangedException
import com.vldrzh.musicore.assistant.OpenAiChat
import com.vldrzh.musicore.assistant.Proposal
import com.vldrzh.musicore.assistant.ProposalStatus
import com.vldrzh.musicore.assistant.Reply
import com.vldrzh.musicore.assistant.YouTubeCatalog
import com.vldrzh.musicore.data.Chat
import com.vldrzh.musicore.data.ChatStore
import com.vldrzh.musicore.data.Chats
import com.vldrzh.musicore.data.Suggestion
import com.vldrzh.musicore.sorting.ModelException
import com.vldrzh.musicore.sorting.SortPrompt
import com.vldrzh.musicore.sorting.SortSettings
import com.vldrzh.musicore.youtube.YouTubeMusic
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The prototype's three sample conversations. Chats saved before the assistant worked may still start with one. */
enum class Example(val title: String, val request: String) {
    PICKS("Writing focus", "Music to concentrate on a writing task"),
    DISCOVER("Similar to Russian Circles", "Anything similar to Russian Circles?"),
    CHANGES("Rename Writing", "Rename Writing to Deep writing and move the drone albums out of it"),
}

/** The sample this chat starts with. Its first message is the sample's request. */
val Chat.sample: Example? get() = Example.entries.find { it.name == example }

class AssistantViewModel(application: Application) : AndroidViewModel(application) {
    private val store = ChatStore(File(application.filesDir, "chats.json"))
    private val prefs = application.getSharedPreferences("ui", Context.MODE_PRIVATE)
    private val settings = SortSettings(application)
    private val dao = (application as MusicoreApplication).database.assistantDao()
    private var state by mutableStateOf(load())

    /** What the assistant is searching for, or "" while it thinks, by the ID of the chat it is answering in. */
    private var working by mutableStateOf(emptyMap<Long, String>())

    /** Why the last message of a chat has no answer. Not kept: after a restart the user can simply ask again. */
    private var problems by mutableStateOf(emptyMap<Long, String>())
    private val jobs = HashMap<Long, Job>()
    private var changing = false

    /** What is typed but not sent. */
    var draft by mutableStateOf("")

    /** Pinned chats first, then the latest. */
    val chats: List<Chat> get() = state.all

    /** The chat on screen; null for a new one that has no message yet. */
    val current: Chat? get() = state.all.find { it.id == state.openId }

    /** Null when the assistant isn't busy with this chat. */
    fun step(chat: Chat): String? = working[chat.id]

    fun problem(chat: Chat): String? = problems[chat.id]

    fun open(id: Long) = update(state.all, id)

    fun newChat() = update(state.all, null)

    /** Starts a new chat with [request] typed in, for the user to finish and send. */
    fun organise(request: String = "") {
        newChat()
        draft = request
    }

    /** Sends the draft. */
    fun send() {
        val message = draft.trim()
        val chat = current
        if (message.isEmpty() || chat != null && chat.id in working) return
        draft = ""
        val now = System.currentTimeMillis()
        val id = chat?.id ?: maxOf(now, (state.all.maxOfOrNull { it.id } ?: 0) + 1)
        if (chat != null) {
            change(id) { it.copy(messages = it.messages + message, updatedAt = now) }
        } else {
            update(state.all + Chat(id, message.lineSequence().first().take(TITLE_LENGTH).trim(), listOf(message), now), id)
        }
        answer(id)
    }

    /** Answers the last message of a chat, also when an earlier attempt failed. */
    fun answer(id: Long) {
        val chat = state.all.find { it.id == id } ?: return
        val at = chat.messages.lastIndex
        if (id in working || at < 0 || at in chat.replies) return
        val history = chat.replies.toSortedMap().mapNotNull { (index, reply) -> chat.messages.getOrNull(index)?.let { Exchange(it, reply) } }
        val app = getApplication<Application>()
        problems = problems - id
        working = working + (id to "")
        jobs[id] = viewModelScope.launch {
            try {
                val reply = withContext(Dispatchers.Default) {
                    val key = settings.apiKey ?: throw ModelException(app.getString(R.string.key_missing), retry = false)
                    val options = AppSettingsViewModel.assistantOptions(prefs)
                    Assistant(OpenAiChat(key, settings.chatModel, webSearch = options.webSearch), dao.library(), SortPrompt.MOODS, options, settings.cap, catalog = YouTubeCatalog)
                        .answer(history, chat.messages[at]) { step -> viewModelScope.launch { if (id in working) working = working + (id to step) } }
                }
                change(id) { it.copy(replies = it.replies + (at to reply), updatedAt = System.currentTimeMillis()) }
                // Only for music the user asked to add; any other change still waits for Apply. Undo stays on the card.
                val only = reply.proposal?.changes
                if (only != null && only.songs.isNotEmpty() && only.copy(songs = emptyList()).isEmpty && AppSettingsViewModel.addsMusicDirectly(prefs)) {
                    apply(id, at) { }
                }
            } catch (e: IOException) {
                problems = problems + (id to ((e as? ModelException)?.message ?: app.getString(R.string.no_connection)))
            } finally {
                working = working - id
                jobs -= id
            }
        }
    }

    fun stop(id: Long) {
        jobs[id]?.cancel()
    }

    /** Music whose picture was asked for, so that what YouTube Music doesn't have isn't asked for again and again. */
    private val asked = HashSet<Suggestion.Outside>()

    /** Looks up the covers of music from outside the library, which the model knows only by name, and keeps them with the chat. */
    fun findPictures(id: Long) {
        for ((at, reply) in state.all.find { it.id == id }?.replies.orEmpty()) {
            for (wanted in reply.blocks.flatMap { it.suggestions }.filterIsInstance<Suggestion.Outside>()) {
                if (wanted.picture != null || !asked.add(wanted)) continue
                viewModelScope.launch {
                    try {
                        val found = wanted.copy(picture = YouTubeMusic.picture(wanted) ?: return@launch)
                        setReply(id, at) { it.copy(blocks = it.blocks.map { block -> block.replace(wanted, found) }) }
                    } catch (_: IOException) {
                        asked -= wanted // Without a connection the letters stay, until the chat is opened again.
                    }
                }
            }
        }
    }

    /** Applies the changes proposed in answer [at]. Calls [failed] when the library has changed too much for that. */
    fun apply(id: Long, at: Int, failed: () -> Unit) = write(id, at, failed, { it.changes }) { proposal, done ->
        proposal.copy(changes = done, status = ProposalStatus.APPLIED)
    }

    fun undo(id: Long, at: Int, failed: () -> Unit) = write(id, at, failed, { it.changes.inverse() }) { proposal, _ ->
        proposal.copy(changes = proposal.changes.again(), status = ProposalStatus.PENDING)
    }

    fun discard(id: Long, at: Int) = setProposal(id, at) { it.copy(status = ProposalStatus.DISCARDED) }

    fun showAgain(id: Long, at: Int) = setProposal(id, at) { it.copy(status = ProposalStatus.PENDING) }

    private fun write(id: Long, at: Int, failed: () -> Unit, changes: (Proposal) -> ChangeSet, after: (Proposal, done: ChangeSet) -> Proposal) {
        val proposal = state.all.find { it.id == id }?.replies?.get(at)?.proposal ?: return
        if (changing) return
        changing = true
        viewModelScope.launch {
            try {
                val done = dao.apply(changes(proposal))
                setProposal(id, at) { after(it, done) }
            } catch (_: LibraryChangedException) {
                failed()
            } finally {
                changing = false
            }
        }
    }

    private fun setProposal(id: Long, at: Int, transform: (Proposal) -> Proposal) = setReply(id, at) { reply -> reply.copy(proposal = reply.proposal?.let(transform)) }

    private fun setReply(id: Long, at: Int, transform: (Reply) -> Reply) = change(id) { chat ->
        chat.replies[at]?.let { chat.copy(replies = chat.replies + (at to transform(it))) } ?: chat
    }

    fun rename(id: Long, title: String) {
        if (title.isNotBlank()) change(id) { it.copy(title = title.trim()) }
    }

    fun setPinned(ids: Collection<Long>, pinned: Boolean) =
        update(state.all.map { if (it.id in ids) it.copy(pinned = pinned) else it }, state.openId)

    /** Deletes the chats and returns what brings them back. */
    fun delete(ids: Collection<Long>): () -> Unit {
        ids.forEach(::stop)
        val (deleted, kept) = state.all.partition { it.id in ids }
        val openId = state.openId
        update(kept, openId.takeIf { it !in ids })
        return { update(state.all + deleted, if (openId in ids && state.openId == null) openId else state.openId) }
    }

    /** Deletes every chat and returns what brings them back. */
    fun deleteAll(): () -> Unit = delete(state.all.map { it.id })

    private fun change(id: Long, transform: (Chat) -> Chat) = update(state.all.map { if (it.id == id) transform(it) else it }, state.openId)

    private fun update(all: List<Chat>, openId: Long?) {
        state = Chats(all.sortedWith(compareByDescending<Chat> { it.pinned }.thenByDescending { it.updatedAt }), openId)
        store.save(if (AppSettingsViewModel.keepsHistory(prefs)) state else Chats(emptyList(), null))
    }

    /** The saved chats, without those older than the user wants to keep. Pinned ones stay. */
    private fun load(): Chats {
        val saved = store.load() ?: return Chats(emptyList(), null)
        val days = AppSettingsViewModel.historyDays(prefs)
        if (days == 0) return saved
        val oldest = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(days.toLong())
        return saved.copy(all = saved.all.filter { it.pinned || it.updatedAt >= oldest })
    }

    private companion object {
        const val TITLE_LENGTH = 40
    }
}
