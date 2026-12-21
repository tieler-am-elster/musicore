package com.vldrzh.musicore.sorting

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.vldrzh.musicore.MusicoreApplication
import java.io.IOException

/** Runs [LibraryResearcher] in the background. It reports progress the same way as [SortWorker]. */
class ResearchWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val settings = SortSettings(applicationContext)
        val runId = id.toString()
        var last = SortProgress(0, 0, settings.spent(runId))
        return try {
            val apiKey = settings.apiKey ?: throw ModelException("Enter your OpenRouter API key first.", retry = false)
            val model = OpenRouter(apiKey, settings.model)
            val dao = (applicationContext as MusicoreApplication).database.researchDao()
            val artists = inputData.getInt(ARTISTS, TRIAL_ARTISTS)
            val albums = inputData.getInt(ALBUMS, TRIAL_ALBUMS)
            val end = LibraryResearcher(dao, model, settings.model, settings.cap).run(artists, albums, last.spent) { progress ->
                last = progress
                settings.setSpent(runId, progress.spent)
                setProgress(progress.toData())
            }
            Result.success(Data.Builder().putAll(last.toData()).putString(SortWorker.END, end.name).build())
        } catch (e: IOException) {
            val reason = (e as? ModelException)?.message ?: "Musicore couldn't reach OpenRouter."
            Result.failure(Data.Builder().putAll(last.toData()).putString(SortWorker.ERROR, reason).build())
        }
    }

    companion object {
        const val WORK = "research-artists"
        const val TRIAL_ARTISTS = 20
        const val TRIAL_ALBUMS = 20
        private const val ARTISTS = "artists"
        private const val ALBUMS = "albums"

        private fun SortProgress.toData() =
            workDataOf(SortWorker.SORTED to sorted, SortWorker.TOTAL to total, SortWorker.SPENT to spent)

        fun start(context: Context, artists: Int = TRIAL_ARTISTS, albums: Int = TRIAL_ALBUMS) {
            val request = OneTimeWorkRequestBuilder<ResearchWorker>()
                .setInputData(workDataOf(ARTISTS to artists, ALBUMS to albums))
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(WORK, ExistingWorkPolicy.KEEP, request)
        }

        fun stop(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(WORK)
        }
    }
}
