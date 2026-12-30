package com.slesdrafts.slengine.engine

import com.slesdrafts.slengine.model.*

/** A future known allied turn, without inserting imagined enemy picks into a DraftSnapshot. */
internal data class UpcomingAlliedTurn(
    val blueSlots: List<Int>, val pendingEnemyPicks: Int, val ownSlot: Int? = null
) {
    val teammateSlots = blueSlots.filter { it != ownSlot }
}

internal fun DraftSnapshot.upcomingAlliedTurn(): UpcomingAlliedTurn? {
    if (phase != DraftPhase.PICK || !fitsOrder || currentTurnTeam != TeamColor.RED || remainingBlueSlot != null)
        return null
    val owner = myBlueSlot?.takeIf { it in 0..2 } ?: return null
    val remaining = pickOrder.drop(totalPicks)
    val enemies = remaining.takeWhile { it == TeamColor.RED }.size
    val count = remaining.drop(enemies).takeWhile { it == TeamColor.BLUE }.size
    if (enemies !in 1..2 || count !in 1..2) return null
    val slots = (bluePicks.size until bluePicks.size + count).toList()
    if (slots.any { it !in 0..2 }) return null
    return UpcomingAlliedTurn(slots, enemies, owner.takeIf { it in slots })
}

/** No filter is different from an enabled filter for which local evidence is missing. */
internal sealed interface ConditionalOwnPool {
    data object Unrestricted : ConditionalOwnPool
    data object Unavailable : ConditionalOwnPool
    data class Eligible(val keys: Set<String>) : ConditionalOwnPool

    fun permits(key: String): Boolean = when (this) {
        Unrestricted -> true
        Unavailable -> false
        is Eligible -> BrawlerCatalog.canonicalKey(key) in keys
    }

    companion object {
        private data class Filter(
            val onlyPower11: Boolean, val favorites: List<String>?, val gadget: Boolean,
            val starPower: Boolean, val hypercharge: Boolean, val minBuffies: Int
        )
        private data class Memo(val profile: ConnectedAccount?, val filter: Filter,
                                val boosts: Set<String>, val result: ConditionalOwnPool)
        @Volatile private var memo: Memo? = null

        /** Only inspect the known local profile. Never refresh it as part of a draft.
         * Use stricter evidence for speculative own picks than a server's fallback list:
         * absent ownership/loadout fields cannot silently satisfy an enabled filter. */
        @Synchronized
        fun from(settings: SlengineSettings, profile: ConnectedAccount?): ConditionalOwnPool {
            val filter = Filter(settings.onlyPower11,
                settings.favoriteBrawlerKeys.takeIf { settings.onlyFavorites }, settings.needGadget,
                settings.needStarPower, settings.needHypercharge, settings.minBuffies)
            val boosts = BoostCatalog.boostedKeys
            memo?.let { if (it.profile === profile && it.filter == filter && it.boosts == boosts) return it.result }
            val result = compute(settings, profile, filter.favorites, boosts)
            memo = Memo(profile, filter, boosts, result)
            return result
        }

        private fun compute(settings: SlengineSettings, profile: ConnectedAccount?, favorites: List<String>?,
                            boosts: Set<String>): ConditionalOwnPool {
            val favoriteKeys = favorites?.map(BrawlerCatalog::canonicalKey)?.filter { BrawlerCatalog.info(it) != null }?.toSet()
            if (favoriteKeys?.isEmpty() == true) return Unavailable
            val powers = profile?.brawlerPowers?.takeIf { it.isNotEmpty() }
            if ((settings.onlyPower11 || settings.mustHave) && powers == null) return Unavailable

            val knownOwned = powers?.keys?.map(BrawlerCatalog::canonicalKey)?.toSet()?.plus(boosts)
            var eligible = when {
                knownOwned != null && favoriteKeys != null -> knownOwned intersect favoriteKeys
                knownOwned != null -> knownOwned
                favoriteKeys != null -> favoriteKeys
                else -> return Unrestricted
            }
            if (settings.onlyPower11 || settings.mustHave) {
                val account = profile ?: return Unavailable
                eligible = eligible.filterTo(HashSet()) { key ->
                    if (key in boosts) return@filterTo true
                    val power = account.brawlerPowers[key] ?: return@filterTo false
                    if (settings.onlyPower11 && power < 11) return@filterTo false
                    // The saved profile can explicitly describe equipment gaps for a P11
                    // brawler. An omitted gap field is ambiguous, so require this evidence.
                    if ((settings.needGadget || settings.needStarPower) &&
                        (power < 11 || key !in account.brawlerMissing)) return@filterTo false
                    if (settings.needHypercharge && key !in account.brawlerHypercharges) return@filterTo false
                    if (settings.minBuffies > 0 &&
                        (account.brawlerBuffies[key] ?: -1) < settings.minBuffies) return@filterTo false
                    BuildAdvice.fits(account, key, settings)
                }
            }
            return Eligible(eligible)
        }
    }
}

internal enum class NextLocalUnavailable(val de: String, val en: String) {
    NO_DATA("Lokale Daten fehlen", "Local data unavailable"),
    EXPIRED("Lokale Daten abgelaufen", "Local data expired"),
    NO_MAP("Keine lokalen Kartendaten", "No local map data"),
    INSUFFICIENT("Zu wenig lokale Daten", "Insufficient local data"),
    UNSUPPORTED_MODEL("Keine lokalen Modelldaten", "No local model data"),
    OWN_POOL_UNKNOWN("Eigene Auswahl unbekannt", "Own pool unavailable"),
    NO_ELIGIBLE_OWN("Kein passender eigener Pick", "No eligible own pick")
}

/** The signature is the *known current board*, not a fabricated future board. No score,
 * confidence or server rank is attached. The candidate is useful only if still available
 * after the remaining opponent choices. */
internal data class ConditionalNextAdvice(
    val boardSignature: String,
    val turn: UpcomingAlliedTurn,
    val slots: List<AdviceSlot> = emptyList(),
    val unavailable: NextLocalUnavailable? = null
) {
    val pendingEnemyPicks get() = turn.pendingEnemyPicks
}
