package com.vldrzh.musicore.assistant

import com.vldrzh.musicore.data.ReplyBlock
import com.vldrzh.musicore.data.Suggestion
import com.vldrzh.musicore.sorting.ModelException
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.jsonArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class AssistantTest {
    private val library = Fixture.library
    private val roads = Fixture.id("Roads")
    private val findRoads = calls("search_library" to """{"text":"roads portishead"}""")

    private fun answer(
        model: ChatService,
        history: List<Exchange> = emptyList(),
        options: AssistantOptions = AssistantOptions(),
        cap: Double = 1.0,
        onStep: (String) -> Unit = {},
    ) = runBlocking { Assistant(model, library, MOODS, options, cap, retryDelayMs = 1).answer(history, "Hello", onStep) }

    private fun fails(model: ChatService, cap: Double = 1.0): ModelException = assertThrows(ModelException::class.java) { answer(model, cap = cap) }

    @Test
    fun cardsComeFromTheLibraryAndOnlyTheReasonFromTheModel() {
        val steps = mutableListOf<String>()
        val model = ScriptedModel(
            findRoads,
            calls("reply" to """{"text":"One slow song.","cards":[{"id":"s$roads","title":"Wrong title","reason":"Slow and sad."},{"id":"s$roads","reason":"Again"}]}""", cost = 0.25),
        )
        val reply = answer(model, onStep = steps::add)
        assertEquals(
            listOf(
                ReplyBlock.Text("One slow song.", "Searched your library: “roads portishead”"),
                ReplyBlock.One(Suggestion.Song(library.songs.getValue(roads).videoId, "Roads", "Portishead", "Dummy", 240_000, "Slow and sad.")),
            ),
            reply.blocks,
        )
        assertEquals(listOf("s$roads Roads by Portishead"), reply.shown)
        assertEquals(listOf("“roads portishead”"), steps)
        assertEquals(0.25, reply.cost, 1e-9)
        assertEquals(2, reply.steps)
        assertNull(reply.proposal)
    }

    @Test
    fun madeUpIdsAreSentBackOnceAndThenDropped() {
        // s101 exists, but no tool returned it in this conversation.
        val wrong = calls("reply" to """{"text":"Here.","cards":[{"id":"s101","reason":"x"},{"id":"s$roads","reason":"y"},{"id":"c1","reason":"z"}]}""")
        val model = ScriptedModel(findRoads, wrong, wrong)
        val reply = answer(model)
        assertTrue(model.result(2).text("error")!!.contains("s101, c1"))
        assertEquals(listOf("s$roads Roads by Portishead"), reply.shown)
    }

    @Test
    fun aDiscoveryThatTheLibraryHasBecomesALibraryCard() {
        val model = ScriptedModel(
            calls(
                "reply" to """{"text":"New to you.","discoveries":[
                    {"kind":"album","artist":"Year of No Light","title":"Ausserwelt","year":2010,"reason":"Close in sound."},
                    {"kind":"album","artist":"russian circles","title":"STATION","reason":"Heavy."},
                    {"kind":"artist","artist":"Pelican","reason":"Riffs."},
                    {"kind":"song","artist":"No title","reason":"x"}]}""",
            ),
        )
        val (_, owned, outside) = answer(model).blocks
        assertEquals(listOf("Station", "Pelican"), (owned as ReplyBlock.Carousel).items.map { (it as? Suggestion.Album)?.title ?: (it as Suggestion.Artist).name })
        assertEquals(ReplyBlock.One(Suggestion.Outside(Suggestion.Kind.ALBUM, "Year of No Light", "Ausserwelt", 2010, "Close in sound.")), outside)
    }

    @Test
    fun theUsersChoicesHold() {
        val options = AssistantOptions(suggestOutside = false, showSearched = false, includeSaved = false)
        val model = ScriptedModel(
            calls("search_library" to """{"artist":"metallica","saved":false}"""),
            calls("reply" to """{"text":"Hm.","discoveries":[{"kind":"artist","artist":"Isis","reason":"x"}]}"""),
        )
        assertEquals(listOf(ReplyBlock.Text("Hm.")), answer(model, options = options).blocks)
        assertFalse(model.result(1).toString().contains("saved"))
        assertEquals(1, model.result(1).int("found"))
        assertFalse(Prompt.tools(MOODS, options).toString().contains("discoveries"))
        assertTrue(Prompt.system(library, MOODS, options).contains("turned off"))
    }

    @Test
    fun changesWaitForTheUser() {
        val model = ScriptedModel(
            calls("propose_changes" to """{"operations":[{"op":"create_collection","name":"Night drive"},{"op":"move_songs","collection":"c1","to":"Night drive","match":{"genres":["post-rock"]}}]}"""),
            calls("save_song" to """{"items":["s$roads"]}"""),
            calls("search_library" to """{"text":"roads"}"""),
            calls("save_song" to """{"items":["s$roads"]}""", "reply" to """{"text":"This is what I suggest."}"""),
        )
        val proposal = answer(model).proposal!!
        // Saving a song that no tool had returned was refused, and the collection change was kept.
        assertTrue(model.result(2).text("error")!!.contains("didn't come from a tool"))
        assertEquals(listOf(ChangeKind.NEW, ChangeKind.MOVE, ChangeKind.SAVE), proposal.lines.map { it.kind })
        assertEquals(ProposalStatus.PENDING, proposal.status)
        assertEquals(listOf("Ashes in the Snow", "Pure as Snow", "Your Hand in Mine", "First Breath After Coma").toSet(), Fixture.titles(proposal.changes.collections.last().after!!.songs).toSet())
        assertEquals(listOf(roads), proposal.changes.saved)
    }

    @Test
    fun wrongOperationsAreExplainedAndNothingIsProposed() {
        val model = ScriptedModel(
            calls("propose_changes" to """{"operations":[{"op":"rename_collection","collection":"c1","name":"Good"},{"op":"delete_everything"},{"op":"add_tag","tag_kind":"mood","name":"sleepy","match":{"artist":"mono"}}]}"""),
            calls("propose_changes" to """{"operations":[]}"""),
            calls("drop_tables" to "{}"),
            calls("search_library" to "{not json"),
            calls("reply" to """{"text":"I couldn't do that."}"""),
        )
        val reply = answer(model)
        val error = model.result(1).text("error")!!
        assertTrue(error.contains("Operation 2") && error.contains("Operation 3") && !error.contains("Operation 1"))
        assertTrue(model.result(3).text("error")!!.contains("no tool called"))
        assertTrue(model.result(4).text("error")!!.contains("JSON"))
        assertNull(reply.proposal)
        assertEquals(listOf(ReplyBlock.Text("I couldn't do that.")), reply.blocks)
    }

    @Test
    fun aReplyWaitsForTheResultsItNeeds() {
        val both = calls("search_library" to """{"text":"roads"}""", "reply" to """{"text":"You have nothing."}""")
        val model = ScriptedModel(both, calls("reply" to """{"text":"You have Roads.","cards":[{"id":"s$roads","reason":"It is there."}]}"""))
        assertEquals("You have Roads.", (answer(model).blocks.first() as ReplyBlock.Text).text)
        // Every call needs a result, or the next request is refused by the service.
        assertEquals(2, model.sent[1].count { it.text("role") == "tool" })
    }

    @Test
    fun anEmptyAnswerGetsAnotherTry() {
        assertEquals("Hi.", (answer(ScriptedModel(says(null), calls("reply" to """{"text":"Hi."}"""))).blocks.single() as ReplyBlock.Text).text)
    }

    @Test
    fun aReplyWrittenAsTextStillCounts() {
        val arguments = """{"text":"One slow song.","cards":[{"id":"s$roads","reason":"Sad."}]}"""
        for (text in listOf(arguments, "Here you go.\n\n```json\n$arguments\n```", """{"name":"reply","arguments":$arguments}""", """{"type":"function","function":{"name":"reply","parameters":$arguments}}""")) {
            val reply = answer(ScriptedModel(findRoads, says(text)))
            assertEquals("One slow song.", (reply.blocks.first() as ReplyBlock.Text).text)
            assertEquals(listOf("s$roads Roads by Portishead"), reply.shown)
            assertEquals(json(arguments), json(reply.written))
        }
        // Made-up IDs are sent back here too.
        val reply = answer(ScriptedModel(findRoads, says("""{"text":"Two.","cards":[{"id":"s101","reason":"x"}]}"""), says(arguments)))
        assertEquals(listOf("s$roads Roads by Portishead"), reply.shown)
    }

    @Test
    fun aPlainAnswerIsAskedForAgainOnce() {
        val model = ScriptedModel(says("Let me look."), findRoads, calls("reply" to """{"text":"Found it."}"""))
        assertEquals("Found it.", (answer(model).blocks.single() as? ReplyBlock.Text)?.text)
        assertEquals(listOf(null, ChatService.ANY_TOOL, null), model.forced)

        assertEquals(listOf(ReplyBlock.Text("Still no tool.")), answer(ScriptedModel(says("No tool."), says("Still no tool."))).blocks)
    }

    @Test
    fun aPlainAnswerIsKeptWhenTheModelCannotBeMadeToUseATool() {
        val asked = mutableListOf<String?>()
        val script = ScriptedModel(says("Hi."), calls("reply" to """{"text":"Hello."}"""))
        val refusing = ChatService { messages, tools, mustCall ->
            asked += mustCall
            if (mustCall == null) script.next(messages, tools, null) else throw ModelException("not supported", retry = false)
        }
        // Asked again without the demand, which is often enough.
        assertEquals(listOf(ReplyBlock.Text("Hello.")), answer(refusing).blocks)
        assertEquals(listOf(null, ChatService.ANY_TOOL, null), asked)

        var first = true
        val failing = ChatService { _, _, _ -> if (first) says("Hi.").also { first = false } else throw ModelException("out of credit", retry = false) }
        assertEquals(listOf(ReplyBlock.Text("Hi.")), answer(failing).blocks)
    }

    @Test
    fun earlierAnswersComeBackInTheModelsOwnForm() {
        val shown = Reply(
            listOf(ReplyBlock.Text("One.")),
            Proposal(listOf(ChangeLine(ChangeKind.RENAME, "Rename collection", "A → B")), ChangeSet(), ProposalStatus.APPLIED),
            """{"text":"One."}""",
            listOf("s$roads Roads by Portishead"),
        )
        val model = ScriptedModel(calls("reply" to """{"text":"Again.","cards":[{"id":"s$roads","reason":"Same."}]}"""))
        val reply = answer(model, history = listOf(Exchange("First", shown)))
        // An ID from an earlier answer still counts as known.
        assertEquals(1, reply.shown.size)
        val messages = model.sent.single()
        assertEquals(listOf("system", "user", "assistant", "tool", "user"), messages.map { it.text("role") })
        assertEquals(messages[2]["tool_calls"]!!.jsonArray.size, 1)
        assertTrue(messages[3].text("content")!!.contains("The user applied these changes."))
    }

    @Test
    fun stopsAtTheCapAndAfterTooManySteps() {
        assertTrue(fails(ScriptedModel(calls("search_library" to "{}", cost = 0.6), calls("search_library" to "{}", cost = 0.6)), cap = 1.0).message!!.contains("spending cap"))
        val endless = ScriptedModel(*Array(8) { calls("search_library" to "{}") })
        assertTrue(fails(endless).message!!.contains("didn't come to an answer"))
        assertEquals(List(7) { null } + "reply", endless.forced)
    }

    @Test
    fun onlyTroubleThatMayPassIsRetried() {
        var tries = 0
        val busy = ChatService { _, _, _ -> if (++tries < 3) throw ModelException("busy", retry = true) else calls("reply" to """{"text":"Hi."}""") }
        answer(busy)
        assertEquals(3, tries)

        tries = 0
        fails(ChatService { _, _, _ -> tries++; throw ModelException("no credit", retry = false) })
        assertEquals(1, tries)
    }

    @Test
    fun theStandingContextIsSmallAndNamesWhatIsThere() {
        val prompt = Prompt.system(library, MOODS, AssistantOptions())
        assertTrue(prompt.contains("c1 Focus (8 songs)"))
        assertTrue(prompt.contains("post-rock (5)"))
        assertFalse(prompt.contains("Mladić"))
        assertTrue("${prompt.length} characters", prompt.length < 9_000)
        assertEquals(7, Prompt.tools(MOODS, AssistantOptions()).size)
    }

    @Test
    fun readingToolsDescribeItems() = runBlocking {
        val tools = Tools(library, MOODS, AssistantOptions(), emptyList())
        val albums = tools.run("search_library", json("""{"kind":"albums","genres":["drone"],"limit":1}"""))
        assertEquals(2, albums.int("found"))
        val album = albums.objects("albums").single()
        assertEquals("And Their Refinement of the Decline", album.text("title"))
        assertEquals("energy 1, tempo 1, complexity 1, variation 1, density 2", album.text("sound"))
        assertEquals(2, tools.run("get_item", json("""{"id":"${album.text("id")}"}""")).objects("songs").size)
        assertEquals(8, tools.run("get_collection", json("""{"id":"c1"}""")).objects("songs").size)
        // Only what was handed out counts: the second album was counted but not shown.
        assertEquals(1, library.songsByAlbum.keys.count { tools.knows(Ref(Ref.ALBUM, it)) })
    }
}
