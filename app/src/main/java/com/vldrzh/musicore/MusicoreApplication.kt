package com.vldrzh.musicore

import android.app.Application
import com.vldrzh.musicore.data.AiSpend
import com.vldrzh.musicore.data.AiSpendEntry
import com.vldrzh.musicore.data.MusicDatabase
import com.vldrzh.musicore.data.OpenTarget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class MusicoreApplication : Application() {
    /** The app's only database instance; created on first use. */
    val database: MusicDatabase by lazy { MusicDatabase.open(this) }

    val covers: Covers by lazy { Covers(this) }

    private val background = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        // Whatever asks the model reports its cost here, for the statistics screen.
        AiSpend.sink = { model, usd ->
            background.launch { database.statsDao().insertSpend(AiSpendEntry(at = System.currentTimeMillis(), model = model, usd = usd)) }
        }
    }

    /** Notes that a link was handed to the player; links that aren't a song, album, artist or playlist are ignored. */
    fun recordOpen(link: String) {
        val target = OpenTarget.parse(link) ?: return
        background.launch { database.statsDao().logOpen(target.kind, target.key, System.currentTimeMillis()) }
    }
}
