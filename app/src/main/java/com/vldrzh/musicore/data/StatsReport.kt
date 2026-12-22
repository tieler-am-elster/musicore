package com.vldrzh.musicore.data

import java.time.LocalDate
import java.time.YearMonth

/** Everything the statistics screen shows, read in one go. */
data class Stats(
    val songs: Int,
    val artists: Int,
    val albums: Int,
    val playlists: Int,
    val scored: Int,
    val genres: List<LabelCount>,
    val genreTagged: Int,
    val moods: List<LabelCount>,
    val moodTagged: Int,
    /** For each of energy, tempo and complexity, how many songs scored 1 to 5. */
    val energy: List<Int>,
    val tempo: List<Int>,
    val complexity: List<Int>,
    val topArtists: List<LabelCount>,
    val topAlbums: List<LabelCount>,
    val playlistSizes: List<LabelCount>,
    val collectionSizes: List<LabelCount>,
    /** Songs added in each month up to now, the first being "" for songs from before the dates were kept. */
    val growth: List<MonthCount>,
    val spendTotal: Double,
    val spendRequests: Int,
    val spendSince: Long?,
    val spendMonths: List<MonthSpend>,
    val spendModels: List<ModelSpend>,
    val opens: Int,
    val opensSince: Long?,
    val openedTracks: List<LabelCount>,
    val openedAlbums: List<LabelCount>,
    val openedArtists: List<LabelCount>,
    val openedPlaylists: List<LabelCount>,
    /** Opens on each of the last [OPEN_DAYS] days, oldest first. */
    val opensByDay: List<DayCount>,
)

const val OPEN_DAYS = 30
private const val TOP = 10

suspend fun StatsDao.report(now: Long = System.currentTimeMillis(), today: LocalDate = LocalDate.now()): Stats {
    val since = today.minusDays(OPEN_DAYS - 1L).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
    return Stats(
        songs = songCount(),
        artists = artistCount(),
        albums = albumCount(),
        playlists = playlistCount(),
        scored = scoredCount(),
        genres = topTags(TagKind.GENRE, 12),
        genreTagged = taggedCount(TagKind.GENRE),
        moods = topTags(TagKind.MOOD, 12),
        moodTagged = taggedCount(TagKind.MOOD),
        energy = scale(energySpread()),
        tempo = scale(tempoSpread()),
        complexity = scale(complexitySpread()),
        topArtists = topArtists(TOP),
        topAlbums = topAlbums(TOP),
        playlistSizes = biggestPlaylists(8),
        collectionSizes = biggestCollections(8),
        growth = addedByMonth(),
        spendTotal = totalSpend(),
        spendRequests = requestCount(),
        spendSince = firstSpendAt(),
        spendMonths = spendByMonth(),
        spendModels = spendByModel(),
        opens = openCount(),
        opensSince = firstOpenAt(),
        openedTracks = mostOpened(OpenKind.TRACK, TOP),
        openedAlbums = mostOpened(OpenKind.ALBUM, TOP),
        openedArtists = mostOpened(OpenKind.ARTIST, TOP),
        openedPlaylists = mostOpened(OpenKind.PLAYLIST, TOP),
        opensByDay = fillDays(opensByDay(since), today),
    )
}

/** Counts for the scores 1 to 5, with zero where no song has that score. */
fun scale(counts: List<ScoreCount>): List<Int> = (1..5).map { score -> counts.firstOrNull { it.value == score }?.n ?: 0 }

/** One entry for each of the [OPEN_DAYS] days ending [today], oldest first, zero on days without opens. */
fun fillDays(counts: List<DayCount>, today: LocalDate, days: Int = OPEN_DAYS): List<DayCount> {
    val byDay = counts.associate { it.day to it.n }
    return (days - 1 downTo 0).map { back ->
        val day = today.minusDays(back.toLong()).toString()
        DayCount(day, byDay[day] ?: 0)
    }
}

/**
 * How big the library was at the end of each month: the songs with no date count from the start, and
 * months without additions repeat the last size so the chart has no gaps. Empty when nothing is dated.
 */
fun libraryGrowth(added: List<MonthCount>): List<MonthCount> {
    val dated = added.filter { it.month.isNotEmpty() }
    if (dated.isEmpty()) return emptyList()
    var total = added.firstOrNull { it.month.isEmpty() }?.n ?: 0
    val byMonth = dated.associate { it.month to it.n }
    var month = YearMonth.parse(dated.first().month)
    val last = YearMonth.parse(dated.last().month)
    val out = mutableListOf<MonthCount>()
    while (month <= last) {
        total += byMonth[month.toString()] ?: 0
        out += MonthCount(month.toString(), total)
        month = month.plusMonths(1)
    }
    return out
}
