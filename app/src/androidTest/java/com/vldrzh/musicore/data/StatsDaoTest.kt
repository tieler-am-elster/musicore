package com.vldrzh.musicore.data

import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class StatsDaoTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "stats-test.db"
    private lateinit var db: MusicDatabase
    private lateinit var dao: StatsDao

    @Before
    fun setUp() {
        context.deleteDatabase(name)
        db = MusicDatabase.open(context, name)
        dao = db.statsDao()
    }

    @After
    fun tearDown() {
        db.close()
        context.deleteDatabase(name)
    }

    @Test
    fun opensAreNamedFromTheLibraryAndCounted() = runBlocking {
        val artist = db.musicDao().insert(Artist(name = "Mono", channelId = "UC1"))
        db.musicDao().insert(Track(videoId = "v1", title = "Pure as Snow", artistId = artist))
        dao.logOpen(OpenKind.TRACK, "v1", 1_000)
        dao.logOpen(OpenKind.TRACK, "v1", 2_000)
        dao.logOpen(OpenKind.TRACK, "gone", 3_000)
        val top = dao.mostOpened(OpenKind.TRACK, 5)
        assertEquals(listOf(LabelCount("Pure as Snow", 2, "Mono"), LabelCount("gone", 1, null)), top)
        assertEquals(3, dao.openCount())
    }

    @Test
    fun newSongsGetTheirDateFromTheDatabase() = runBlocking {
        val artist = db.musicDao().insert(Artist(name = "Mono"))
        db.musicDao().insert(Track(videoId = "v1", title = "A", artistId = artist))
        val growth = dao.addedByMonth()
        assertEquals(1, growth.sumOf { it.n })
        assertTrue(growth.single().month.isNotEmpty())
    }

    @Test
    fun spendAddsUp() = runBlocking {
        dao.insertSpend(AiSpendEntry(at = 1_000, model = "m", usd = 0.25))
        dao.insertSpend(AiSpendEntry(at = 2_000, model = "m", usd = 0.5))
        assertEquals(0.75, dao.totalSpend(), 1e-9)
        assertEquals(listOf(ModelSpend("m", 2, 0.75)), dao.spendByModel())
    }
}
