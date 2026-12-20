package com.vldrzh.musicore.data

import android.system.Os
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppStorageTest {
    private val root = File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir, "storage-test")
    private val storage = AppStorage(File(root, "data"))

    private fun file(path: String, bytes: Int = 1) = File(root, path).apply {
        parentFile!!.mkdirs()
        writeBytes(ByteArray(bytes))
    }

    @Before
    fun setUp() {
        root.deleteRecursively()
        file("data/databases/musicore.db", 1000)
        file("data/databases/musicore.db-wal", 200)
        file("data/files/chats.json", 30)
        file("data/cache/covers/songs/a.1", 4)
        file("data/cache/covers/tiles/b.1", 5)
        file("data/cache/metrolist1.db", 6)
        file("data/cache/data/work.lck", 0)
        file("data/shared_prefs/ui.xml", 7)
        file("app/lib.so", 9999)
        Os.symlink(File(root, "app").path, File(root, "data/lib").path)
    }

    @After
    fun tearDown() {
        root.deleteRecursively()
    }

    @Test
    fun measuresEachKindWithoutTheInstalledApp() {
        val expected = mapOf(
            DataKind.LIBRARY to 1200L,
            DataKind.SONG_COVERS to 4L,
            DataKind.TILE_COVERS to 5L,
            DataKind.CHATS to 30L,
            DataKind.TEMPORARY to 6L,
            DataKind.OTHER to 7L,
        )
        assertEquals(expected, storage.measure())
    }

    @Test
    fun clearingTemporaryFilesLeavesEverythingElse() {
        val before = storage.measure()
        storage.clearTemporary()
        assertEquals(before + (DataKind.TEMPORARY to 0L), storage.measure())
        assertFalse(File(root, "data/cache/metrolist1.db").exists())
        assertTrue(File(root, "data/cache/data/work.lck").exists())
        assertTrue(File(root, "app/lib.so").exists())
    }
}
