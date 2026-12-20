package com.vldrzh.musicore.sorting

import com.vldrzh.musicore.data.SongInfo
import com.vldrzh.musicore.data.SongSort
import com.vldrzh.musicore.data.SortDao
import java.io.IOException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay

enum class SortEnd { FINISHED, CAP_REACHED }

data class SortProgress(val sorted: Int, val total: Int, val spent: Double)

/** Sorts every unsorted song in batches. Each batch is saved at once, so a stopped run can go on later. */
class SongSorter(
    private val dao: SortDao,
    private val model: ChatModel,
    private val price: Price,
    private val cap: Double,
    private val retryDelayMs: Long = 10_000,
) {
    /** [spentBefore] is what an interrupted earlier part of the same run has already cost. */
    suspend fun run(spentBefore: Double = 0.0, onProgress: suspend (SortProgress) -> Unit = {}): SortEnd {
        val songs = dao.unsorted()
        var spent = spentBefore
        var sorted = 0
        var emptyRounds = 0
        onProgress(SortProgress(0, songs.size, spent))
        for (round in songs.chunked(BATCH).chunked(PARALLEL)) {
            if (spent + round.sumOf { worstCost(it.size, price) } > cap) return SortEnd.CAP_REACHED
            val genres = dao.commonGenres(GENRES_SENT)
            val results = coroutineScope {
                round.map { batch -> async { runCatching { ask(batch, genres) } } }.awaitAll()
            }
            // Keep and count what succeeded before passing on the failure of another batch.
            val done = results.mapNotNull { it.getOrNull() }
            spent += done.sumOf { it.second }
            done.forEach { dao.save(it.first) }
            val added = done.sumOf { it.first.size }
            sorted += added
            onProgress(SortProgress(sorted, songs.size, spent))
            results.firstNotNullOfOrNull { it.exceptionOrNull() }?.let { throw it }

            emptyRounds = if (added == 0) emptyRounds + 1 else 0
            if (emptyRounds == 2) {
                throw ModelException("This model's answers don't fit what Musicore asked for. Try another model.", retry = false)
            }
        }
        return SortEnd.FINISHED
    }

    private suspend fun ask(batch: List<SongInfo>, genres: List<String>): Pair<Map<Long, SongSort>, Double> {
        var attempt = 1
        while (true) {
            try {
                val answer = model.complete(
                    SortPrompt.SYSTEM,
                    SortPrompt.user(batch, genres),
                    SortPrompt.SCHEMA,
                    batch.size * MAX_OUTPUT_PER_SONG,
                )
                return (answer.text?.let { SortPrompt.parse(it, batch) } ?: emptyMap()) to answer.cost
            } catch (e: IOException) {
                val mayPass = (e as? ModelException)?.retry ?: true
                if (!mayPass || attempt == ATTEMPTS) throw e
                delay(retryDelayMs * attempt)
                attempt++
            }
        }
    }

    companion object {
        const val BATCH = 40
        private const val PARALLEL = 3
        private const val ATTEMPTS = 3
        private const val GENRES_SENT = 80

        // Rough token counts, on the high side for real titles.
        private const val INPUT_PER_BATCH = 1_500
        private const val INPUT_PER_SONG = 45
        private const val OUTPUT_PER_SONG = 120
        private const val MAX_OUTPUT_PER_SONG = 250

        fun estimate(songs: Int, price: Price): Double = cost(songs, price, OUTPUT_PER_SONG)

        private fun worstCost(songs: Int, price: Price): Double = cost(songs, price, MAX_OUTPUT_PER_SONG)

        private fun cost(songs: Int, price: Price, outputPerSong: Int): Double {
            val batches = (songs + BATCH - 1) / BATCH
            return (batches * INPUT_PER_BATCH + songs * INPUT_PER_SONG) * price.input + songs * outputPerSong * price.output
        }
    }
}
