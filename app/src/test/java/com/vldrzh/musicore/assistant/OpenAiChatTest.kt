package com.vldrzh.musicore.assistant

import com.sun.net.httpserver.HttpServer
import com.vldrzh.musicore.sorting.ModelException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenAiChatTest {
    private val answer = """{"choices":[{"finish_reason":"tool_calls","message":{"role":"assistant","content":null,"reasoning_details":[{"x":1}],
        "tool_calls":[{"id":"a","type":"function","function":{"name":"search_library","arguments":"{\"text\":\"x\"}"}},
        {"id":"b","type":"function","function":{"name":"reply","arguments":"{cut off"}}]}}],"usage":{"cost":0.002}}"""

    @Test
    fun readsToolCallsAndCost() {
        val turn = OpenAiChat.read(200, answer)
        assertEquals(0.002, turn.cost, 1e-9)
        assertNull(turn.text)
        assertEquals(ToolCall("a", "search_library", json("""{"text":"x"}""")), turn.calls[0])
        assertNull(turn.calls[1].arguments)
        assertTrue("reasoning_details" in turn.message)
    }

    @Test
    fun saysWhatWentWrong() {
        fun failure(status: Int, text: String) = assertThrows(ModelException::class.java) { OpenAiChat.read(status, text) }
        assertFalse(failure(401, "{}").retry)
        assertFalse(failure(402, "<html>").retry)
        assertTrue(failure(429, """{"error":{"message":"slow down"}}""").let { it.retry && it.message!!.contains("slow down") })
        assertTrue(failure(200, """{"error":{"code":502,"message":"down"}}""").retry)
        assertTrue(failure(200, """{"choices":[{"error":{"code":502,"message":"down"}}]}""").retry)
        assertTrue(failure(200, "").retry)
    }

    /** The whole way over HTTP, against a server on this computer. */
    @Test
    fun sendsWhatTheServiceExpects() = runBlocking {
        var path = ""
        var key = ""
        var body = ""
        val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
        server.createContext("/") { exchange ->
            path = exchange.requestURI.path
            key = exchange.requestHeaders.getFirst("Authorization")
            body = exchange.requestBody.readBytes().decodeToString()
            exchange.sendResponseHeaders(200, 0)
            exchange.responseBody.use { it.write(answer.toByteArray()) }
        }
        server.start()
        try {
            val chat = OpenAiChat("test-key", "some/model", "http://127.0.0.1:${server.address.port}/v1")
            val tools = Prompt.tools(MOODS, AssistantOptions())
            chat.next(listOf(json("""{"role":"user","content":"Привет"}""")), tools, mustCall = null)
            assertEquals("/v1/chat/completions", path)
            assertEquals("Bearer test-key", key)
            val sent = json(body)
            assertEquals("some/model", sent.text("model"))
            assertEquals("Привет", sent.objects("messages").single().text("content"))
            assertEquals("auto", sent["tool_choice"]!!.jsonPrimitive.content)
            assertEquals(7, sent.objects("tools").size)

            chat.next(emptyList(), tools, ChatService.ANY_TOOL)
            assertEquals("required", json(body).text("tool_choice"))

            chat.next(emptyList(), tools, mustCall = "reply")
            assertEquals("reply", json(body).child("tool_choice")!!.child("function")!!.text("name"))
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun webSearchIsOfferedAndDroppedWhenTheModelRefusesIt() = runBlocking {
        val bodies = mutableListOf<String>()
        val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
        server.createContext("/") { exchange ->
            val body = exchange.requestBody.readBytes().decodeToString()
            bodies += body
            val refused = "openrouter:web_search" in body && bodies.size == 2
            val answer = if (refused) """{"error":{"code":400,"message":"no search"}}""" else """{"choices":[{"message":{"role":"assistant","content":"ok"}}]}"""
            exchange.sendResponseHeaders(if (refused) 400 else 200, 0)
            exchange.responseBody.use { it.write(answer.toByteArray()) }
        }
        server.start()
        try {
            val chat = OpenAiChat("k", "m", "http://127.0.0.1:${server.address.port}", webSearch = true)
            val tools = Prompt.tools(MOODS, AssistantOptions())
            chat.next(emptyList(), tools, null)
            assertEquals(8, json(bodies[0]).objects("tools").size)
            assertEquals("openrouter:web_search", json(bodies[0]).objects("tools").last().text("type"))
            // The second answer is refused with the tool; the same call goes out again without it.
            assertEquals("ok", chat.next(emptyList(), tools, null).text)
            assertEquals(listOf(8, 8, 7), bodies.map { json(it).objects("tools").size })
            // Off: never offered.
            OpenAiChat("k", "m", "http://127.0.0.1:${server.address.port}").next(emptyList(), tools, null)
            assertEquals(7, json(bodies.last()).objects("tools").size)
        } finally {
            server.stop(0)
        }
    }

    /** A model can take a minute to answer, and Stop must not wait for that. */
    @Test
    fun stoppingDoesNotWaitForTheAnswer() = runBlocking {
        val asked = CountDownLatch(1)
        val end = CountDownLatch(1)
        val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
        server.createContext("/") {
            asked.countDown()
            end.await(20, TimeUnit.SECONDS)
            it.close()
        }
        server.start()
        try {
            val job = launch(Dispatchers.Default) { OpenAiChat("k", "m", "http://127.0.0.1:${server.address.port}").next(emptyList(), Prompt.tools(MOODS, AssistantOptions()), null) }
            assertTrue(withContext(Dispatchers.IO) { asked.await(10, TimeUnit.SECONDS) })
            withTimeout(3_000) { job.cancelAndJoin() }
        } finally {
            end.countDown()
            server.stop(0)
        }
    }
}
