package com.slesdrafts.slengine.engine

import com.slesdrafts.slengine.model.BrawlerCatalog
import com.slesdrafts.slengine.model.BrawlerRole
import com.slesdrafts.slengine.model.DraftPhase
import com.slesdrafts.slengine.model.DraftPlan
import com.slesdrafts.slengine.model.OverlayHudState
import com.slesdrafts.slengine.service.CaptureWatch

/** Matchup points describe brawlers, not players or lanes. A cover is an ally whose clear
 * favourable duel is against the threat this brawler should avoid, not a claim about synergy. */
internal data class FinalGameRow(val key: String, val role: BrawlerRole?, val own: Boolean,
    val target: String?, val avoid: String?, val cover: String?, val outlook: FinalMatchupOutlook)

/** A narrow matchup-based priority, not certainty about survival, lanes or player skill. */
internal enum class FinalMatchupOutlook { NEEDS_HELP, FAVORED, NEUTRAL }

internal data class FinalGamePlan(val rows: List<FinalGameRow>, val winPercent: Int?)

internal fun finalGamePlan(state: OverlayHudState): FinalGamePlan? {
    val board = state.snapshot ?: return null
    if (board.phase != DraftPhase.FINISHED || !board.fitsOrder || state.readingMap ||
        state.mapUnreadable || state.captureProblem != CaptureWatch.Problem.NONE) return null
    fun key(s: String) = BrawlerCatalog.canonicalKey(s)
    val blue = board.bluePicks.map(::key)
    val red = board.redPicks.map(::key)
    if (blue.size != 3 || red.size != 3 || (blue + red).distinct().size != 6) return null
    // Chronological picks cannot establish the player's current row in a live game.
    val own = board.ownLockedBrawler?.let(::key)?.takeIf {
        it in blue && (!state.isLiveActive || board.finalBlueSlots != null)
    }
    val ordered = if (own != null) listOf(own) + blue.filterNot { it == own } else blue
    val eval = state.evaluation?.takeIf {
        it.mapKey == board.mapKey && it.requestKey == adviceRequestKey(state, board) &&
            it.activeTeam == null && it.blueWinChance.isFinite() && it.blueWinChance in 0.0..1.0
    }
    val cells = eval?.matchups?.cells.orEmpty()
    val valid = cells.all { key(it.blueKey) in blue && key(it.redKey) in red && it.points.isFinite() } &&
        cells.map { key(it.blueKey) to key(it.redKey) }.distinct().size == cells.size
    val matrix = if (valid) cells.associate { (key(it.blueKey) to key(it.redKey)) to it.points } else emptyMap()
    val rows = ordered.map { b ->
        // Require a complete row before naming its strongest/weakest matchup.
        val duels = red.mapNotNull { r -> matrix[b to r]?.let { r to it } }
        val target = duels.takeIf { it.size == 3 }?.maxByOrNull { it.second }?.takeIf { it.second >= DraftPlan.CLEAR }?.first
        val avoid = duels.takeIf { it.size == 3 }?.minByOrNull { it.second }?.takeIf { it.second <= -DraftPlan.CLEAR }?.first
        val cover = avoid?.let { threat ->
            blue.filterNot { it == b }.mapNotNull { mate -> matrix[mate to threat]?.let { mate to it } }
                .maxByOrNull { it.second }?.takeIf { it.second >= DraftPlan.CLEAR }?.first
        }
        val outlook = when {
            duels.size != 3 -> FinalMatchupOutlook.NEUTRAL
            duels.count { it.second <= -DraftPlan.CLEAR } >= 2 ||
                avoid != null && target == null -> FinalMatchupOutlook.NEEDS_HELP
            duels.count { it.second >= DraftPlan.CLEAR } >= 2 &&
                avoid == null -> FinalMatchupOutlook.FAVORED
            else -> FinalMatchupOutlook.NEUTRAL
        }
        FinalGameRow(b, BrawlerCatalog.info(b)?.role, b == own, target, avoid, cover, outlook)
    }
    return FinalGamePlan(rows, eval?.bluePercent)
}
