package com.vldrzh.musicore.structure

import com.vldrzh.musicore.data.ScaleRow
import com.vldrzh.musicore.data.StructureDao
import com.vldrzh.musicore.data.TagCount
import com.vldrzh.musicore.data.TagKind
import java.util.Locale
import kotlin.random.Random

/** The artists and albums the model sorts, with their average scores and tags. */
class LibraryData(
    val targets: List<Target>,
    /** Songs that belong to no target, because their artist was split into albums and they are on none of them. */
    val uncoveredSongs: Int,
    val genreNames: Set<String>,
    val moodNames: Set<String>,
) {
    val songs get() = targets.sumOf { it.songs }

    /** What the model sees: summary numbers and a small sample, never the whole library. */
    fun statsText(): String = buildString {
        append("The library has ${targets.size} items (artists, or albums of artists whose albums differ a lot), covering $songs songs.\n")
        append("Every item has average scores from 1 to 5 over its songs. The spread of the items per score, as 10th, 25th, 50th, 75th and 90th percentile:\n")
        for (scale in SCALE_NAMES) {
            val values = targets.map { it.scales[scale] }.sorted()
            append("- $scale: ${PERCENTILES.joinToString(", ") { one(values.percentile(it)) }}\n")
        }
        append("\nGenres, with how many items have the genre among their top three, and the average ${SCALE_NAMES.joinToString("/")} of those items:\n")
        val byGenre = targets.flatMap { target -> target.genres.map { it to target } }.groupBy({ it.first }, { it.second })
        for ((genre, items) in byGenre.entries.sortedByDescending { it.value.size }.take(MAX_GENRES)) {
            append("- $genre: ${items.size} items, ${SCALE_NAMES.joinToString("/") { scale -> one(items.map { it.scales[scale] }.average()) }}\n")
        }
        append("\nMoods, with how many items have the mood among their top three:\n")
        val byMood = targets.flatMap { it.moods }.groupingBy { it }.eachCount()
        append(byMood.entries.sortedByDescending { it.value }.joinToString(", ") { "${it.key} ${it.value}" })
        append("\n\nA random sample of items:\n")
        for (target in targets.shuffled(Random(SAMPLE_SEED)).take(SAMPLE_SIZE)) {
            append("- ${target.kind.name.lowercase()} ${target.label}: ${target.genres.joinToString(", ")} | ${target.moods.joinToString(", ")} | ")
            append(SCALE_NAMES.joinToString("/") { one(target.scales[it]) }).append('\n')
        }
        if (uncoveredSongs > 0) append("\n$uncoveredSongs songs belong to no item.\n")
    }

    private fun List<Double>.percentile(p: Int): Double = if (isEmpty()) 0.0 else this[((size - 1) * p) / 100]

    private fun one(value: Double) = String.format(Locale.US, "%.1f", value)

    companion object {
        private val PERCENTILES = listOf(10, 25, 50, 75, 90)
        private const val MAX_GENRES = 30
        private const val SAMPLE_SIZE = 30
        private const val SAMPLE_SEED = 7
    }
}

/** Works out the artists and albums to sort from the saved song scores. */
class StructureBuilder(private val dao: StructureDao) {

    suspend fun load(): LibraryData {
        val artists = dao.artistScales()
        val albums = dao.albumScales().filter { it.songs >= MIN_ALBUM_SONGS }.groupBy { it.parentId }
        val artistTags = dao.artistTags().groupBy { it.id }
        val albumTags = dao.albumTags().groupBy { it.id }
        val targets = mutableListOf<Target>()
        var uncovered = 0
        for (artist in artists) {
            val split = albums[artist.id].orEmpty()
            if (split.size >= 2 && spread(split) >= SPLIT_SPREAD) {
                split.forEach { targets += target(Target.Kind.ALBUM, it, albumTags[it.id].orEmpty()) }
                uncovered += artist.songs - split.sumOf { it.songs }
            } else {
                targets += target(Target.Kind.ARTIST, artist, artistTags[artist.id].orEmpty())
            }
        }
        return LibraryData(targets, uncovered, dao.tagNames(TagKind.GENRE).toSet(), dao.tagNames(TagKind.MOOD).toSet())
    }

    /** How far apart an artist's albums are on the scale where they differ most. */
    private fun spread(albums: List<ScaleRow>): Double = SCALE_NAMES.maxOf { scale ->
        val values = albums.map { it.value(scale) }
        values.max() - values.min()
    }

    private fun target(kind: Target.Kind, row: ScaleRow, tags: List<TagCount>): Target {
        fun top(tagKind: String, minShare: Double): List<String> {
            val ranked = tags.filter { it.kind == tagKind }.sortedByDescending { it.songs }
            val enough = ranked.filter { it.songs >= minShare * row.songs }.take(TOP_TAGS)
            // An item always keeps its main tag, even when its songs are spread over many.
            return (enough.ifEmpty { ranked.take(1) }).map { it.name }
        }
        return Target(
            kind = kind,
            id = row.id,
            name = row.name,
            artist = row.parentName,
            songs = row.songs,
            scales = Scales(row.energy, row.tempo, row.complexity, row.variation, row.density),
            genres = top(TagKind.GENRE, GENRE_SHARE),
            moods = top(TagKind.MOOD, MOOD_SHARE),
        )
    }

    private fun ScaleRow.value(scale: String) = Scales(energy, tempo, complexity, variation, density)[scale]

    companion object {
        /** An album needs this many songs in the library to stand on its own. */
        const val MIN_ALBUM_SONGS = 3

        /** An artist is split into albums when two of its albums differ by this much on some score. */
        const val SPLIT_SPREAD = 1.0
        private const val TOP_TAGS = 3

        /** A genre counts for an item when at least this share of its songs have it. Moods are spread thinner. */
        const val GENRE_SHARE = 0.4
        const val MOOD_SHARE = 0.3
    }
}
