package com.slesdrafts.slengine.service

import com.slesdrafts.slengine.model.*

/** One action, or one duo. Never show an opponent recommendation as a team pick. */
internal data class TeamTip(val keys: List<String>, val label: String, val preview: Boolean) {
    val names get() = keys.joinToString(" + ") { BrawlerCatalog.displayName(it) }
}

internal fun teamTip(s: OverlayHudState): TeamTip? {
    val now = s.snapshot ?: return null
    if (!s.isLiveActive || s.readingMap || s.notice?.blocking == true ||
        now.phase != DraftPhase.PICK || !now.fitsOrder) return null
    val forecast = s.teamForecast?.takeIf { it.before == now.changeSignature }
    val quick = s.quickTeam?.takeIf { it.before == now.changeSignature }
    if (forecast == null && quick != null && (s.evaluation == null || quick.board.totalPicks > now.totalPicks)) {
        val next = quick.board.totalPicks > now.totalPicks
        return TeamTip(quick.keys, if (next) "NEXT · LOCAL" else "TEAM · LOCAL", true)
    }
    val board = forecast?.after ?: now
    if (board.currentTurnTeam != TeamColor.BLUE || board.phase != DraftPhase.PICK) return null
    val evaluation = (forecast?.result ?: s.evaluation)?.takeIf {
        it.mapKey == board.mapKey && it.activeTeam == TeamColor.BLUE
    } ?: return null
    val best = evaluation.without(board).picks.firstOrNull() ?: return null
    val pair = best.partnerKey?.takeIf { board.isDoublePickTurn && it.isNotBlank() }
    val mine = board.myBlueSlot != null && board.isMyOwnPickTurn
    // Keep the normal personal card and its build when only the owner is choosing.
    if (mine && pair == null && forecast == null) return null
    val label = when {
        board.myBlueSlot == null -> "TEAM"
        mine && pair != null -> "YOU + MATE"
        mine -> "YOU"
        pair != null -> "TEAM"
        else -> "SUGGEST"
    }
    return TeamTip(listOfNotNull(best.key, pair).map(BrawlerCatalog::canonicalKey).distinct(),
        if (forecast == null) label else "NEXT · $label", forecast != null)
}
