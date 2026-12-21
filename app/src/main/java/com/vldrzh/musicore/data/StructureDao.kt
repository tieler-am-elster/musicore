package com.vldrzh.musicore.data

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.Query
import androidx.room3.Transaction
import kotlinx.coroutines.flow.Flow

/** The average scores of an artist or an album. [parentId] is the artist's own ID, or the album's artist. */
data class ScaleRow(
    val id: Long,
    val parentId: Long,
    val name: String,
    val parentName: String,
    val songs: Int,
    val energy: Double,
    val tempo: Double,
    val complexity: Double,
    val variation: Double,
    val density: Double,
)

data class TagCount(val id: Long, val kind: String, val name: String, val songs: Int)

data class CollectionSummary(val name: String, val kind: String, val categories: Int, val entries: Int)

/** A proposal in the plain form that gets saved. */
data class PlannedEntry(val artistId: Long?, val albumId: Long?, val edited: Boolean)

data class PlannedCategory(
    val name: String,
    val description: String,
    val ruleJson: String?,
    val entries: List<PlannedEntry>,
    val edited: Boolean,
)

data class PlannedCollection(val name: String, val description: String, val categories: List<PlannedCategory>, val edited: Boolean)

data class PlannedStructure(val collections: List<PlannedCollection>, val inbox: List<PlannedEntry>, val summary: String)

@Dao
interface StructureDao {
    @Query(
        """SELECT ar.id AS id, ar.id AS parentId, ar.name AS name, ar.name AS parentName, COUNT(*) AS songs,
        AVG(p.energy) AS energy, AVG(p.tempo) AS tempo, AVG(p.complexity) AS complexity,
        AVG(p.variation) AS variation, AVG(p.density) AS density
        FROM artists ar JOIN tracks t ON t.artistId = ar.id JOIN track_profiles p ON p.trackId = t.id GROUP BY ar.id""",
    )
    suspend fun artistScales(): List<ScaleRow>

    @Query(
        """SELECT al.id AS id, al.artistId AS parentId, al.title AS name, ar.name AS parentName, COUNT(*) AS songs,
        AVG(p.energy) AS energy, AVG(p.tempo) AS tempo, AVG(p.complexity) AS complexity,
        AVG(p.variation) AS variation, AVG(p.density) AS density
        FROM albums al JOIN artists ar ON ar.id = al.artistId
        JOIN tracks t ON t.albumId = al.id JOIN track_profiles p ON p.trackId = t.id GROUP BY al.id""",
    )
    suspend fun albumScales(): List<ScaleRow>

    @Query(
        """SELECT t.artistId AS id, g.kind AS kind, g.name AS name, COUNT(*) AS songs FROM tracks t
        JOIN track_tags tt ON tt.trackId = t.id JOIN tags g ON g.id = tt.tagId GROUP BY t.artistId, g.id""",
    )
    suspend fun artistTags(): List<TagCount>

    @Query(
        """SELECT t.albumId AS id, g.kind AS kind, g.name AS name, COUNT(*) AS songs FROM tracks t
        JOIN track_tags tt ON tt.trackId = t.id JOIN tags g ON g.id = tt.tagId
        WHERE t.albumId IS NOT NULL GROUP BY t.albumId, g.id""",
    )
    suspend fun albumTags(): List<TagCount>

    @Query("SELECT name FROM tags WHERE kind = :kind")
    suspend fun tagNames(kind: String): List<String>

    @Query(
        """SELECT c.name AS name, c.kind AS kind, COUNT(DISTINCT k.id) AS categories, COUNT(e.id) AS entries
        FROM collections c LEFT JOIN collection_categories k ON k.collectionId = c.id
        LEFT JOIN collection_entries e ON e.categoryId = k.id
        GROUP BY c.id ORDER BY c.kind, c.position, c.id""",
    )
    fun summaries(): Flow<List<CollectionSummary>>

    @Query("SELECT * FROM change_sets WHERE appliedAt IS NOT NULL AND undoneAt IS NULL ORDER BY id DESC LIMIT 1")
    fun lastApplied(): Flow<ChangeSet?>

    /**
     * Adds the proposal. Collections and categories that already exist, whoever wrote them, are reused by
     * name, and the AI refreshes only the descriptions of its own. The user's rows are never changed.
     */
    @Transaction
    suspend fun apply(plan: PlannedStructure, source: String, now: Long): Long {
        val set = insert(ChangeSet(createdAt = now, appliedAt = now, undoneAt = null, source = source, summary = plan.summary))
        for (collection in plan.collections) {
            val collectionId = collectionFor(collection.name, collection.description, CollectionKind.NORMAL, collection.edited, set)
            for (category in collection.categories) {
                val categoryId = categoryFor(collectionId, category.name, category.description, category.ruleJson, category.edited, set)
                addEntries(categoryId, category.entries, set)
            }
        }
        if (plan.inbox.isNotEmpty()) {
            val inbox = collectionFor(InboxNames.COLLECTION, "Artists and albums that fit no category.", CollectionKind.INBOX, false, set)
            addEntries(categoryFor(inbox, InboxNames.CATEGORY, "", null, false, set), plan.inbox, set)
        }
        return set
    }

