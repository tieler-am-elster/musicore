package com.vldrzh.musicore.assistant

import com.vldrzh.musicore.data.ReplyBlock
import com.vldrzh.musicore.data.Suggestion
import com.vldrzh.musicore.sorting.ModelException
import java.io.IOException
import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** The assistant's answer to one message. */
data class Reply(
    val blocks: List<ReplyBlock>,
    val proposal: Proposal? = null,
    /** The model's own words and the cards it chose, as it wrote them. They remind it of this answer later in the chat. */
    val written: String = "{}",
    /** The cards that were shown, each with its ID first. */
    val shown: List<String> = emptyList(),
    /** In US dollars. */
    val cost: Double = 0.0,
    /** How often the model was called. */
    val steps: Int = 0,
)

/** An earlier message of the chat with its answer. */
data class Exchange(val request: String, val reply: Reply)

/**
 * Answers one message: lets the model use the tools until it replies, and checks the reply against the
 * library. It only reads [library]; a change waits in [Reply.proposal] until the user applies it.
 */
class Assistant(
    private val model: ChatService,
    private val library: Library,
    private val moods: List<String>,
    private val options: AssistantOptions,
    /** In US dollars. The model isn't called again once an answer has cost this much. */
    private val cap: Double,
    private val retryDelayMs: Long = 2_000,
    /** Where music that isn't in the library is looked up for adding it. Without one the assistant can't add any. */
    private val catalog: Catalog? = null,
) {
    /** [onStep] hears what the assistant searched for while it works. */
    suspend fun answer(history: List<Exchange>, request: String, onStep: (String) -> Unit = {}): Reply {
        val recent = history.takeLast(HISTORY)
        val tools = Tools(library, moods, options, seen = recent.flatMap { it.reply.shown }.map { it.substringBefore(' ') }, request = request, catalog = catalog)
        val definitions = Prompt.tools(moods, options)
        val messages = mutableListOf(message("system", Prompt.system(library, moods, options)))
        recent.forEachIndexed { index, exchange -> messages += replay("earlier_$index", exchange) }
        messages += message("user", request)

        var cost = 0.0
        var corrected = false
        // An answer in plain text, until the model has had a chance to give it with the reply tool.
        var plain: JsonObject? = null
        for (step in 1..MAX_STEPS) {
            if (step > 1 && cost >= cap) throw ModelException("This answer reached your spending cap, so it was stopped.", retry = false)
            val last = step == MAX_STEPS
            val turn = try {
                ask(messages, definitions, if (last) Tools.REPLY else if (plain != null) ChatService.ANY_TOOL else null)
            } catch (e: IOException) {
                // A plain answer is better than none.
                return plain?.let { reply(it, tools, cost, step - 1) } ?: throw e
            }
            cost += turn.cost
            val calls = turn.calls
            if (calls.isEmpty()) {
                val text = turn.text
                if (text == null) {
                    messages += message("user", "(Your answer was empty. Please use the reply tool.)")
                    continue
                }
                // Some models write the arguments of the reply tool into their text instead of calling it.
                val written = argumentsIn(text)
                val strangers = written?.let { strangers(it, tools) }.orEmpty()
                val full = last || cost >= cap
                if (written != null && (full || corrected || strangers.isEmpty())) return reply(written, tools, cost, step)
                if (written == null && (full || plain != null)) return reply(buildJsonObject { put("text", text) }, tools, cost, step)
                messages += turn.message
                if (written != null) {
                    corrected = true
                    messages += message("user", "(${madeUp(strangers)})")
                } else {
                    plain = buildJsonObject { put("text", text) }
                    messages += message("user", "($NOT_A_CALL)")
                }
                continue
            }
            plain = null
            messages += turn.message

            var failed = false
            var read = false
            for (call in calls.filter { it.name != Tools.REPLY }) {
                val result = try {
                    tools.run(call.name, call.arguments ?: throw ChangeException(NOT_JSON))
                } catch (e: ChangeException) {
                    failed = true
                    error(e.message.orEmpty())
                }
                read = read || call.name in Tools.READING
                if (call.name == Tools.SEARCH) tools.searches.lastOrNull()?.let(onStep)
                messages += toolResult(call.id, result)
            }

            val replies = calls.filter { it.name == Tools.REPLY }
            if (replies.isEmpty()) continue
            val written = replies.first().arguments
            if (last && written != null) return reply(written, tools, cost, step)
            val strangers = written?.let { strangers(it, tools) }.orEmpty()
            val complaint = when {
                written == null -> NOT_JSON
                failed -> "Another call in the same step failed. Read its result first, then reply."
                read -> "You replied before reading the results of your other calls. Read them, then reply."
                written.text("text") == null -> "\"text\" is missing."
                // Asked for once. After that the cards are simply left out.
                strangers.isNotEmpty() && !corrected -> {
                    corrected = true
                    madeUp(strangers)
                }
                else -> return reply(written, tools, cost, step)
            }
            for (call in replies) messages += toolResult(call.id, error(complaint))
        }
        throw ModelException("The assistant didn't come to an answer. Try again, or try another chat model.", retry = false)
    }

    private suspend fun ask(messages: List<JsonObject>, tools: JsonArray, mustCall: String?): ModelTurn = try {
        askAsIs(messages, tools, mustCall)
    } catch (e: ModelException) {
        // Not every model or host lets a tool be demanded. Then the instructions in the messages have to do.
        if (mustCall == null || e.retry) throw e
        askAsIs(messages, tools, null)
    }

    private suspend fun askAsIs(messages: List<JsonObject>, tools: JsonArray, mustCall: String?): ModelTurn {
        var attempt = 1
        while (true) {
            try {
                return model.next(messages, tools, mustCall)
            } catch (e: IOException) {
                // Only for trouble that the service itself calls temporary. Without a connection the user should hear of it at once.
                if ((e as? ModelException)?.retry != true || attempt == ATTEMPTS) throw e
                delay(retryDelayMs * attempt)
                attempt++
            }
        }
    }

    /** The arguments of the reply tool, when [text] has them as JSON, perhaps with words or a code fence around it. */
    private fun argumentsIn(text: String): JsonObject? {
        val start = text.indexOf('{')
        val end = text.lastIndexOf('}')
        if (start < 0 || end < start) return null
        val json = parseObject(text.substring(start, end + 1)) ?: return null
        // The whole call may be there too, such as {"function": {"name": "reply", "arguments": {...}}}.
        val call = json.child("function") ?: json
        return (call.child("arguments") ?: call.child("parameters") ?: call).takeIf { it.text("text") != null }
    }

    private fun madeUp(ids: List<String>) =
        "These IDs didn't come from a tool: ${ids.joinToString(", ")}. Reply again with IDs from tool results, or without these cards."

    private fun cardRef(card: JsonObject, tools: Tools): Ref? =
        Ref.parse(card.text("id").orEmpty())?.takeIf { it.kind != Ref.COLLECTION && tools.knows(it) }

    /** Card IDs the model made up. */
    private fun strangers(written: JsonObject, tools: Tools): List<String> =
        written.objects("cards").filter { cardRef(it, tools) == null }.map { it.text("id").orEmpty() }

    /** Builds what the user sees. Titles, artists and covers come from the library, never from the model. */
    private fun reply(written: JsonObject, tools: Tools, cost: Double, steps: Int): Reply {
        val cards = LinkedHashMap<Ref, Suggestion>()
        for (item in written.objects("cards")) {
            val ref = cardRef(item, tools) ?: continue
            if (ref !in cards) cards[ref] = card(ref, item.text("reason"))
        }
        val outside = LinkedHashSet<Suggestion.Outside>()
        if (options.suggestOutside) {
            for (suggestion in written.objects("discoveries").mapNotNull(::discovery)) {
                val owned = owned(suggestion)
                if (owned == null) outside += suggestion else if (owned !in cards) cards[owned] = card(owned, suggestion.reason)
            }
        }
        val fromLibrary = cards.entries.take(MAX_CARDS)
        val fromOutside = outside.take(MAX_OUTSIDE)

        val empty = fromLibrary.isEmpty() && fromOutside.isEmpty() && tools.proposal == null
        val text = written.text("text") ?: if (empty) "I found nothing that fits." else "Here is what I found."
        val source = if (options.showSearched && tools.searches.isNotEmpty()) {
            "Searched your library: " + tools.searches.toList().takeLast(SEARCHES_SHOWN).joinToString("; ")
        } else {
            null
        }
        return Reply(
            blocks = listOfNotNull(ReplyBlock.Text(text, source), group(fromLibrary.map { it.value }), group(fromOutside)),
            proposal = tools.proposal,
            written = written.toString(),
            shown = fromLibrary.map { (ref, card) -> "$ref ${card.label()}" } + fromOutside.map { "outside ${it.label()}" },
            cost = cost,
            steps = steps,
        )
    }

    private fun group(cards: List<Suggestion>): ReplyBlock? = when (cards.size) {
        0 -> null
        1 -> ReplyBlock.One(cards.single())
        else -> ReplyBlock.Carousel(cards)
    }

    private fun card(ref: Ref, reason: String?): Suggestion = when (ref.kind) {
        Ref.SONG -> library.songs.getValue(ref.id).let { song ->
            Suggestion.Song(song.videoId, song.title, library.artistOf(song), song.albumId?.let { library.albums[it]?.title }, song.durationMs, reason)
        }
        Ref.ALBUM -> library.albums.getValue(ref.id).let { album ->
            Suggestion.Album(album.title, library.artists[album.artistId]?.name.orEmpty(), library.songsByAlbum.getValue(ref.id).first().videoId, album.year, reason)
        }
        else -> library.artists.getValue(ref.id).let { artist ->
            val songs = library.songsByArtist.getValue(ref.id)
            Suggestion.Artist(artist.name, (songs.find { it.albumId != null } ?: songs.first()).videoId, artist.channelId, reason)
        }
    }

    private fun discovery(item: JsonObject): Suggestion.Outside? {
        val artist = item.text("artist") ?: return null
        val kind = Suggestion.Kind.entries.find { it.name.equals(item.text("kind"), ignoreCase = true) } ?: return null
        val title = item.text("title").takeIf { kind != Suggestion.Kind.ARTIST }
        if (title == null && kind != Suggestion.Kind.ARTIST) return null
        return Suggestion.Outside(kind, artist, title, item.int("year")?.takeIf { it in 1000..9999 }, item.text("reason"))
    }

    /** The library's own item, when a suggestion from outside turns out to be there already. */
    private fun owned(suggestion: Suggestion.Outside): Ref? {
        val artist = library.artistNamed(suggestion.artist) ?: return null
        val title = suggestion.title ?: return Ref(Ref.ARTIST, artist.id)
        return if (suggestion.kind == Suggestion.Kind.ALBUM) {
            library.albumNamed(title, artist.id)?.let { Ref(Ref.ALBUM, it.id) }
        } else {
            library.songNamed(title, artist.id)?.let { Ref(Ref.SONG, it.id) }
        }
    }

    private fun Suggestion.label(): String = when (this) {
        is Suggestion.Song -> "$title by $artist"
        is Suggestion.Album -> "$title by $artist"
        is Suggestion.Artist -> name
        is Suggestion.Outside -> if (title == null) artist else "$title by $artist"
    }

    /** An earlier exchange in the form the model itself would have written it, so that it keeps to that form. */
    private fun replay(id: String, exchange: Exchange): List<JsonObject> {
        val reply = exchange.reply
        val function = buildJsonObject { put("name", Tools.REPLY); put("arguments", reply.written) }
        val call = buildJsonObject { put("id", id); put("type", "function"); put("function", function) }
        val answer = buildJsonObject {
            put("role", "assistant")
            put("content", JsonNull)
            put("tool_calls", JsonArray(listOf(call)))
        }
        val result = buildJsonObject {
            put("shown_to_user", Tools.strings(reply.shown))
            reply.proposal?.let { proposal ->
                put("proposed_changes", Tools.strings(proposal.lines.map { "${it.title}: ${it.detail}" }))
                put(
                    "status",
                    when (proposal.status) {
                        ProposalStatus.PENDING -> "The user hasn't applied these changes."
                        ProposalStatus.APPLIED -> "The user applied these changes."
                        ProposalStatus.DISCARDED -> "The user discarded these changes."
                    },
                )
            }
        }
        return listOf(message("user", exchange.request), answer, toolResult(id, result))
    }

    private fun message(role: String, content: String) = buildJsonObject {
        put("role", role)
        put("content", content)
    }

    private fun toolResult(id: String, result: JsonObject) = buildJsonObject {
        put("role", "tool")
        put("tool_call_id", id)
        put("content", result.toString())
    }

    private fun error(message: String) = buildJsonObject { put("error", message) }

    private companion object {
        const val MAX_STEPS = 8
        const val ATTEMPTS = 3
        const val HISTORY = 10
        const val MAX_CARDS = 10
        const val MAX_OUTSIDE = 5
        const val SEARCHES_SHOWN = 3
        const val NOT_A_CALL = "The user hasn't seen this, because it wasn't sent with a tool. If you still need to look something up, do that now. " +
            "Otherwise call the reply tool, in the user's language, with the music in \"cards\" or \"discoveries\" and not in the text."
        const val NOT_JSON = "The arguments weren't a JSON object, or they were cut off. Send them again, and shorter."
    }
}
