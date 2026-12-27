package com.slesdrafts.slengine.model

/**
 * What to do with a finished draft: whom to target, whom to avoid and which teammate needs help. Only from the duels
 * of the engine, and only when one of them is clear; lanes and gears are not in the data.
 */
data class DraftPlan(val rows: List<Row>) {
    enum class Kind { TARGET, AVOID, PROTECT }

    /** [key] is the brawler the word is about, [other] who it is against; null when that is the player. */
    data class Row(val kind: Kind, val key: String, val other: String?, val points: Double)

    fun row(kind: Kind) = rows.firstOrNull { it.kind == kind }

    companion object {
        /** From one point on a duel is clear: that is the middle of real drafts, about 6 of 10 players get a target. */
        const val CLEAR = 1.0

        /** [cells] from the view of Blue, [own] = the brawler of the player if it is known. */
        fun of(cells: List<MatchupCell>, own: String?): DraftPlan? {
            fun key(k: String) = BrawlerCatalog.canonicalKey(k)
            val me = own?.let(::key)?.takeIf { o -> cells.any { key(it.blueKey) == o } }
            val mine = if (me == null) cells else cells.filter { key(it.blueKey) == me }
            val best = mine.maxByOrNull { it.points }?.takeIf { it.points >= CLEAR }
            val worst = if (me == null) null else mine.minByOrNull { it.points }?.takeIf { it.points <= -CLEAR }
            val help = cells.filter { key(it.blueKey) != me }.minByOrNull { it.points }?.takeIf { it.points <= -CLEAR }
            return listOfNotNull(
                best?.let { Row(Kind.TARGET, it.redKey, if (me == null) it.blueKey else null, it.points) },
                worst?.let { Row(Kind.AVOID, it.redKey, null, it.points) },
                help?.let { Row(Kind.PROTECT, it.blueKey, it.redKey, it.points) },
            ).takeIf { it.isNotEmpty() }?.let(::DraftPlan)
        }
    }
}
