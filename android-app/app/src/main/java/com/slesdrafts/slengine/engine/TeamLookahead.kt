package com.slesdrafts.slengine.engine

import com.slesdrafts.slengine.model.*

/** A forecast is kept separate from the real evaluation: no grades, history or win rates use it. */
data class QuickTeam(val before: String, val board: DraftSnapshot, val keys: List<String>)

data class TeamForecast(val before: String, val after: DraftSnapshot, val result: SlengineEvaluation)

/** Only the next legal board can be prepared. Ignore a stale slot, reordered picks and missed frames. */
internal fun DraftSnapshot.leadsToTeam(next: DraftSnapshot): Boolean {
    if (phase != DraftPhase.PICK || next.phase != DraftPhase.PICK ||
        !fitsOrder || !next.fitsOrder || next.currentTurnTeam != TeamColor.BLUE ||
        next.totalPicks != totalPicks + 1 || next.mapKey != mapKey || firstPick != next.firstPick ||
        myBlueSlot != next.myBlueSlot || bans.toSet() != next.bans.toSet()) return false
    val added = when (currentTurnTeam) {
        TeamColor.BLUE -> if (redPicks == next.redPicks && next.bluePicks.dropLast(1) == bluePicks) next.bluePicks.last() else return false
        TeamColor.RED -> if (bluePicks == next.bluePicks && next.redPicks.dropLast(1) == redPicks) next.redPicks.last() else return false
        null -> return false
    }
    return added.isNotBlank() && (bluePicks + redPicks + bans).none {
        BrawlerCatalog.canonicalKey(it) == BrawlerCatalog.canonicalKey(added)
    }
}

/** Main-thread cache. Results for other hovers may be reused, never displayed as the current choice. */
internal class TeamLookahead {
    private var source = ""
    private var target: EvaluationKey? = null
    private val ready = LinkedHashMap<EvaluationKey, TeamForecast>()

    fun reset() {
        source = ""
        target = null
        ready.clear()
    }

    fun aim(before: String, key: EvaluationKey?): TeamForecast? {
        if (before != source) { reset(); source = before }
        target = key
        return key?.let { ready[it] }
    }

    fun complete(key: EvaluationKey, forecast: TeamForecast): Boolean {
        if (source != forecast.before || key.board != forecast.after.changeSignature ||
            forecast.result.mapKey != forecast.after.mapKey || forecast.result.activeTeam != TeamColor.BLUE ||
            forecast.result.picks.isEmpty()) return false
        ready[key] = forecast
        if (ready.size > 8) ready.remove(ready.keys.first())
        return key == target
    }

    fun confirmed(before: String?, key: EvaluationKey): SlengineEvaluation? =
        if (before == source) ready[key]?.result else null
}
