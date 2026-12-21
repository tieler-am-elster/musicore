package com.vldrzh.musicore

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.vldrzh.musicore.data.Stats
import com.vldrzh.musicore.data.report
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class StatsViewModel(application: Application) : AndroidViewModel(application) {
    private val dao = (application as MusicoreApplication).database.statsDao()

    /** Null until the first reading finishes. */
    var stats: Stats? by mutableStateOf(null)
        private set

    /** Reads everything again; the screen calls it each time it opens. */
    fun refresh() {
        viewModelScope.launch { stats = withContext(Dispatchers.IO) { dao.report() } }
    }
}
