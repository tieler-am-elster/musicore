package com.vldrzh.musicore.data

import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import androidx.room3.PrimaryKey

/** What a link opened in the external player points at. */
object OpenKind {
    const val TRACK = "track"
    const val ALBUM = "album"
    const val ARTIST = "artist"
    const val PLAYLIST = "playlist"
}

/**
 * One time a song, album, artist or playlist was opened in the player through Musicore. [key] is the
 * YouTube Music ID from the link, so the log survives the item leaving the library; [label] and
 * [sublabel] are what the item was called then.
 */
@Entity(tableName = "open_events", indices = [Index("kind", "key"), Index("openedAt")])
data class OpenEvent(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val kind: String,
    val key: String,
    val label: String?,
    val sublabel: String?,
    val openedAt: Long,
)

/** What one request to the model cost, in US dollars. Costs from before this log existed aren't in it. */
@Entity(tableName = "ai_spend", indices = [Index("at")])
data class AiSpendEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val at: Long,
    val model: String,
    val usd: Double,
)

/** When a song joined the library, in milliseconds; 0 for songs that were there before this was recorded. */
@Entity(
    tableName = "track_added",
    foreignKeys = [
        ForeignKey(entity = Track::class, parentColumns = ["id"], childColumns = ["trackId"], onDelete = ForeignKey.CASCADE),
    ],
)
data class TrackAdded(@PrimaryKey val trackId: Long, val addedAt: Long)

/** A name and how many there are of it. */
data class LabelCount(val label: String, val n: Int, val sublabel: String? = null)

/** How many songs scored [value], from 1 to 5, on one of the sound scales. */
data class ScoreCount(val value: Int, val n: Int)

/** A month as "2026-12" with a count; "" stands for the time before the log began. */
data class MonthCount(val month: String, val n: Int)

/** A month as "2026-12" with dollars. */
data class MonthSpend(val month: String, val usd: Double)

/** A day as "2026-12-21" with a count. */
data class DayCount(val day: String, val n: Int)

/** What one model cost over [n] requests. */
data class ModelSpend(val model: String, val n: Int, val usd: Double)
