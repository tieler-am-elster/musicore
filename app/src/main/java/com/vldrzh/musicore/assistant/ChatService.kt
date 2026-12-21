package com.vldrzh.musicore.assistant

import com.vldrzh.musicore.sorting.ModelException
import com.vldrzh.musicore.data.AiSpend
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.put

/** A tool the model wants to use. [arguments] is null when the model didn't write them as a JSON object. */
data class ToolCall(val id: String, val name: String, val arguments: JsonObject?)

/** One answer of the model. [message] goes back to it unchanged, as some models need their own notes returned. */
data class ModelTurn(val message: JsonObject, val cost: Double = 0.0) {
    val text: String? get() = message.text("content")

    val calls: List<ToolCall>
        get() = message.objects("tool_calls").mapNotNull { call ->
            val function = call.child("function") ?: return@mapNotNull null
            ToolCall(call.text("id").orEmpty(), function.text("name").orEmpty(), parseObject(function.text("arguments") ?: "{}"))
        }
}

/** A model that can call tools. [mustCall] names a tool it has to call now, if any, or is [ANY_TOOL]. */
fun interface ChatService {
    suspend fun next(messages: List<JsonObject>, tools: JsonArray, mustCall: String?): ModelTurn

    companion object {
        /** Leaves the choice to the model, as long as it calls a tool. */
        const val ANY_TOOL = "*"
    }
}

/** Talks to any endpoint that follows OpenAI's chat completions; OpenRouter unless [base] says otherwise. */
class OpenAiChat(
    private val apiKey: String,
    private val model: String,
    private val base: String = OPENROUTER,
    /** Lets the model search the web, on OpenRouter's side, when it decides to. */
    private val webSearch: Boolean = false,
) : ChatService {

    override suspend fun next(messages: List<JsonObject>, tools: JsonArray, mustCall: String?): ModelTurn {
        if (webSearch) {
            try {
                return ask(messages, JsonArray(tools + WEB_SEARCH), mustCall)
            } catch (e: ModelException) {
                // A model or host that can't take the search tool still answers without it.
                if (e.retry || e.message?.startsWith("The model service refused") != true) throw e
            }
        }
        return ask(messages, tools, mustCall)
    }

    private suspend fun ask(messages: List<JsonObject>, tools: JsonArray, mustCall: String?): ModelTurn {
        val choice = when (mustCall) {
            null -> JsonPrimitive("auto")
            ChatService.ANY_TOOL -> JsonPrimitive("required")
            else -> buildJsonObject {
                put("type", "function")
                put("function", buildJsonObject { put("name", mustCall) })
            }
        }
        val body = buildJsonObject {
            put("model", model)
            put("messages", JsonArray(messages))
            put("tools", tools)
            put("tool_choice", choice)
            put("max_tokens", MAX_TOKENS)
            // OpenRouter only: never route to a host that would ignore the tools.
            if (base == OPENROUTER) put("provider", buildJsonObject { put("require_parameters", true) })
        }
        val (status, text) = post(body.toString())
        return read(status, text).also { AiSpend.record(model, it.cost) }
    }

    /** A blocked read can't be interrupted, so stopping closes the connection and doesn't wait for it. */
    private suspend fun post(body: String): Pair<Int, String> = suspendCancellableCoroutine { waiting ->
        val io = Dispatchers.IO.asExecutor()
        val connection = URL("$base/chat/completions").openConnection() as HttpURLConnection
        waiting.invokeOnCancellation { io.execute(connection::disconnect) }
        io.execute { waiting.resumeWith(runCatching { exchange(connection, body) }) }
    }

    private fun exchange(connection: HttpURLConnection, body: String): Pair<Int, String> = try {
        connection.connectTimeout = 20_000
        connection.readTimeout = 120_000
        connection.doOutput = true
        connection.setRequestProperty("Authorization", "Bearer $apiKey")
        connection.setRequestProperty("Content-Type", "application/json")
        connection.outputStream.use { it.write(body.toByteArray()) }
        val status = connection.responseCode
        val stream = if (status < 400) connection.inputStream else connection.errorStream
        status to stream?.use { it.readBytes().decodeToString() }.orEmpty()
    } finally {
        connection.disconnect()
    }

    companion object {
        const val OPENROUTER = "https://openrouter.ai/api/v1"
        private const val MAX_TOKENS = 4_000

        /** OpenRouter's own search tool: it runs there, and the model gets the results without a call from Musicore. */
        private val WEB_SEARCH = buildJsonObject {
            put("type", "openrouter:web_search")
            put("parameters", buildJsonObject { put("max_results", 5) })
        }

        fun read(status: Int, text: String): ModelTurn {
            val json = parseObject(text)
            if (status != 200) throw failure(status, json)
            if (json == null) throw ModelException("The model service sent an answer Musicore can't read.", retry = true)
            // A failure after the model started still arrives with status 200.
            json.child("error")?.let { throw failure(it.int("code") ?: 0, json) }
            val choice = json.objects("choices").firstOrNull()
            choice?.child("error")?.let { throw failure(it.int("code") ?: 0, choice) }
            val message = choice?.child("message") ?: throw ModelException("The model service sent an empty answer.", retry = true)
            return ModelTurn(message, (json.child("usage")?.get("cost") as? JsonPrimitive)?.doubleOrNull ?: 0.0)
        }

        private fun failure(status: Int, json: JsonObject?): IOException {
            val detail = json?.child("error")?.text("message") ?: "error $status"
            return when (status) {
                401 -> ModelException("The API key wasn't accepted. Check it in Settings.", retry = false)
                402 -> ModelException("Your account or API key is out of credit.", retry = false)
                404 -> ModelException("The chat model can't be used: $detail. Choose another one in Settings.", retry = false)
                408, 429, in 500..599 -> ModelException("The model service is busy: $detail", retry = true)
                else -> ModelException("The model service refused the request: $detail", retry = false)
            }
        }
    }
}

internal fun parseObject(text: String): JsonObject? = try {
    Json.parseToJsonElement(text) as? JsonObject
} catch (_: IllegalArgumentException) { // Kotlin's JSON errors are of this kind.
    null
}
