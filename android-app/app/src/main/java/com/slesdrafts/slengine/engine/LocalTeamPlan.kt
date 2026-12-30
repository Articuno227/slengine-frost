package com.slesdrafts.slengine.engine

import com.slesdrafts.slengine.model.*
import java.time.LocalDate

internal enum class LocalPlanStage { BAN, CURRENT, CONDITIONAL }

/** Relative evidence for two displayed keys. Neither is guaranteed safe. */
internal data class PickTradeoff(
    val lowerCounterCostKey: String,
    val higherImmediateKey: String,
    /** A still available response to higherImmediateKey, not a predicted enemy lock. */
    val openCounterKey: String
)

/**
 * Separate HUD data. All alternatives are provisional local substitutions, even when the
 * primary is from the server. No row is a confirmed lock, server rank, grade or win rate.
 * A conditional plan is invalidated on the next real lock, never promoted into an evaluation.
 */
internal data class LocalTeamPlan(
    val stage: LocalPlanStage,
    val slots: List<LocalPlanSlot>,
    val primarySource: AdviceSource = AdviceSource.LOCAL,
    val pendingEnemyPicks: Int = 0,
    val tradeoff: PickTradeoff? = null
)

/** Called only after the live/capture guards and server/forecast provenance checks. */
internal fun RankedLineups.localPlan(
    state: OverlayHudState, board: DraftSnapshot, today: LocalDate, targets: AdviceTargets,
    primary: AdviceGroup? = null, personal: PersonalPick? = null, conditional: ConditionalNextAdvice? = null,
    ranked: SlengineEvaluation? = null
): LocalTeamPlan? {
    if (state.settings.model == "pro") return null
    val stage: LocalPlanStage
    val positions: List<PlanPosition>
    var pending = 0
    var source = AdviceSource.LOCAL
    val excluded = HashSet<String>()
    fun exclude(keys: List<String>) = keys.mapTo(excluded, BrawlerCatalog::canonicalKey)
    exclude(board.bans)
    exclude(board.blueBans)
    exclude(board.redBans)
    // Physical ownership comes from targets. Within each team the matchup sums are unordered.
    val blue = board.bluePicks.map(BrawlerCatalog::canonicalKey).sorted()
    val red = board.redPicks.map(BrawlerCatalog::canonicalKey).sorted()

    fun open(own: Int?, mates: List<Int>) = buildList {
        if (own != null) add(PlanPosition(AdviceRole.OWN, own))
        for (slot in mates) add(PlanPosition(AdviceRole.TEAMMATE, mates.singleOrNull()))
    }
    fun fixed(slots: List<AdviceSlot>) = slots.map {
        PlanPosition(it.role, it.blueSlot, BrawlerCatalog.canonicalKey(it.key))
    }

    when {
        board.phase == DraftPhase.BAN -> {
            if (board.totalPicks != 0 || board.remainingBlueSlot != null) return null
            stage = LocalPlanStage.BAN
            val own = board.myBlueSlot?.takeIf { it in 0..2 }
            positions = if (own == null) List(3) { PlanPosition(AdviceRole.UNKNOWN, null) }
                else open(own, (0..2).filter { it != own })
        }
        targets.turn == AdviceTurn.OPPONENT -> {
            val turn = board.upcomingAlliedTurn() ?: return null
            stage = LocalPlanStage.CONDITIONAL
            pending = turn.pendingEnemyPicks
            // Reserve a hover, but never add it to the confirmed matchup cells.
            board.hoveringRed?.let { excluded.add(BrawlerCatalog.canonicalKey(it)) }
            positions = when {
                primary != null -> {
                    val after = if (primary.source == AdviceSource.SERVER) state.teamForecast?.after
                        else state.quickTeam?.board
                    if (after == null || primary.boardSignature != after.changeSignature) return null
                    // A sure tracker transition can precede the hover label.
                    for (key in after.redPicks.map(BrawlerCatalog::canonicalKey)) if (key !in red) excluded.add(key)
                    source = primary.source
                    fixed(primary.slots)
                }
                conditional != null -> fixed(conditional.slots)
                else -> open(turn.ownSlot, turn.teammateSlots)
            }
        }
        targets.turn == AdviceTurn.OWN || targets.turn == AdviceTurn.TEAMMATE || targets.turn == AdviceTurn.BOTH -> {
            stage = LocalPlanStage.CURRENT
            source = primary?.source ?: AdviceSource.LOCAL
            positions = when {
                personal != null -> listOf(PlanPosition(AdviceRole.OWN, targets.own,
                    BrawlerCatalog.canonicalKey(personal.ranked.recommendation.key)))
                primary != null -> fixed(primary.slots)
                else -> open(targets.own, targets.mates)
            }
        }
        else -> return null
    }
    if (positions.isEmpty() || stage != LocalPlanStage.BAN && positions.any { it.role == AdviceRole.UNKNOWN })
        return null
    val owner = if (positions.all { it.role == AdviceRole.TEAMMATE }) ConditionalOwnPool.Unrestricted
        else ConditionalOwnPool.from(state.settings, state.account)
    val request = LineupRequest(board.mapKey, blue, red, excluded, positions, owner)
    val slots = plan(request, today) ?: return null
    val tradeoff = if (stage == LocalPlanStage.CURRENT && source == AdviceSource.SERVER &&
        !board.isDoublePickTurn && red.size < 3 && ranked != null)
        ranked.tradeoff(slots.single(), excluded, blue, red) else null
    return LocalTeamPlan(stage, slots, source, pending, tradeoff)
}

/** Compare only verified single rows for this board. A missing warning is not zero cost.
 * Never attribute the team-wide dangerWarning or a duo's score to one brawler. */
private fun SlengineEvaluation.tradeoff(
    slot: LocalPlanSlot, excluded: Set<String>, blue: List<String>, red: List<String>
): PickTradeoff? {
    data class Evidence(val key: String, val immediate: Double, val cost: Double, val counter: String)
    fun evidence(key: String): Evidence? {
        val row = picks.singleOrNull { BrawlerCatalog.canonicalKey(it.key) == key } ?: return null
        if (row.partnerKey != null) return null
        val immediate = row.chanceAfter?.takeIf { it in 0.0..1.0 } ?: return null
        val danger = row.lastPickDanger ?: return null
        if (danger.ownKey != null && BrawlerCatalog.canonicalKey(danger.ownKey) != key) return null
        val cost = danger.costPoints.takeIf { it > 0.0 && it <= 100.0 } ?: return null
        val counter = BrawlerCatalog.info(danger.counterKey)?.key ?: return null
        if (counter == key || counter in excluded || counter in blue || counter in red) return null
        return Evidence(key, immediate, cost, counter)
    }
    val main = evidence(slot.primary.key) ?: return null
    for (other in slot.alternatives) {
        val alt = evidence(other.key) ?: continue
        if (main.immediate > alt.immediate && main.cost > alt.cost)
            return PickTradeoff(alt.key, main.key, main.counter)
        if (alt.immediate > main.immediate && alt.cost > main.cost)
            return PickTradeoff(main.key, alt.key, alt.counter)
    }
    return null
}
