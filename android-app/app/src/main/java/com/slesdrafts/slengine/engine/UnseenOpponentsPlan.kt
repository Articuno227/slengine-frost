package com.slesdrafts.slengine.engine

import com.slesdrafts.slengine.model.BrawlerCatalog
import com.slesdrafts.slengine.model.DraftPhase
import com.slesdrafts.slengine.model.DraftSnapshot
import com.slesdrafts.slengine.model.OverlayHudState
import java.time.LocalDate

/** Local-only map/team baseline when opponents are still completely unknown (such as
 * simultaneous event picks). This is not a Ranked draft simulation or an event-specific win rate.
 * Never guess an opponent, turn, physical owner, or a missing visible locked portrait. */
internal fun unseenOpponentsAdvice(state: OverlayHudState, board: DraftSnapshot, table: RankedTable?, today: LocalDate): DraftAdvice? {
    if (!state.isLiveActive || board.phase != DraftPhase.PICK || board.unresolvedLockedPick ||
        board.redPicks.isNotEmpty() || board.hoveringRed != null || board.bluePicks.size !in 0..3 ||
        board.remainingBlueSlot != null) return null
    val blue = board.bluePicks.map(BrawlerCatalog::canonicalKey)
    if (blue.distinct().size != blue.size || blue.any { it.isBlank() }) return null
    val excluded = (board.bans + board.blueBans + board.redBans).map(BrawlerCatalog::canonicalKey).toSet()
    if (blue.any { it in excluded }) return null
    val remaining = 3 - blue.size
    val slots = if (remaining > 0) table?.lineups?.plan(
        LineupRequest(board.mapKey, blue.sorted(), emptyList(), excluded,
            List(remaining) { PlanPosition(AdviceRole.UNKNOWN, null) }, ConditionalOwnPool.Unrestricted), today)
        else null
    return DraftAdvice(AdviceTurn.UNKNOWN,
        unseenOpponentsPlan = slots?.let { LocalTeamPlan(LocalPlanStage.CONDITIONAL, it) },
        knownAlliesOnly = true)
}
