package com.vldrzh.musicore.data

import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import androidx.room3.PrimaryKey

object CollectionKind {
    const val NORMAL = "normal"

    /** Holds the artists and albums that fit no category. */
    const val INBOX = "inbox"
}

object InboxNames {
    const val COLLECTION = "Inbox"
    const val CATEGORY = "Unsorted"
}

/** A way of browsing the library, such as by activity. Named LibraryCollection to not clash with Kotlin's Collection. */
@Entity(tableName = "collections")
data class LibraryCollection(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val description: String,
    val kind: String = CollectionKind.NORMAL,
    val pinned: Boolean = false,
    val position: Int,
    /** [Origin.AI] until the user edits it; the model never changes what the user wrote. */
    val origin: String,
    /** The change set that created it, so that undoing the set can remove it. */
    val changeSetId: Long? = null,
)

@Entity(
    tableName = "collection_categories",
    foreignKeys = [
        ForeignKey(entity = LibraryCollection::class, parentColumns = ["id"], childColumns = ["collectionId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("collectionId")],
)
data class CollectionCategory(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val collectionId: Long,
    val name: String,
    val description: String,
    val position: Int,
    val origin: String,
    /** The rule the AI used to fill the category, as JSON; null for categories the user made. */
    val ruleJson: String? = null,
    val changeSetId: Long? = null,
)

/** An artist or an album in a category: exactly one of [artistId] and [albumId] is set. */
@Entity(
    tableName = "collection_entries",
    foreignKeys = [
        ForeignKey(entity = CollectionCategory::class, parentColumns = ["id"], childColumns = ["categoryId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = Artist::class, parentColumns = ["id"], childColumns = ["artistId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = Album::class, parentColumns = ["id"], childColumns = ["albumId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("categoryId"), Index("artistId"), Index("albumId")],
)
data class CollectionEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val categoryId: Long,
    val artistId: Long? = null,
    val albumId: Long? = null,
    val note: String = "",
    val position: Int,
    val origin: String,
    val changeSetId: Long? = null,
)

/** One applied proposal, kept so that it can be undone. */
@Entity(tableName = "change_sets")
data class ChangeSet(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val createdAt: Long,
    val appliedAt: Long?,
    val undoneAt: Long?,
    /** What proposed it: the model's name. */
    val source: String,
    val summary: String,
)
