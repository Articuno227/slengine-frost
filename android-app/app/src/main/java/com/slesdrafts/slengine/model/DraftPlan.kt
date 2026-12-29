package com.slesdrafts.slengine.model

/**
 * What to do with a finished draft: who of the own team goes on whom, and whom the player avoids. Only from the
 * duels of the engine, and only when it makes a difference; lanes and gears are not in the data.
 */
data class DraftPlan(val pairs: List<Pair>, val avoid: String?) {
    /** [blue] goes on [red]; [points] of the duel, positive = good for [blue]. [own]: the brawler of the player. */
    data class Pair(val blue: String, val red: String, val points: Double, val own: Boolean) {
        val good get() = points >= EVEN
        val bad get() = points <= -EVEN
    }

    companion object {
        /** From one point on a duel is clearly bad. */
        const val CLEAR = 1.0
        /** Below that a duel counts as even. */
        const val EVEN = 0.3
        /** So many points must lie between the best and the worst way to share them out, else any way is right. */
        const val SPREAD = 2.5
        private val WAYS = listOf(listOf(0, 1, 2), listOf(0, 2, 1), listOf(1, 0, 2), listOf(1, 2, 0), listOf(2, 0, 1), listOf(2, 1, 0))

        /** [cells] from the view of Blue, [own] = the brawler of the player if it is known: it comes first. */
        fun of(cells: List<MatchupCell>, own: String?): DraftPlan? {
            fun key(k: String) = BrawlerCatalog.canonicalKey(k)
            val points = cells.associate { (key(it.blueKey) to key(it.redKey)) to it.points }
            val blue = cells.map { key(it.blueKey) }.distinct()
            val red = cells.map { key(it.redKey) }.distinct()
            if (blue.size != 3 || red.size != 3 || points.size != 9) return null
            val ways = WAYS.map { way -> way to way.indices.sumOf { points.getValue(blue[it] to red[way[it]]) } }
            val best = ways.maxBy { it.second }
            if (best.second - ways.minOf { it.second } < SPREAD) return null
            val me = own?.let(::key)
            val pairs = best.first.mapIndexed { i, j -> Pair(blue[i], red[j], points.getValue(blue[i] to red[j]), blue[i] == me) }
            val mine = pairs.firstOrNull { it.own }
            val worst = mine?.let { m -> red.filter { it != m.red }.minBy { points.getValue(m.blue to it) } }
            return DraftPlan(pairs.sortedByDescending { it.own }, worst?.takeIf { points.getValue(mine.blue to it) <= -CLEAR })
        }
    }
}
