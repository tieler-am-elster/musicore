package com.vldrzh.musicore.structure

import com.vldrzh.musicore.data.PlannedCategory
import com.vldrzh.musicore.data.PlannedCollection
import com.vldrzh.musicore.data.PlannedEntry
import com.vldrzh.musicore.data.PlannedStructure

/** [edited] marks what the user changed in the preview: that becomes theirs and locked when applied. */
data class ProposedEntry(val target: Target, val edited: Boolean = false)

data class ProposedCategory(
    val name: String,
    val description: String,
    val rule: Rule,
    val entries: List<ProposedEntry>,
    val edited: Boolean = false,
)

data class ProposedCollection(
    val name: String,
    val description: String,
    val categories: List<ProposedCategory>,
    val edited: Boolean = false,
)

/** A structure shown for approval. Every edit returns a new proposal. */
data class Proposal(
    val collections: List<ProposedCollection>,
    /** Artists and albums that no category took. */
    val inbox: List<Target>,
    val uncoveredSongs: Int,
    /** What the proposal left out or could not do, to tell the user. */
    val notes: List<String> = emptyList(),
) {
    val items get() = collections.sumOf { collection -> collection.categories.sumOf { it.entries.size } }

    fun renameCollection(collection: Int, name: String): Proposal {
        val clean = name.trim().take(MAX_NAME)
        val current = collections.getOrNull(collection) ?: return this
        if (clean.isEmpty() || clean == current.name) return this
        return copy(collections = collections.replaced(collection, current.copy(name = clean, edited = true)))
    }

    fun renameCategory(collection: Int, category: Int, name: String): Proposal {
        val clean = name.trim().take(MAX_NAME)
        val parent = collections.getOrNull(collection) ?: return this
        val current = parent.categories.getOrNull(category) ?: return this
        if (clean.isEmpty() || clean == current.name) return this
        return withCategories(collection, parent.categories.replaced(category, current.copy(name = clean, edited = true)))
    }

    /** Moves every entry of [from] into [into] and removes [from]. Entries already in [into] aren't doubled. */
    fun mergeCategory(collection: Int, from: Int, into: Int): Proposal {
        val parent = collections.getOrNull(collection) ?: return this
        val source = parent.categories.getOrNull(from) ?: return this
        val target = parent.categories.getOrNull(into) ?: return this
        if (from == into) return this
        val known = target.entries.map { it.target.key }.toSet()
        val added = source.entries.filter { it.target.key !in known }.map { it.copy(edited = true) }
        val merged = target.copy(entries = (target.entries + added).sortedBy { it.target.label.lowercase() }, edited = true)
        val remaining = parent.categories.replaced(into, merged).filterIndexed { index, _ -> index != from }
        return withCategories(collection, remaining)
    }

    /** Moves one entry to another category of the same collection. */
    fun moveEntry(collection: Int, from: Int, entry: Int, to: Int): Proposal {
        val parent = collections.getOrNull(collection) ?: return this
        val source = parent.categories.getOrNull(from) ?: return this
        val target = parent.categories.getOrNull(to) ?: return this
        val moved = source.entries.getOrNull(entry) ?: return this
        if (from == to) return this
        val updatedSource = source.copy(entries = source.entries.filterIndexed { index, _ -> index != entry })
        val updatedTarget = if (target.entries.any { it.target.key == moved.target.key }) {
            target
        } else {
            target.copy(entries = (target.entries + moved.copy(edited = true)).sortedBy { it.target.label.lowercase() })
        }
        return withCategories(collection, parent.categories.replaced(from, updatedSource).replaced(to, updatedTarget))
    }

    private fun withCategories(collection: Int, categories: List<ProposedCategory>): Proposal {
        val parent = collections[collection]
        return copy(collections = collections.replaced(collection, parent.copy(categories = categories)))
    }

    fun toPlanned(summary: String): PlannedStructure = PlannedStructure(
        collections = collections.map { collection ->
            PlannedCollection(
                collection.name,
                collection.description,
                collection.categories.map { category ->
                    PlannedCategory(category.name, category.description, category.rule.toJson(), category.entries.map { it.planned() }, category.edited)
                },
                collection.edited,
            )
        },
        inbox = inbox.map { ProposedEntry(it).planned() },
        summary = summary,
    )

    private fun ProposedEntry.planned() = PlannedEntry(
        artistId = target.id.takeIf { target.kind == Target.Kind.ARTIST },
        albumId = target.id.takeIf { target.kind == Target.Kind.ALBUM },
        edited = edited,
    )

    private fun <T> List<T>.replaced(index: Int, item: T): List<T> = mapIndexed { i, old -> if (i == index) item else old }

    companion object {
        const val MAX_NAME = 60
    }
}
