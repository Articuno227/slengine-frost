package com.slesdrafts.slengine.engine

import com.slesdrafts.slengine.model.DraftPhase
import com.slesdrafts.slengine.model.DraftSnapshot
import com.slesdrafts.slengine.model.TeamColor

/** A future known teammate turn, without inserting any imagined enemy picks into a DraftSnapshot. */
internal data class UpcomingTeammateTurn(val blueSlots: List<Int>, val pendingEnemyPicks: Int)

internal fun DraftSnapshot.upcomingTeammateTurn(): UpcomingTeammateTurn? {
    if (phase != DraftPhase.PICK || !fitsOrder || currentTurnTeam != TeamColor.RED || remainingBlueSlot != null)
        return null
    val owner = myBlueSlot?.takeIf { it in 0..2 } ?: return null
    val remaining = pickOrder.drop(totalPicks)
    val enemies = remaining.takeWhile { it == TeamColor.RED }.size
    val count = remaining.drop(enemies).takeWhile { it == TeamColor.BLUE }.size
    if (enemies !in 1..2 || count !in 1..2) return null
    val slots = (bluePicks.size until bluePicks.size + count).toList()
    // Never relabel a player's future own pick as advice for a teammate.
    if (slots.any { it !in 0..2 || it == owner }) return null
    return UpcomingTeammateTurn(slots, enemies)
}

internal enum class NextLocalUnavailable(val de: String, val en: String) {
    NO_DATA("Lokale Daten fehlen", "Local data unavailable"),
    EXPIRED("Lokale Daten abgelaufen", "Local data expired"),
    NO_MAP("Keine lokalen Kartendaten", "No local map data"),
    INSUFFICIENT("Zu wenig lokale Daten", "Insufficient local data"),
    UNSUPPORTED_MODEL("Keine lokalen Modelldaten", "No local model data")
}

/** The signature is the *known current board*, not a fabricated future board. No score,
 * confidence or server rank is attached. The candidate is only useful if still available
 * after the remaining opponent choices. */
internal data class ConditionalNextAdvice(
    val boardSignature: String,
    val turn: UpcomingTeammateTurn,
    val slots: List<AdviceSlot> = emptyList(),
    val unavailable: NextLocalUnavailable? = null
) {
    val pendingEnemyPicks get() = turn.pendingEnemyPicks
}
