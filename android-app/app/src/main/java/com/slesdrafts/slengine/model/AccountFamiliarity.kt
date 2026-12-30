package com.slesdrafts.slengine.model

/**
 * Weak, own-account familiarity signal from the already connected profile's current brawler
 * trophies. These are progression observations, NOT games played, ranked skill, or win rates.
 *
 * Prestige/resets and time invested can obscure experience; therefore low/missing/zero cups never
 * penalize a pick. Only above-median, well-observed progression provides a bounded positive signal
 * for own-pick tie-breaking. No teammate inference, network requests, or live-frame computation.
 */
class AccountFamiliarity private constructor(
    /** Distinct brawlers reported by the connected profile, including not-yet-catalogued names. */
    val rosterBrawlerCount: Int,
    /** Distinct, owned catalog brawlers with positive reported trophies, not a battle sample size. */
    val observedBrawlerCount: Int,
    val loadedAtMs: Long,
    private val scores: Map<String, Double>
) {
    val coverage: Double = if (rosterBrawlerCount == 0) 0.0 else observedBrawlerCount.toDouble() / rosterBrawlerCount
    val positiveSignalBrawlerCount: Int get() = scores.size

    fun isFresh(nowMs: Long = System.currentTimeMillis()): Boolean =
        loadedAtMs > 0L && nowMs >= loadedAtMs && nowMs - loadedAtMs <= MAX_PROFILE_AGE_MS

    fun hasEvidence(nowMs: Long = System.currentTimeMillis()): Boolean = isFresh(nowMs) && scores.isNotEmpty()

    /** Dimensionless 0..1 proxy, not a probability. Zero is neutral, NOT an assessment of poor skill. */
    fun score(brawlerKey: String, nowMs: Long = System.currentTimeMillis()): Double {
        if (!isFresh(nowMs)) return 0.0
        return scores[brawlerKey] ?: scores[BrawlerCatalog.canonicalKey(brawlerKey)] ?: 0.0
    }

    companion object {
        // Deliberately provisional heuristic constants, not calibrated win probabilities.
        private const val MIN_OBSERVED_BRAWLERS = 5
        private const val MIN_COVERAGE = 0.5
        private const val SHRINKAGE_BRAWLERS = 12.0
        const val MAX_PROFILE_AGE_MS = 7L * 24L * 60L * 60L * 1000L

        /** Computes once per loaded/refreshed account, O(roster × log roster), not during a draft. */
        fun from(powers: Map<String, Int>, trophies: Map<String, Int>, loadedAtMs: Long): AccountFamiliarity {
            val roster = powers.keys.map(BrawlerCatalog::canonicalKey).filter { it.isNotEmpty() }.toSet()
            val owned = roster.filter { BrawlerCatalog.info(it) != null }.toSet()
            // Zero is ambiguous (unknown in some old persisted responses, or reset/Prestige).
            // Reject conflicting aliases instead of choosing an optimistic value.
            val observed = trophies.entries.groupBy { BrawlerCatalog.canonicalKey(it.key) }
                .mapNotNull { (key, entries) ->
                    val value = entries.map { it.value }.distinct().singleOrNull()
                    if (key !in owned || value == null || value <= 0) null else key to value
                }.sortedBy { it.second }
            val n = observed.size
            val coverage = if (roster.isEmpty()) 0.0 else n.toDouble() / roster.size
            if (n < MIN_OBSERVED_BRAWLERS || coverage < MIN_COVERAGE)
                return AccountFamiliarity(roster.size, n, loadedAtMs, emptyMap())

            val median = (observed[(n - 1) / 2].second.toDouble() + observed[n / 2].second) / 2.0
            val reliability = coverage * n / (n + SHRINKAGE_BRAWLERS)
            val scores = HashMap<String, Double>()
            var first = 0
            while (first < n) {
                val count = observed[first].second
                var end = first + 1
                while (end < n && observed[end].second == count) end++
                // Equal trophy totals share a midrank; no arbitrary ordering advantage.
                if (count > median) {
                    val percentile = (first + end - 1) / (2.0 * (n - 1))
                    val rankStrength = (2.0 * percentile - 1.0).coerceIn(0.0, 1.0)
                    val separation = (count - median) / (count + median)
                    val score = (reliability * rankStrength * separation).coerceIn(0.0, 1.0)
                    if (score > 0.0) for (i in first until end) scores[observed[i].first] = score
                }
                first = end
            }
            return AccountFamiliarity(roster.size, n, loadedAtMs, scores.toMap())
        }
    }
}
