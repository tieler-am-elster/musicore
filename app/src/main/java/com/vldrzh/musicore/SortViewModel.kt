package com.vldrzh.musicore

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.vldrzh.musicore.sorting.LibraryResearcher
import com.vldrzh.musicore.sorting.ModelException
import com.vldrzh.musicore.sorting.OpenRouter
import com.vldrzh.musicore.sorting.ResearchWorker
import com.vldrzh.musicore.sorting.SongSorter
import com.vldrzh.musicore.sorting.SortEnd
import com.vldrzh.musicore.sorting.SortSettings
import com.vldrzh.musicore.sorting.SortWorker
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** What the user is asked to approve before a run that costs money. [items] are songs or artists. */
data class SortOffer(
    val items: Int,
    val estimate: Double,
    val cap: Double,
    val model: String,
    val research: Boolean = false,
    val rescore: Boolean = false,
)

data class SortRun(val active: Boolean, val sorted: Int, val total: Int, val spent: Double, val capReached: Boolean, val error: String?)

class SortViewModel(application: Application) : AndroidViewModel(application) {
    private val settings = SortSettings(application)
    private val database = (application as MusicoreApplication).database
    private val dao = database.sortDao()
    private val researchDao = database.researchDao()

    val sortedCount = dao.sortedCount()
    val unsureCount = dao.unsureCount()
    val examples = dao.examples(limit = 5)
    val researchedCount = researchDao.profileCount()
    val researched = researchDao.researched()
    val researchedAlbums = researchDao.researchedAlbums()
    val researchedAlbumCount = researchDao.albumProfileCount()

    var hasKey by mutableStateOf(settings.apiKey != null)
        private set
    var keyInput by mutableStateOf("")
    var modelInput by mutableStateOf(settings.model)
    var capInput by mutableStateOf(settings.cap.toString())

    var checking by mutableStateOf(false)
        private set
    var problem: String? by mutableStateOf(null)
        private set
    var offer: SortOffer? by mutableStateOf(null)
        private set

    val run: Flow<SortRun?> = runOf(SortWorker.WORK)
    val researchRun: Flow<SortRun?> = runOf(ResearchWorker.WORK)

    private fun runOf(work: String): Flow<SortRun?> =
        WorkManager.getInstance(getApplication<Application>()).getWorkInfosForUniqueWorkFlow(work).map { infos ->
            val info = infos.firstOrNull() ?: return@map null
            if (info.state == WorkInfo.State.CANCELLED) return@map null
            val data = if (info.state.isFinished) info.outputData else info.progress
            SortRun(
                active = !info.state.isFinished,
                sorted = data.getInt(SortWorker.SORTED, 0),
                total = data.getInt(SortWorker.TOTAL, 0),
                spent = data.getDouble(SortWorker.SPENT, 0.0),
                capReached = data.getString(SortWorker.END) == SortEnd.CAP_REACHED.name,
                error = data.getString(SortWorker.ERROR),
            )
        }

    /** Saves the settings, checks the key and works out the cost. Nothing is sent to the model yet. */
    fun prepare() = prepare(research = false, rescore = false)

    fun prepareResearch() = prepare(research = true, rescore = false)

    fun prepareRescore() = prepare(research = false, rescore = true)

    private fun prepare(research: Boolean, rescore: Boolean) {
        if (checking) return
        val app = getApplication<Application>()
        val cap = capInput.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 && it.isFinite() }
        if (cap == null) {
            problem = app.getString(R.string.cap_invalid)
            return
        }
        checking = true
        problem = null
        viewModelScope.launch {
            try {
                if (keyInput.isNotBlank()) settings.apiKey = keyInput.trim()
                settings.model = modelInput.trim()
                settings.cap = cap
                val key = settings.apiKey
                hasKey = key != null
                keyInput = ""
                if (key == null) throw ModelException(app.getString(R.string.key_missing), retry = false)
                val client = OpenRouter(key, settings.model)
                client.checkKey()
                offer = if (research) {
                    val items = researchDao.toResearch(ResearchWorker.TRIAL_ARTISTS, LibraryResearcher.METHOD).size +
                        researchDao.albumsToResearch(ResearchWorker.TRIAL_ALBUMS, LibraryResearcher.METHOD).size
                    if (items == 0) {
                        problem = app.getString(R.string.nothing_to_research)
                        null
                    } else {
                        SortOffer(items, items * LibraryResearcher.ESTIMATE_PER_ITEM, cap, settings.model, research = true)
                    }
                } else if (rescore) {
                    val songs = dao.toRescore().size
                    if (songs == 0) {
                        problem = app.getString(R.string.nothing_to_rescore)
                        null
                    } else {
                        SortOffer(songs, SongSorter.estimate(songs, client.price(), rescore = true), cap, settings.model, rescore = true)
                    }
                } else {
                    val songs = dao.unsorted().size
                    SortOffer(songs, SongSorter.estimate(songs, client.price()), cap, settings.model)
                }
            } catch (e: IOException) {
                problem = (e as? ModelException)?.message ?: app.getString(R.string.no_connection)
            } finally {
                checking = false
            }
        }
    }

    fun accept() {
        val accepted = offer
        offer = null
        when {
            accepted == null -> Unit
            accepted.research -> ResearchWorker.start(getApplication())
            else -> SortWorker.start(getApplication(), rescore = accepted.rescore)
        }
    }

    fun decline() {
        offer = null
    }

    fun stop() = SortWorker.stop(getApplication())

    fun stopResearch() = ResearchWorker.stop(getApplication())
}
