package com.vldrzh.musicore

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.vldrzh.musicore.sorting.ModelException
import com.vldrzh.musicore.sorting.OpenRouter
import com.vldrzh.musicore.sorting.Price
import com.vldrzh.musicore.sorting.SortSettings
import com.vldrzh.musicore.structure.Proposal
import com.vldrzh.musicore.structure.StructureProposer
import java.io.IOException
import kotlinx.coroutines.launch

class StructureViewModel(application: Application) : AndroidViewModel(application) {
    private val settings = SortSettings(application)
    private val database = (application as MusicoreApplication).database
    private val dao = database.structureDao()

    val summaries = dao.summaries()
    val lastApplied = dao.lastApplied()

    var checking by mutableStateOf(false)
        private set
    var working by mutableStateOf(false)
        private set
    var problem: String? by mutableStateOf(null)
        private set

    /** The worst-case cost, in US dollars, once the user is asked to approve asking the model. */
    var estimate: Double? by mutableStateOf(null)
        private set

    var proposal: Proposal? by mutableStateOf(null)
        private set

    /** What the last proposal cost, in US dollars. */
    var cost: Double? by mutableStateOf(null)
        private set

    /** What the owner asked for that the proposal lacks. */
    var missing: List<String> by mutableStateOf(emptyList())
        private set

    val model get() = settings.model

    /** Checks the key and works out the cost. Nothing is sent to the model yet. */
    fun prepare() {
        if (checking || working) return
        val app = getApplication<Application>()
        checking = true
        problem = null
        viewModelScope.launch {
            try {
                val key = settings.apiKey ?: throw ModelException(app.getString(R.string.key_missing), retry = false)
                val client = OpenRouter(key, settings.model)
                client.checkKey()
                estimate = worstCost(client.price())
            } catch (e: IOException) {
                problem = (e as? ModelException)?.message ?: app.getString(R.string.no_connection)
            } finally {
                checking = false
            }
        }
    }

    fun decline() {
        estimate = null
    }

    fun propose() {
        estimate = null
        if (working) return
        val app = getApplication<Application>()
        working = true
        problem = null
        viewModelScope.launch {
            try {
                val key = settings.apiKey ?: throw ModelException(app.getString(R.string.key_missing), retry = false)
                val result = StructureProposer(dao, OpenRouter(key, settings.model)).propose()
                proposal = result.proposal
                cost = result.cost
                missing = result.missing
            } catch (e: IOException) {
                problem = (e as? ModelException)?.message ?: app.getString(R.string.no_connection)
            } finally {
                working = false
            }
        }
    }

    fun renameCollection(collection: Int, name: String) = edit { it.renameCollection(collection, name) }

    fun renameCategory(collection: Int, category: Int, name: String) = edit { it.renameCategory(collection, category, name) }

    fun mergeCategory(collection: Int, from: Int, into: Int) = edit { it.mergeCategory(collection, from, into) }

    fun moveEntry(collection: Int, from: Int, entry: Int, to: Int) = edit { it.moveEntry(collection, from, entry, to) }

    private fun edit(change: (Proposal) -> Proposal) {
        proposal = proposal?.let(change)
    }

    fun discard() {
        proposal = null
    }

    fun accept() {
        val accepted = proposal ?: return
        viewModelScope.launch {
            dao.apply(accepted.toPlanned("${accepted.collections.size} collections, ${accepted.items} items"), settings.model, System.currentTimeMillis())
            proposal = null
        }
    }

    fun undo(setId: Long) {
        viewModelScope.launch { dao.undo(setId, System.currentTimeMillis()) }
    }

    private fun worstCost(price: Price): Double =
        StructureProposer.DEFAULT_CANDIDATES * StructureProposer.MAX_ROUNDS * (INPUT_TOKENS * price.input + OUTPUT_TOKENS * price.output)

    private companion object {
        const val INPUT_TOKENS = 6_000
        const val OUTPUT_TOKENS = 3_500
    }
}
