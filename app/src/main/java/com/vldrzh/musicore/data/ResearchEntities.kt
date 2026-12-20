package com.vldrzh.musicore.data

import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.PrimaryKey

/** What web research found about an artist's sound, and how sure it is. */
@Entity(
    tableName = "artist_profiles",
    foreignKeys = [
        ForeignKey(entity = Artist::class, parentColumns = ["id"], childColumns = ["artistId"], onDelete = ForeignKey.CASCADE),
    ],
)
data class ArtistProfile(
    @PrimaryKey val artistId: Long,
    val summary: String,
    /** How the songs usually move: flat, building, spiky, sparse or dense. */
    val dynamics: String,
    /** One of [Confidence]. */
    val confidence: String,
    /** Web pages the answer rests on, one address per line. */
    val sources: String,
    val model: String,
    val researchedAt: Long,
)

object Confidence {
    const val HIGH = "high"
    const val MEDIUM = "medium"
    const val LOW = "low"
    const val NONE = "none"
    val ALL = listOf(HIGH, MEDIUM, LOW, NONE)
}
