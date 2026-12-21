package com.vldrzh.musicore.data

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StatsTest {
    @Test
    fun linksNameWhatTheyOpen() {
        assertEquals(OpenTarget(OpenKind.TRACK, "abc123"), OpenTarget.parse("https://music.youtube.com/watch?v=abc123"))
        assertEquals(OpenTarget(OpenKind.PLAYLIST, "PL1"), OpenTarget.parse("https://music.youtube.com/playlist?list=PL1"))
        assertEquals(OpenTarget(OpenKind.ALBUM, "MPREb_x"), OpenTarget.parse("https://music.youtube.com/browse/MPREb_x"))
        assertEquals(OpenTarget(OpenKind.ARTIST, "UC1"), OpenTarget.parse("https://music.youtube.com/channel/UC1"))
    }

    @Test
    fun searchesAndOtherLinksAreNotCounted() {
        assertNull(OpenTarget.parse("https://music.youtube.com/search?q=mono"))
        assertNull(OpenTarget.parse("https://example.com/watch?v=abc"))
        assertNull(OpenTarget.parse("not a link"))
    }

    @Test
    fun scoresFillAllFiveSteps() {
        assertEquals(listOf(0, 4, 0, 0, 1), scale(listOf(ScoreCount(5, 1), ScoreCount(2, 4))))
    }

    @Test
    fun daysWithoutOpensCountZero() {
        val today = LocalDate.of(2026, 12, 21)
        val days = fillDays(listOf(DayCount("2026-12-21", 3), DayCount("2026-12-19", 1)), today, days = 4)
        assertEquals(listOf("2026-12-18" to 0, "2026-12-19" to 1, "2026-12-20" to 0, "2026-12-21" to 3), days.map { it.day to it.n })
    }

    @Test
    fun growthAddsUpAndRepeatsQuietMonths() {
        val added = listOf(MonthCount("", 100), MonthCount("2026-10", 5), MonthCount("2026-12", 2))
        assertEquals(
            listOf("2026-10" to 105, "2026-11" to 105, "2026-12" to 107),
            libraryGrowth(added).map { it.month to it.n },
        )
    }

    @Test
    fun growthIsEmptyWhenNothingIsDated() {
        assertEquals(emptyList<MonthCount>(), libraryGrowth(listOf(MonthCount("", 50))))
        assertEquals(emptyList<MonthCount>(), libraryGrowth(emptyList()))
    }
}
