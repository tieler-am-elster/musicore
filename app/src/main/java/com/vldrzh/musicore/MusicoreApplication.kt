package com.vldrzh.musicore

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.request.crossfade
import com.vldrzh.musicore.data.MusicDatabase

class MusicoreApplication : Application(), SingletonImageLoader.Factory {
    /** The app's only database instance; created on first use. */
    val database: MusicDatabase by lazy { MusicDatabase.open(this) }

    /** Loads covers, and keeps them on the phone so that they show up offline too. */
    override fun newImageLoader(context: PlatformContext): ImageLoader = ImageLoader.Builder(context).crossfade(true).build()
}
