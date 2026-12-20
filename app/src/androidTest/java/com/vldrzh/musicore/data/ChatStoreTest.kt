package com.vldrzh.musicore.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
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