    /** Removes what the change set added and the AI still owns. Anything the user touched stays. */
    @Transaction
    suspend fun undo(setId: Long, now: Long) {
        deleteAiEntries(setId)
        deleteEmptyAiCategories(setId)
        deleteEmptyAiCollections(setId)
        markUndone(setId, now)
    }

    private suspend fun collectionFor(name: String, description: String, kind: String, edited: Boolean, set: Long): Long {
        val existing = collectionIdByName(name)
        if (existing != null) {
            if (!edited) refreshCollection(existing, description)
            return existing
        }
        val origin = if (edited) Origin.USER else Origin.AI
        return insert(
            LibraryCollection(name = name, description = description, kind = kind, position = collectionCount(), origin = origin, changeSetId = set),
        )
    }

    private suspend fun categoryFor(collectionId: Long, name: String, description: String, ruleJson: String?, edited: Boolean, set: Long): Long {
        val existing = categoryIdByName(collectionId, name)
        if (existing != null) {
            if (!edited) refreshCategory(existing, description, ruleJson)
            return existing
        }
        val origin = if (edited) Origin.USER else Origin.AI
        return insert(
            CollectionCategory(
                collectionId = collectionId,
                name = name,
                description = description,
                position = categoryCount(collectionId),
                origin = origin,
                ruleJson = ruleJson,
                changeSetId = set,
            ),
        )
    }

    private suspend fun addEntries(categoryId: Long, entries: List<PlannedEntry>, set: Long) {
        var position = entryCount(categoryId)
        for (entry in entries) {
            if (entryExists(categoryId, entry.artistId, entry.albumId) > 0) continue
            val origin = if (entry.edited) Origin.USER else Origin.AI
            insert(CollectionEntry(categoryId = categoryId, artistId = entry.artistId, albumId = entry.albumId, position = position++, origin = origin, changeSetId = set))
        }
    }

    @Query("SELECT id FROM collections WHERE LOWER(name) = LOWER(:name) LIMIT 1")
    suspend fun collectionIdByName(name: String): Long?

    @Query("SELECT id FROM collection_categories WHERE collectionId = :collectionId AND LOWER(name) = LOWER(:name) LIMIT 1")
    suspend fun categoryIdByName(collectionId: Long, name: String): Long?

    @Query("UPDATE collections SET description = :description WHERE id = :id AND origin = 'ai'")
    suspend fun refreshCollection(id: Long, description: String)

    @Query("UPDATE collection_categories SET description = :description, ruleJson = :ruleJson WHERE id = :id AND origin = 'ai'")
    suspend fun refreshCategory(id: Long, description: String, ruleJson: String?)

    @Query("SELECT COUNT(*) FROM collections")
    suspend fun collectionCount(): Int

    @Query("SELECT COUNT(*) FROM collection_categories WHERE collectionId = :collectionId")
    suspend fun categoryCount(collectionId: Long): Int

    @Query("SELECT COUNT(*) FROM collection_entries WHERE categoryId = :categoryId")
    suspend fun entryCount(categoryId: Long): Int

    @Query("SELECT COUNT(*) FROM collection_entries WHERE categoryId = :categoryId AND artistId IS :artistId AND albumId IS :albumId")
    suspend fun entryExists(categoryId: Long, artistId: Long?, albumId: Long?): Int

    @Query("DELETE FROM collection_entries WHERE changeSetId = :setId AND origin = 'ai'")
    suspend fun deleteAiEntries(setId: Long)

    @Query(
        """DELETE FROM collection_categories WHERE changeSetId = :setId AND origin = 'ai'
        AND id NOT IN (SELECT categoryId FROM collection_entries)""",
    )
    suspend fun deleteEmptyAiCategories(setId: Long)

    @Query(
        """DELETE FROM collections WHERE changeSetId = :setId AND origin = 'ai'
        AND id NOT IN (SELECT collectionId FROM collection_categories)""",
    )
    suspend fun deleteEmptyAiCollections(setId: Long)

    @Query("UPDATE change_sets SET undoneAt = :now WHERE id = :id")
    suspend fun markUndone(id: Long, now: Long)

    @Query("SELECT * FROM collections ORDER BY kind, position, id")
    suspend fun collections(): List<LibraryCollection>

    @Query("SELECT * FROM collection_categories WHERE collectionId = :collectionId ORDER BY position, id")
    suspend fun categories(collectionId: Long): List<CollectionCategory>

    @Query("SELECT * FROM collection_entries WHERE categoryId = :categoryId ORDER BY position, id")
    suspend fun entries(categoryId: Long): List<CollectionEntry>

    @Query("UPDATE collection_categories SET name = :name, origin = 'user' WHERE id = :id")
    suspend fun renameCategoryAsUser(id: Long, name: String)

    @Insert
    suspend fun insert(set: ChangeSet): Long

    @Insert
    suspend fun insert(collection: LibraryCollection): Long

    @Insert
    suspend fun insert(category: CollectionCategory): Long

    @Insert
    suspend fun insert(entry: CollectionEntry): Long
}
