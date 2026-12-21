package com.vldrzh.musicore.data

import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import androidx.room3.PrimaryKey

/** Who wrote a row. The model never changes what the user wrote. */
object Origin {
    const val AI = "ai"
    const val USER = "user"
}

object TagKind {
    const val GENRE = "genre"
    const val MOOD = "mood"
}

@Entity(tableName = "tags", indices = [Index("kind", "name", unique = true)])
data class Tag(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val kind: String,
    val name: String,
    val description: String? = null,
    val descriptionOrigin: String? = null,
)

/** A genre or mood that the user deleted, renamed or merged away. The AI doesn't write it again. */
@Entity(tableName = "blocked_tags", primaryKeys = ["kind", "name"])
data class BlockedTag(val kind: String, val name: String)

@Entity(
    tableName = "track_tags",
    primaryKeys = ["trackId", "tagId"],
    foreignKeys = [
        ForeignKey(entity = Track::class, parentColumns = ["id"], childColumns = ["trackId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = Tag::class, parentColumns = ["id"], childColumns = ["tagId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("tagId")],
)
data class TrackTag(val trackId: Long, val tagId: Long, val origin: String)

/**
 * How a track sounds, each from 1 to 5, so songs can be picked for an activity: steady and dense
 * for focused work, say, or energetic and varied for a run.
 */
@Entity(
    tableName = "track_profiles",
    foreignKeys = [
        ForeignKey(entity = Track::class, parentColumns = ["id"], childColumns = ["trackId"], onDelete = ForeignKey.CASCADE),
    ],
)
data class TrackProfile(
    @PrimaryKey val trackId: Long,
    val energy: Int,
    val tempo: Int,
    val complexity: Int,
    /** 1 is flat throughout; 5 has big swings and sudden spikes. */
    val variation: Int,
    /** 1 is sparse; 5 is a wall of sound. */
    val density: Int,
    val description: String,
    /** False when the model said it doesn't know this song and judged by the artist or title. */
    val certain: Boolean,
    val origin: String,
    /** 1 for the first scoring, 2 once the song was scored again with the web research on its artist and album. */
    @ColumnInfo(defaultValue = "1") val pass: Int = 1,
    /** The model that wrote the scores; empty when it wasn't recorded. */
    @ColumnInfo(defaultValue = "''") val model: String = "",
)
