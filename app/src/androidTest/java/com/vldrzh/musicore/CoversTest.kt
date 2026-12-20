package com.vldrzh.musicore

import android.content.Context
import android.graphics.Bitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import coil3.ImageLoader
import coil3.asImage
import coil3.memory.MemoryCache
import com.vldrzh.musicore.data.AppStorage
import com.vldrzh.musicore.data.DataKind
import okio.ByteString.Companion.encodeUtf8
import okio.FileSystem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CoversTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun ImageLoader.put(key: String) {
        val editor = diskCache!!.openEditor(key)!!
        FileSystem.SYSTEM.write(editor.metadata) { write("meta".encodeUtf8()) }
        FileSystem.SYSTEM.write(editor.data) { write(ByteArray(5000)) }
        editor.commit()
        memoryCache!![MemoryCache.Key(key)] = MemoryCache.Value(Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888).asImage())
    }

    @Test
    fun oneCacheCanBeClearedWithoutTheOther() {
        val covers = Covers(context)
        val storage = AppStorage(context.dataDir)
        covers.songs.clear()
        covers.tiles.clear()
        covers.songs.put("song")
        covers.tiles.put("tile")
        val tiles = storage.measure().getValue(DataKind.TILE_COVERS)

        covers.songs.clear()

        assertNull(covers.songs.diskCache!!.openSnapshot("song"))
        assertNull(covers.songs.memoryCache!![MemoryCache.Key("song")])
        assertNotNull(covers.tiles.memoryCache!![MemoryCache.Key("tile")])
        assertEquals(tiles, storage.measure().getValue(DataKind.TILE_COVERS))
        covers.tiles.clear()
    }
}
