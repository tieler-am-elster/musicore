package com.vldrzh.musicore.sorting

import com.vldrzh.musicore.data.AiSpend
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * An answer and what it cost in US dollars. [text] is null when the model gave nothing usable.
 * [sources] are the web pages a search-backed answer cites.
 */
data class Completion(val text: String?, val cost: Double, val sources: List<String> = emptyList())

/** US dollars per token. */
data class Price(val input: Double, val output: Double)

/** [retry] is true for trouble that may pass by itself, such as a rate limit. */
class ModelException(message: String, val retry: Boolean) : IOException(message)

fun interface ChatModel {
    suspend fun complete(system: String, user: String, schema: JSONObject, maxTokens: Int): Completion
}

/** Like [ChatModel], but the model may search the web first, on review sites only when [reviewSitesOnly]. */
fun interface ResearchModel {
    suspend fun research(system: String, user: String, schema: JSONObject, maxTokens: Int, reviewSitesOnly: Boolean): Completion
}

class OpenRouter(private val apiKey: String, private val model: String) : ChatModel, ResearchModel {

    override suspend fun complete(system: String, user: String, schema: JSONObject, maxTokens: Int): Completion =
        chat(system, user, schema, maxTokens, web = null)

    override suspend fun research(system: String, user: String, schema: JSONObject, maxTokens: Int, reviewSitesOnly: Boolean): Completion =
        chat(system, user, schema, maxTokens, web = reviewSitesOnly)

    /** [web] is null for no search, else whether the search is limited to review sites. */
    private suspend fun chat(system: String, user: String, schema: JSONObject, maxTokens: Int, web: Boolean?): Completion {
        val body = JSONObject()
            .put("model", model)
            .put(
                "messages",
                JSONArray()
                    .put(JSONObject().put("role", "system").put("content", system))
                    .put(JSONObject().put("role", "user").put("content", user)),
            )
            .put("max_tokens", maxTokens)
            .put("reasoning", JSONObject().put("enabled", false))
            .put("provider", JSONObject().put("require_parameters", true))
            .put(
                "response_format",
                JSONObject().put("type", "json_schema")
                    .put("json_schema", JSONObject().put("name", "answer").put("strict", true).put("schema", schema)),
            )
        if (web != null) {
            // Up to 10 results cost the same fee as 5.
            val search = JSONObject().put("id", "web").put("engine", "exa").put("max_results", 10)
            if (web) search.put("include_domains", JSONArray(REVIEW_SITES))
            body.put("plugins", JSONArray().put(search))
        }
        val (status, text) = request("chat/completions", body)
        return parseCompletion(status, text).also { AiSpend.record(model, it.cost) }
    }

    /** Checks the key without spending anything. */
    suspend fun checkKey() {
        val (status, text) = request("key", null)
        if (status != 200) throw error(status, text)
    }

    suspend fun price(): Price {
        val (status, text) = request("models", null)
        if (status != 200) throw error(status, text)
        return parsePrice(text, model) ?: throw ModelException("OpenRouter has no model called \"$model\".", retry = false)
    }

    private suspend fun request(path: String, body: JSONObject?): Pair<Int, String> = runInterruptible(Dispatchers.IO) {
        val connection = URL("https://openrouter.ai/api/v1/$path").openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 20_000
            connection.readTimeout = 180_000
            connection.setRequestProperty("Authorization", "Bearer $apiKey")
            if (body != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.outputStream.use { it.write(body.toString().toByteArray()) }
            }
            val status = connection.responseCode
            val stream = if (status < 400) connection.inputStream else connection.errorStream
            status to stream?.use { it.readBytes().decodeToString() }.orEmpty()
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        /** Where reviews and descriptions of the sound are found, rather than track lists and store pages. */
        val REVIEW_SITES = listOf(
            "metal-archives.com", "metalstorm.net", "rateyourmusic.com", "allmusic.com", "wikipedia.org",
            "bandcamp.com", "discogs.com", "pitchfork.com", "angrymetalguy.com", "sputnikmusic.com",
            "vgmdb.net", "invisibleoranges.com",
        )

        fun parseCompletion(status: Int, text: String): Completion {
            if (status != 200) throw error(status, text)
            val json = try {
                JSONObject(text)
            } catch (e: JSONException) {
                throw ModelException("OpenRouter sent an answer Musicore can't read.", retry = true)
            }
            // A failure after the model started still arrives with status 200.
            json.optJSONObject("error")?.let { throw error(it.optInt("code"), text) }
            val choice = json.optJSONArray("choices")?.optJSONObject(0)
            val cost = json.optJSONObject("usage")?.optDouble("cost", 0.0) ?: 0.0
            val message = choice?.optJSONObject("message")
            val usable = choice != null && !choice.has("error") && message != null && !message.isNull("content")
            val sources = message?.optJSONArray("annotations")?.let { notes ->
                (0 until notes.length()).mapNotNull { i ->
                    notes.optJSONObject(i)?.optJSONObject("url_citation")?.optString("url")?.takeIf { it.isNotBlank() }
                }
            }.orEmpty()
            return Completion(if (usable) message!!.getString("content") else null, cost, sources)
        }

        fun parsePrice(text: String, model: String): Price? {
            val models = JSONObject(text).getJSONArray("data")
            for (i in 0 until models.length()) {
                val item = models.getJSONObject(i)
                if (item.getString("id") != model) continue
                val pricing = item.getJSONObject("pricing")
                return Price(pricing.getString("prompt").toDouble(), pricing.getString("completion").toDouble())
            }
            return null
        }

        private fun error(status: Int, text: String): ModelException {
            val detail = try {
                JSONObject(text).getJSONObject("error").getString("message")
            } catch (e: JSONException) {
                "error $status"
            }
            return when (status) {
                401 -> ModelException("OpenRouter didn't accept the API key.", retry = false)
                402 -> ModelException("Your OpenRouter account or key is out of credit.", retry = false)
                408, 429, in 500..599 -> ModelException("OpenRouter is busy: $detail", retry = true)
                else -> ModelException("OpenRouter refused the request: $detail", retry = false)
            }
        }
    }
}
