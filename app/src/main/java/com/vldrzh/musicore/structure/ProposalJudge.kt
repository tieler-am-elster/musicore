package com.vldrzh.musicore.structure

/**
 * Scores proposals so that the best of several can be kept. A proposal earns points for each of three things
 * the owner asked for, and loses some for items left in the Inbox, huge categories and rules stuffed with
 * conditions. What counts as "steady", "dense" or "quiet" is judged against the library's own percentiles,
 * on the average scores of a category's members.
 */
class ProposalJudge(private val data: LibraryData, private val minCategoryItems: Int) {
    enum class Need(val description: String) {
        STEADY_DENSE("a steady, dense category for working"),
        ENERGETIC_VARIED("an energetic, varied category for running"),
        QUIET_AMBIENT("a quiet, sparse ambient category"),
    }

    private val items = data.targets.size
    private val largeLimit = maxOf(minCategoryItems, items / 3)
    private val minActivity = maxOf(minCategoryItems, minOf(MIN_ACTIVITY_ITEMS, items / 20))

    private val steadyVariation = percentile("variation", 45)
    private val denseDensity = percentile("density", 50)
    private val energeticEnergy = percentile("energy", 60)
    private val variedVariation = percentile("variation", 55)
    private val quietEnergy = percentile("energy", 25)
    private val sparseDensity = percentile("density", 40)

    private fun percentile(scale: String, p: Int): Double {
        val values = data.targets.map { it.scales[scale] }.sorted()
        return if (values.isEmpty()) 0.0 else values[((values.size - 1) * p) / 100]
    }

    private fun ProposedCategory.mean(scale: String) = entries.map { it.target.scales[scale] }.average()

    fun met(category: ProposedCategory, need: Need): Boolean {
        val size = category.entries.size
        return when (need) {
            Need.STEADY_DENSE ->
                size in minActivity..largeLimit && category.mean("variation") <= steadyVariation && category.mean("density") >= denseDensity
            Need.ENERGETIC_VARIED ->
                size in minActivity..largeLimit && category.mean("energy") >= energeticEnergy && category.mean("variation") >= variedVariation
            Need.QUIET_AMBIENT -> size in minCategoryItems..largeLimit && category.mean("energy") <= quietEnergy * 1.25 &&
                (category.rule.anyGenres.any { "ambient" in it } || (category.mean("energy") <= quietEnergy && category.mean("density") <= sparseDensity))
        }
    }

    fun needsMet(proposal: Proposal): Set<Need> = Need.values().filter { need ->
        proposal.collections.any { collection -> collection.categories.any { met(it, need) } }
    }.toSet()

    fun score(proposal: Proposal): Double {
        val categories = proposal.collections.flatMap { it.categories }
        var score = needsMet(proposal).size * NEED_POINTS
        score -= if (items == 0) 0.0 else proposal.inbox.size.toDouble() / items * INBOX_PENALTY
        score -= categories.count { it.entries.size > largeLimit } * LARGE_PENALTY
        score -= categories.count { it.rule.ranges.size > MAX_RANGES || it.rule.anyGenres.size + it.rule.anyMoods.size > MAX_TAGS } * COMPLEX_PENALTY
        score += minOf(categories.size, MAX_COUNTED_CATEGORIES) * CATEGORY_BONUS
        return score
    }

    private companion object {
        const val MIN_ACTIVITY_ITEMS = 15
        const val NEED_POINTS = 10.0
        const val INBOX_PENALTY = 20.0
        const val LARGE_PENALTY = 3.0
        const val COMPLEX_PENALTY = 1.0
        const val CATEGORY_BONUS = 0.1
        const val MAX_RANGES = 3
        const val MAX_TAGS = 6
        const val MAX_COUNTED_CATEGORIES = 20
    }
}
