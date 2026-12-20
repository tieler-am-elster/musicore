package com.vldrzh.musicore.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.vldrzh.musicore.assistant.ChangeKind
import com.vldrzh.musicore.assistant.ChangeLine
import com.vldrzh.musicore.assistant.ChangeSet
import com.vldrzh.musicore.assistant.CollectionChange
import com.vldrzh.musicore.assistant.CollectionState
import com.vldrzh.musicore.assistant.Proposal
import com.vldrzh.musicore.assistant.ProposalStatus
import com.vldrzh.musicore.assistant.Reply
import com.vldrzh.musicore.assistant.TagRow
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ChatStoreTest {
    private val file = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, "chats-test.json")
    private val chat = Chat(7, "Night drive", listOf("Something dark \"and\" slow", "Без вокала, bitte"), 1_000, pinned = true, example = "PICKS")

    @After
    fun tearDown() {
        file.delete()
    }

    @Test
    fun chatsSurviveReopening() = runBlocking {
        val chats = Chats(listOf(chat, chat.copy(id = 8, pinned = false, example = null, messages = emptyList())), openId = 8)
        ChatStore(file).save(chats).join()
        assertEquals(chats, ChatStore(file).load())

        ChatStore(file).save(chats.copy(openId = null)).join()
        assertNull(ChatStore(file).load()!!.openId)
    }

    @Test
    fun repliesSurviveReopening() = runBlocking {
        val proposal = Proposal(
            listOf(ChangeLine(ChangeKind.RENAME, "Rename collection", "Old → New")),
            ChangeSet(
                collections = listOf(CollectionChange(3, CollectionState("Old", listOf(1, 2)), CollectionState("New", listOf(2, 1)))),
                addedTags = listOf(TagRow(1, TagKind.GENRE, "shoegaze", Origin.USER)),
            ),
            ProposalStatus.APPLIED,
        )
        val answer = Reply(listOf(ReplyBlock.Text("Done.")), proposal, """{"text":"Done."}""", listOf("c3 New"), 0.0012, 3)
        val chats = Chats(listOf(chat.copy(example = null, replies = mapOf(1 to answer))), openId = 7)
        ChatStore(file).save(chats).join()
        assertEquals(chats, ChatStore(file).load())
    }

    @Test
    fun chatsFromBeforeTheAssistantStillLoad() = runBlocking {
        ChatStore(file).save(Chats(listOf(chat), 7)).join()
        val text = file.readText()
        assertTrue(text.contains("\"replies\":[]"))
        file.writeText(text.replace("\"replies\":[]", "\"other\":0"))
        assertEquals(listOf(chat), ChatStore(file).load()!!.all)
    }

    @Test
    fun theLastOfManySavesWins() = runBlocking {
        val store = ChatStore(file)
        (1..20L).map { store.save(Chats(listOf(chat.copy(id = it)), it)) }.forEach { it.join() }
        assertEquals(20L, store.load()!!.openId)
    }

    @Test
    fun missingOrBrokenFileCountsAsNothingSaved() {
        assertNull(ChatStore(file).load())
        file.writeText("{\"chats\":")
        assertNull(ChatStore(file).load())
    }

    @Test
    fun searchNeedsEveryWordInTitleOrMessages() {
        assertTrue(chat.matches(""))
        assertTrue(chat.matches(" drive  DARK "))
        assertTrue(chat.matches("вокала"))
        assertFalse(chat.matches("drive loud"))
        assertEquals("Something dark \"and\" slow", chat.preview("dark"))
        assertEquals("Без вокала, bitte", chat.preview("drive"))
    }
}
