package com.vldrzh.musicore

import android.app.Application
import com.vldrzh.musicore.data.MusicDatabase

class MusicoreApplication : Application() {
    /** The app's only database instance; created on first use. */
    val database: MusicDatabase by lazy { MusicDatabase.open(this) }

    val covers: Covers by lazy { Covers(this) }
}
