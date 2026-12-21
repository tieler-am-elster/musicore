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

/** Runs [SongSorter] in the background. Android may pause a long run; it then goes on by itself. */
class SortWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val settings = SortSettings(applicationContext)
        val runId = id.toString()
        var last = SortProgress(0, 0, settings.spent(runId))
        return try {
            val apiKey = settings.apiKey ?: throw ModelException("Enter your OpenRouter API key first.", retry = false)
            val model = OpenRouter(apiKey, settings.model)
            val dao = (applicationContext as MusicoreApplication).database.sortDao()
            val rescore = inputData.getBoolean(RESCORE, false)
            val end = SongSorter(dao, model, model.price(), settings.cap, modelName = settings.model, rescore = rescore).run(last.spent) { progress ->
                last = progress
                settings.setSpent(runId, progress.spent)
                setProgress(progress.toData())
            }
            Result.success(Data.Builder().putAll(last.toData()).putString(END, end.name).build())
        } catch (e: IOException) {
            val reason = (e as? ModelException)?.message ?: "Musicore couldn't reach OpenRouter."
            Result.failure(Data.Builder().putAll(last.toData()).putString(ERROR, reason).build())
        }
    }

    companion object {
        const val SORTED = "sorted"
        const val TOTAL = "total"
        const val SPENT = "spent"
        const val END = "end"
        const val ERROR = "error"
        const val WORK = "sort-songs"
        private const val RESCORE = "rescore"

        private fun SortProgress.toData() = workDataOf(SORTED to sorted, TOTAL to total, SPENT to spent)

        fun start(context: Context, rescore: Boolean = false) {
            val request = OneTimeWorkRequestBuilder<SortWorker>()
                .setInputData(workDataOf(RESCORE to rescore))
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(WORK, ExistingWorkPolicy.KEEP, request)
        }

        fun stop(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(WORK)
        }
    }
}
