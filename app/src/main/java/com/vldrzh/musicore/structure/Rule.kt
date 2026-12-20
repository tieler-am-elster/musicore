package com.vldrzh.musicore.structure

import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

val SCALE_NAMES = listOf("energy", "tempo", "complexity", "variation", "density")

/** Average scores on a 1 to 5 scale. */
data class Scales(val energy: Double, val tempo: Double, val complexity: Double, val variation: Double, val density: Double) {
    operator fun get(scale: String): Double = when (scale) {
        "energy" -> energy
        "tempo" -> tempo
        "complexity" -> complexity
        "variation" -> variation
        "density" -> density
        else -> error("Unknown scale $scale")
    }
}

/** An artist or an album that can go in a category. */
data class Target(
    val kind: Kind,
    val id: Long,
    val name: String,
    /** The artist's name; the same as [name] for an artist. */
    val artist: String,
    val songs: Int,
    val scales: Scales,
    /** Up to three, the ones most of its songs have. */
    val genres: List<String>,
    val moods: List<String>,
) {
    enum class Kind { ARTIST, ALBUM }

    val label get() = if (kind == Kind.ALBUM) "$name ($artist)" else name
    val key get() = kind to id
}

/**
 * What a category holds: every range must contain the target's average score, and if genres or moods are
 * listed the target must have at least one of them.
 */
data class Rule(
    val ranges: Map<String, ClosedFloatingPointRange<Double>>,
    val anyGenres: Set<String>,
    val anyMoods: Set<String>,
) {
    val isEmpty get() = ranges.isEmpty() && anyGenres.isEmpty() && anyMoods.isEmpty()

    fun matches(target: Target): Boolean =
        ranges.all { (scale, range) -> target.scales[scale] in range } &&
            (anyGenres.isEmpty() || target.genres.any { it in anyGenres }) &&
            (anyMoods.isEmpty() || target.moods.any { it in anyMoods })

    /**
     * How far inside its ranges the target sits, in score points, counting only real limits (a range that
     * reaches 1 or 5 has no limit on that side). The typical members have the biggest fit.
     */
    fun fit(target: Target): Double {
        var fit = Double.MAX_VALUE
        for ((scale, range) in ranges) {
            val value = target.scales[scale]
            if (range.start > MIN_SCORE) fit = minOf(fit, value - range.start)
            if (range.endInclusive < MAX_SCORE) fit = minOf(fit, range.endInclusive - value)
        }
        return if (fit == Double.MAX_VALUE) 0.0 else fit
    }

    fun describe(): String {
        val parts = ranges.map { (scale, range) ->
            val low = range.start
            val high = range.endInclusive
            when {
                low <= MIN_SCORE && high >= MAX_SCORE -> scale
                low <= MIN_SCORE -> "$scale ≤ ${one(high)}"
                high >= MAX_SCORE -> "$scale ≥ ${one(low)}"
                else -> "$scale ${one(low)}–${one(high)}"
            }
        }
        val tags = buildList {
            if (anyGenres.isNotEmpty()) add("genres: ${anyGenres.joinToString(", ")}")
            if (anyMoods.isNotEmpty()) add("moods: ${anyMoods.joinToString(", ")}")
        }
        return (parts + tags).joinToString(" · ")
    }

    fun toJson(): String {
        val scales = JSONArray()
        ranges.forEach { (scale, range) ->
            scales.put(JSONObject().put("scale", scale).put("min", range.start).put("max", range.endInclusive))
        }
        return JSONObject().put("scales", scales).put("genres", JSONArray(anyGenres.toList())).put("moods", JSONArray(anyMoods.toList())).toString()
    }

    companion object {
        const val MIN_SCORE = 1.0
        const val MAX_SCORE = 5.0

        private fun one(value: Double) = String.format(Locale.US, "%.1f", value)
    }
}
