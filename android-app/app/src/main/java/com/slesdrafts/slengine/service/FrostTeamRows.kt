package com.slesdrafts.slengine.service

import com.slesdrafts.slengine.engine.AdviceRole
import com.slesdrafts.slengine.engine.AdviceSource
import com.slesdrafts.slengine.engine.AdviceTiming
import com.slesdrafts.slengine.engine.DraftAdvice
import com.slesdrafts.slengine.engine.LocalPlanStage
import com.slesdrafts.slengine.model.BrawlerCatalog
import com.slesdrafts.slengine.model.DraftPhase
import com.slesdrafts.slengine.model.DraftSnapshot

/** Display only: no additional requests, optimistic locks or inferred ownership. */
internal enum class FrostTeamStage { LOCKED, BAN, CURRENT, NEXT, CONDITIONAL }

internal data class FrostTeamRow(
    val key: String,
    val role: AdviceRole?,
    val stage: FrostTeamStage,
    val source: AdviceSource? = null,
    val alternatives: List<String> = emptyList(),
    val personal: Boolean = false
)

/** Keep the allies in their own column even when the other team is picking.
 * Proposals are first (teammates first), followed by the known roster. A full
 * roster has only confirmed rows, never a suggestion or physical owner guess.
 */
internal fun frostTeamRows(board: DraftSnapshot, advice: DraftAdvice): List<FrostTeamRow> {
    val locked = board.shownBluePicks.map(BrawlerCatalog::canonicalKey).distinct()
    if (locked.size >= 3 || board.phase == DraftPhase.FINISHED) {
        val own = board.ownLockedBrawler?.let(BrawlerCatalog::canonicalKey)
            ?.takeIf { board.phase == DraftPhase.FINISHED && board.finalBlueSlots != null }
        return locked.take(3).map { FrostTeamRow(it, if (it == own) AdviceRole.OWN else null, FrostTeamStage.LOCKED) }
    }

    val taken = (locked + board.redPicks + board.bans + board.blueBans + board.redBans)
        .map(BrawlerCatalog::canonicalKey).toSet()
    val plan = advice.localPlan ?: advice.unseenOpponentsPlan
    val proposed = if (plan != null && plan.slots.isNotEmpty()) {
        val stage = when (plan.stage) {
            LocalPlanStage.BAN -> FrostTeamStage.BAN
            LocalPlanStage.CURRENT -> FrostTeamStage.CURRENT
            LocalPlanStage.CONDITIONAL -> if (advice.next != null) FrostTeamStage.NEXT else FrostTeamStage.CONDITIONAL
        }
        val primaries = plan.slots.map { BrawlerCatalog.canonicalKey(it.primary.key) }.toSet()
        plan.slots.map { slot ->
            val key = BrawlerCatalog.canonicalKey(slot.primary.key)
            FrostTeamRow(key, slot.role, stage, plan.primarySource,
                slot.alternatives.map { BrawlerCatalog.canonicalKey(it.key) }
                    .filter { it !in taken && it !in primaries }.distinct().take(2),
                personal = advice.personalOwn?.ranked?.recommendation?.key?.let(BrawlerCatalog::canonicalKey) == key)
        }
    } else {
        val columns = frostAdviceColumns(advice)
        listOfNotNull(columns.teammates, columns.own, columns.unknown).flatMap { column ->
            column.keys.map { key ->
                FrostTeamRow(BrawlerCatalog.canonicalKey(key), column.role,
                    if (column.conditional) FrostTeamStage.CONDITIONAL
                    else if (column.timing == AdviceTiming.NEXT) FrostTeamStage.NEXT else FrostTeamStage.CURRENT,
                    column.source, personal = column.personal)
            }
        }
    }
    val available = proposed.filter { it.key !in taken && it.key.isNotBlank() }
        .distinctBy { it.key }.sortedBy { if (it.role == AdviceRole.TEAMMATE) 0 else 1 }
        .take((3 - locked.size).coerceAtLeast(0))
    return available + locked.map { FrostTeamRow(it, null, FrostTeamStage.LOCKED) }
}
