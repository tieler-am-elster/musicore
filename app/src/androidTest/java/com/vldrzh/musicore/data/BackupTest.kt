package com.vldrzh.musicore.data

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Writes a backup of the app's own library, changes it, restores, and checks the first state is back. */
@RunWith(AndroidJUnit4::class)
class BackupTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext

    @Before
    fun setUp() { context.deleteDatabase("musicore.db") }

    @Test
    fun restoreBringsBackWhatWasBackedUp() = runBlocking {
        context.getSharedPreferences("ui", Context.MODE_PRIVATE).edit().putBoolean("lock_edits", false).commit()
        var db = MusicDatabase.open(context)
        db.musicDao().insert(Artist(name = "Before"))
        db.close()

        val file = ByteArrayOutputStream().also { Backup(context).export(it) }.toByteArray()

        db = MusicDatabase.open(context)
        db.musicDao().insert(Artist(name = "After"))
        db.close()
        context.getSharedPreferences("ui", Context.MODE_PRIVATE).edit().putBoolean("lock_edits", true).commit()

        Backup(context).restore(ByteArrayInputStream(file)) {}

        db = MusicDatabase.open(context)
        try {
            assertEquals(0, db.musicDao().trackCountOnce())
        } finally {
            db.close()
        }
        val raw = android.database.sqlite.SQLiteDatabase.openDatabase(context.getDatabasePath("musicore.db").path, null, 1)
        raw.use {
            it.rawQuery("SELECT name FROM artists", null).use { c ->
                val names = buildList { while (c.moveToNext()) add(c.getString(0)) }
                assertEquals(listOf("Before"), names)
            }
        }
        assertFalse(context.getSharedPreferences("ui", Context.MODE_PRIVATE).getBoolean("lock_edits", true))
    }

    @Test
    fun aZipThatIsNotABackupChangesNothing() = runBlocking {
        val bytes = ByteArrayOutputStream().also {
            ZipOutputStream(it).use { zip -> zip.putNextEntry(ZipEntry("other.txt")); zip.write(1); zip.closeEntry() }
        }.toByteArray()
        try {
            Backup(context).restore(ByteArrayInputStream(bytes)) { fail("must not touch the library") }
            fail("expected a refusal")
        } catch (e: InvalidMusicoreBackupException) {
            assertTrue(e.message!!.isNotEmpty())
        }
    }
}
