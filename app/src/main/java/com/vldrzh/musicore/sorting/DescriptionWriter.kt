package com.vldrzh.musicore.sorting

import com.vldrzh.musicore.data.DescriptionStore
import com.vldrzh.musicore.data.Subject
import com.vldrzh.musicore.data.ToDescribe
import java.io.IOException
import kotlinx.coroutines.delay

/** The model, asked in the way descriptions need. */
fun interface DescribeModel {
    suspend fun describe(system: String, user: String, maxTokens: Int): Completion
}

data class DescribeProgress(val written: Int, val total: Int, val spent: Double)

/** Writes descriptions in batches. Each batch is saved at once, so a stopped run can go on later. */
class DescriptionWriter(
    private val store: DescriptionStore,
    private val model: DescribeModel,
    private val price: Price,
    private val cap: Double,
    private val retryDelayMs: Long = 10_000,
) {
    suspend fun run(onProgress: suspend (DescribeProgress) -> Unit = {}): SortEnd {
        val items = store.missing()
        var spent = 0.0
        var written = 0
        var emptyBatches = 0
        onProgress(DescribeProgress(0, items.size, spent))
        for (batch in items.chunked(BATCH)) {
            if (spent + cost(batch.size, MAX_OUTPUT_PER_ITEM, price) > cap) return SortEnd.CAP_REACHED
            val (texts, cost) = ask(batch)
            spent += cost
            store.saveAi(texts)
            written += texts.size
            onProgress(DescribeProgress(written, items.size, spent))
            emptyBatches = if (texts.isEmpty()) emptyBatches + 1 else 0
            if (emptyBatches == 2) {
                throw ModelException("This model's answers don't fit what Musicore asked for. Try another model.", retry = false)
            }
        }
        return SortEnd.FINISHED
    }

    /** Writes the description of one thing again, which replaces an AI text and never the user's. Returns what it cost. */
    suspend fun again(subject: Subject): Double {
        val item = store.describe(subject) ?: return 0.0
        val (texts, cost) = ask(listOf(item))
        store.saveAi(texts)
        if (texts.isEmpty()) throw ModelException("The model gave no description. Try again.", retry = true)
        return cost
    }

    private suspend fun ask(batch: List<ToDescribe>): Pair<Map<Subject, String>, Double> {
        var attempt = 1
        while (true) {
            try {
                val answer = model.describe(DescriptionPrompt.SYSTEM, DescriptionPrompt.user(batch), batch.size * MAX_OUTPUT_PER_ITEM)
                return (answer.text?.let { DescriptionPrompt.parse(it, batch) } ?: emptyMap()) to answer.cost
            } catch (e: IOException) {
                val mayPass = (e as? ModelException)?.retry ?: true
                if (!mayPass || attempt == ATTEMPTS) throw e
                delay(retryDelayMs * attempt)
                attempt++
            }
        }
    }

    companion object {
        const val BATCH = 25
        private const val ATTEMPTS = 3
        private const val INPUT_PER_BATCH = 500
        private const val INPUT_PER_ITEM = 40
        private const val OUTPUT_PER_ITEM = 70
        private const val MAX_OUTPUT_PER_ITEM = 140

        fun estimate(items: Int, price: Price): Double = cost(items, OUTPUT_PER_ITEM, price)

        private fun cost(items: Int, outputPerItem: Int, price: Price): Double {
            val batches = (items + BATCH - 1) / BATCH
            return (batches * INPUT_PER_BATCH + items * INPUT_PER_ITEM) * price.input + items * outputPerItem * price.output
        }
    }
}
