package com.vldrzh.musicore

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.vldrzh.musicore.data.Subject
import com.vldrzh.musicore.sorting.DescribeModel
import com.vldrzh.musicore.sorting.DescriptionPrompt
import com.vldrzh.musicore.sorting.DescriptionWriter
import com.vldrzh.musicore.sorting.ModelException
import com.vldrzh.musicore.sorting.OpenRouter
import com.vldrzh.musicore.sorting.Price
import com.vldrzh.musicore.sorting.SortEnd
import com.vldrzh.musicore.sorting.SortSettings
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

data class DescribeOffer(val items: Int, val estimate: Double, val cap: Double, val model: String)

data class DescribeRun(val written: Int, val total: Int, val spent: Double, val capReached: Boolean = false)

/** Writes, edits and locks the descriptions of collections, artists, genres and moods. */
class DescriptionViewModel(application: Application) : AndroidViewModel(application) {
    private val settings = SortSettings(application)
    private val dao = (application as MusicoreApplication).database.descriptionDao()

    var hasKey by mutableStateOf(settings.apiKey != null)
        private set
    var offer: DescribeOffer? by mutableStateOf(null)
        private set
    var checking by mutableStateOf(false)
        private set
    var run: DescribeRun? by mutableStateOf(null)
        private set
    var running by mutableStateOf(false)
        private set
    var problem: String? by mutableStateOf(null)
        private set

    /** What there is left to describe, kept up to date for the Sort with AI page. */
    var missing by mutableStateOf(0)
        private set

    /** The things whose description is being written again. */
    var busy by mutableStateOf(emptySet<Subject>())
        private set

    private var job: Job? = null

    fun refresh() {
        hasKey = settings.apiKey != null
        viewModelScope.launch { missing = dao.missing().size }
    }

    /** Works out the cost. Nothing is sent to the model yet. */
    fun prepare() {
        if (checking || running) return
        val app = getApplication<Application>()
        checking = true
        problem = null
        viewModelScope.launch {
            try {
                val key = settings.apiKey ?: throw ModelException(app.getString(R.string.key_missing), retry = false)
                val client = OpenRouter(key, settings.model)
                client.checkKey()
                val items = dao.missing().size
                offer = DescribeOffer(items, DescriptionWriter.estimate(items, client.price()), settings.cap, settings.model)
            } catch (e: IOException) {
                problem = (e as? ModelException)?.message ?: app.getString(R.string.no_connection)
            } finally {
                checking = false
            }
        }
    }

    fun decline() {
        offer = null
    }

    fun accept() {
        val items = offer?.items ?: return
        offer = null
        val app = getApplication<Application>()
        running = true
        problem = null
        run = DescribeRun(0, items, 0.0)
        job = viewModelScope.launch {
            try {
                val key = settings.apiKey ?: throw ModelException(app.getString(R.string.key_missing), retry = false)
                val client = OpenRouter(key, settings.model)
                val writer = DescriptionWriter(dao, model(client), client.price(), settings.cap)
                var last = run
                val end = writer.run { progress ->
                    last = DescribeRun(progress.written, progress.total, progress.spent)
                    run = last
                }
                run = last?.copy(capReached = end == SortEnd.CAP_REACHED)
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                problem = (e as? ModelException)?.message ?: app.getString(R.string.no_connection)
            } finally {
                running = false
                refresh()
            }
        }
    }

    fun stop() {
        job?.cancel()
    }

    /** Writes the description of one thing again. */
    fun again(subject: Subject) {
        if (subject in busy) return
        val app = getApplication<Application>()
        busy = busy + subject
        viewModelScope.launch {
            try {
                val key = settings.apiKey ?: throw ModelException(app.getString(R.string.key_missing), retry = false)
                val client = OpenRouter(key, settings.model)
                DescriptionWriter(dao, model(client), Price(0.0, 0.0), settings.cap).again(subject)
                problem = null
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                problem = (e as? ModelException)?.message ?: app.getString(R.string.no_connection)
            } finally {
                busy = busy - subject
            }
        }
    }

    fun trackDescription(id: Long) = dao.trackDescription(id)

    fun edit(subject: Subject, text: String) {
        viewModelScope.launch { dao.saveUser(subject, text); refresh() }
    }

    fun lock(subject: Subject, locked: Boolean) {
        viewModelScope.launch { dao.setLocked(subject, locked) }
    }

    fun clearProblem() {
        problem = null
    }

    private fun model(client: OpenRouter) = DescribeModel { system, user, maxTokens ->
        client.complete(system, user, DescriptionPrompt.schema(), maxTokens)
    }
}
