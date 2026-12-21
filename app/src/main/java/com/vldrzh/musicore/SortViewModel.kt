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

/** The result of the Settings page's connection test. */
sealed interface Connection {
    data object Idle : Connection
    data object Testing : Connection
    data object Connected : Connection
    data class Failed(val reason: String) : Connection
}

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

    val model: String get() = settings.model

    var hasKey by mutableStateOf(settings.apiKey != null)
        private set
    var keyInput by mutableStateOf("")
    var modelInput by mutableStateOf(settings.model)
    var chatModelInput by mutableStateOf(settings.chatModel)
    var capInput by mutableStateOf(settings.cap.toString())

    var connection: Connection by mutableStateOf(Connection.Idle)
        private set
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

    /** Saves what is typed in Settings; false when the spending cap isn't usable. */
    fun saveSettings(): Boolean {
        val cap = capInput.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 && it.isFinite() }
        if (cap == null) {
            problem = getApplication<Application>().getString(R.string.cap_invalid)
            return false
        }
        if (keyInput.isNotBlank()) settings.apiKey = keyInput.trim()
        keyInput = ""
        hasKey = settings.apiKey != null
        settings.model = modelInput.trim().ifEmpty { SortSettings.DEFAULT_MODEL }
        modelInput = settings.model
        settings.chatModel = chatModelInput.trim().ifEmpty { SortSettings.DEFAULT_CHAT_MODEL }
        chatModelInput = settings.chatModel
        settings.cap = cap
        capInput = cap.toString()
        problem = null
        return true
    }

    /** Asks OpenRouter whether the key works: the one typed, or else the saved one. Nothing is spent. */
    fun testConnection() {
        if (connection == Connection.Testing) return
        val app = getApplication<Application>()
        val key = keyInput.trim().ifEmpty { settings.apiKey }
        if (key == null) {
            connection = Connection.Failed(app.getString(R.string.key_missing))
            return
        }
        connection = Connection.Testing
        viewModelScope.launch {
            connection = try {
                OpenRouter(key, modelInput.trim().ifEmpty { SortSettings.DEFAULT_MODEL }).checkKey()
                Connection.Connected
            } catch (e: IOException) {
                Connection.Failed((e as? ModelException)?.message ?: app.getString(R.string.no_connection))
            }
        }
    }

    /** Checks the key and works out the cost. Nothing is sent to the model yet. */
    fun prepare() = prepare(research = false, rescore = false)

    fun prepareResearch() = prepare(research = true, rescore = false)

    fun prepareRescore() = prepare(research = false, rescore = true)

    private fun prepare(research: Boolean, rescore: Boolean) {
        if (checking || !saveSettings()) return
        val app = getApplication<Application>()
        checking = true
        problem = null
        viewModelScope.launch {
            try {
                val key = settings.apiKey ?: throw ModelException(app.getString(R.string.key_missing), retry = false)
                val client = OpenRouter(key, settings.model)
                client.checkKey()
                offer = if (research) {
                    val items = researchDao.toResearch(ResearchWorker.TRIAL_ARTISTS, LibraryResearcher.METHOD).size +
                        researchDao.albumsToResearch(ResearchWorker.TRIAL_ALBUMS, LibraryResearcher.METHOD).size
                    if (items == 0) {
                        problem = app.getString(R.string.nothing_to_research)
                        null
                    } else {
                        SortOffer(items, items * LibraryResearcher.ESTIMATE_PER_ITEM, settings.cap, settings.model, research = true)
                    }
                } else if (rescore) {
                    val songs = dao.toRescore().size
                    if (songs == 0) {
                        problem = app.getString(R.string.nothing_to_rescore)
                        null
                    } else {
                        SortOffer(songs, SongSorter.estimate(songs, client.price(), rescore = true), settings.cap, settings.model, rescore = true)
                    }
                } else {
                    val songs = dao.unsorted().size
                    SortOffer(songs, SongSorter.estimate(songs, client.price()), settings.cap, settings.model)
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
