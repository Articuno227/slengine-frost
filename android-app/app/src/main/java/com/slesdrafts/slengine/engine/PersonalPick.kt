package com.slesdrafts.slengine.engine

import com.slesdrafts.slengine.model.BrawlerCatalog

/** This is a preference policy, not a personalized probability or a replacement server rank.
 * Keep the original parsed rows and all raw scores, reasons and win chances intact. */
internal enum class PersonalPickReason { LESS_COMFORTABLE, PROFILE_FAMILIARITY, LOCAL_MATCH_FAMILIARITY }

internal data class PersonalPick(val ranked: RankedAdvice, val reason: PersonalPickReason)

internal object PersonalPickPolicy {
    // Only consider the first few verified server rows. Manual discomfort can break near ties,
    // never veto a pick; profile trophies alone are much weaker than an explicit preference.
    private const val SHORTLIST = 4
    private const val MANUAL_PENALTY = .02
    private const val PROFILE_BONUS = .005
    private const val EPS = 1e-9

    fun choose(
        entries: List<RankedAdvice>,
        lessComfortableKeys: List<String>,
        localFamiliarity: (String) -> Double = { 0.0 },
        familiarity: (String) -> Double = { 0.0 }
    ): PersonalPick? {
        val top = entries.firstOrNull() ?: return null
        val best = top.recommendation
        if (best.partnerKey != null || !best.winChance.isFinite() || !best.shownChance.isFinite()) return null
        val avoided = lessComfortableKeys.map(BrawlerCatalog::canonicalKey).toSet()
        fun disliked(key: String) = BrawlerCatalog.canonicalKey(key) in avoided
        fun signal(value: Double) = value.takeIf { it.isFinite() }?.coerceIn(0.0, 1.0) ?: 0.0
        fun bias(key: String): Double {
            if (disliked(key)) return -MANUAL_PENALTY
            return PROFILE_BONUS * maxOf(signal(familiarity(key)), signal(localFamiliarity(key)))
        }
        val bestBias = bias(best.key)
        var gain = EPS
        var chosen: RankedAdvice? = null
        for (entry in entries.drop(1).take(SHORTLIST - 1)) {
            val p = entry.recommendation
            if (p.partnerKey != null || !p.winChance.isFinite() || !p.shownChance.isFinite()) continue
            val preferenceGain = bias(p.key) - bestBias
            // Higher displayed chance alone must not reshuffle the server's look-ahead order.
            if (preferenceGain <= EPS) continue
            val cost = maxOf(0.0, best.winChance - p.winChance, best.shownChance - p.shownChance)
            // Max two percentage points of model trade-off, even when both signals agree.
            if (cost > MANUAL_PENALTY + EPS) continue
            val merit = preferenceGain - cost
            if (merit > gain) { gain = merit; chosen = entry }
        }
        return chosen?.let {
            val key = it.recommendation.key
            PersonalPick(it, when {
                disliked(best.key) && !disliked(key) -> PersonalPickReason.LESS_COMFORTABLE
                signal(localFamiliarity(key)) > signal(familiarity(key)) -> PersonalPickReason.LOCAL_MATCH_FAMILIARITY
                else -> PersonalPickReason.PROFILE_FAMILIARITY
            })
        }
    }
}
