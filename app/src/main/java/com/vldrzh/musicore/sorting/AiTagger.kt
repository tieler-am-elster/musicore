package com.vldrzh.musicore.sorting

import com.vldrzh.musicore.data.SongInfo
import com.vldrzh.musicore.data.SongSort

/** Asks the model for the genres, moods and scales of songs that were not sorted by a full run, such as ones about to be added. */
object AiTagger {
    private const val MAX_OUTPUT_PER_SONG = 250

    /**
     * The sorts the answer covers, by the [SongInfo.id] given in [songs]; a song the model skipped or got wrong is missing.
     * Failures of the model or the connection are thrown, so that nothing is half done.
     */
    suspend fun tag(model: ChatModel, songs: List<SongInfo>, genres: List<String>): Map<Long, SongSort> {
        val sorts = LinkedHashMap<Long, SongSort>()
        for (batch in songs.chunked(SongSorter.BATCH)) {
            val answer = model.complete(SortPrompt.SYSTEM, SortPrompt.user(batch, genres), SortPrompt.SCHEMA, batch.size * MAX_OUTPUT_PER_SONG)
            answer.text?.let { sorts += SortPrompt.parse(it, batch) }
        }
        return sorts
    }
}
