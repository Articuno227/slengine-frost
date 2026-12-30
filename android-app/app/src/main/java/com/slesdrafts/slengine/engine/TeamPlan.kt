package com.slesdrafts.slengine.engine

import com.slesdrafts.slengine.model.BrawlerCatalog
import com.slesdrafts.slengine.model.BrawlerRole
import com.slesdrafts.slengine.model.DraftPhase
import com.slesdrafts.slengine.model.DraftSnapshot
import com.slesdrafts.slengine.model.TeamColor

/** A draft-time composition observation, not a tactical instruction for the finished match. */
internal data class TeamPlanMember(val key: String, val brawlerRole: BrawlerRole?)

internal enum class RoleCoverage {
    /** There is at least one already locked blue brawler with this catalog role. */
    PRESENT,
    /** No known locked blue brawler has this role; unknown members may still have it. */
    NOT_IN_KNOWN_LINEUP,
    /** No known role for the candidate or no locked roster yet. */
    UNKNOWN
}

internal data class TeamPlanPick(
    val key: String,
    val role: AdviceRole,
    val blueSlot: Int?,
    val brawlerRole: BrawlerRole?,
    val roleCoverage: RoleCoverage
)

internal data class TeamPlanStep(
    val source: AdviceSource,
    val timing: AdviceTiming,
    val boardSignature: String,
    val slots: List<TeamPlanPick>,
    /** Attached server text, unmodified. It is not a reason assigned separately to each member of a duo. */
    val reasons: List<String>,
    val personalReason: PersonalPickReason? = null,
    /** Only set when the current classifier establishes a shared turn, but one assignment is missing. */
    val incompletePair: Boolean = false,
    /** Conditional on still being available after the unobserved remaining enemy picks. */
    val knownBoardOnly: Boolean = false
) {
    val provisional: Boolean get() = timing == AdviceTiming.NEXT || source != AdviceSource.SERVER
    val ownershipUnknown: Boolean get() = slots.any { it.role == AdviceRole.UNKNOWN }
    val hasCompositionEvidence: Boolean get() = reasons.any { it.isNotBlank() } ||
        slots.any { it.brawlerRole != null } || personalReason != null
}

internal data class TeamPlan(
    /** Confirmed roster only; an observed-next candidate is not a locked team member. */
    val locked: List<TeamPlanMember>,
    val current: TeamPlanStep?,
    val next: TeamPlanStep?
) {
    val unknownLockedRoles: Int get() = locked.count { it.brawlerRole == null }
}

/**
 * Derive a compact plan from the already verified advice and its current board. This does not
 * evaluate or change the ranking, fetch data, recommend lanes, infer synergy, or treat the
 * response's imagined nextPicks as actual forecast. The catalog only classifies known brawlers.
 *
 * The two steps are independent: a NEXT step is conditional on the observed transition used by
 * the classifier, not a promise that choosing the current recommendation leads to that board.
 */
internal fun DraftAdvice.teamPlan(board: DraftSnapshot): TeamPlan? {
    if (board.phase != DraftPhase.PICK || !board.fitsOrder || turn == AdviceTurn.NOT_PICK) return null
    val present = current?.takeIf {
        board.currentTurnTeam == TeamColor.BLUE && it.timing == AdviceTiming.CURRENT &&
            it.boardSignature == board.changeSignature
    }
    val later = next?.takeIf { it.timing == AdviceTiming.NEXT && it.boardSignature != board.changeSignature }
    val conditional = conditionalNext?.takeIf {
        later == null && board.currentTurnTeam == TeamColor.RED &&
            it.boardSignature == board.changeSignature && it.turn == board.upcomingTeammateTurn() &&
            it.slots.isNotEmpty()
    }
    if (present == null && later == null && conditional == null) return null

    val locked = board.bluePicks.map { BrawlerCatalog.canonicalKey(it) }.map {
        TeamPlanMember(it, BrawlerCatalog.info(it)?.role)
    }
    val roles = locked.mapNotNull { it.brawlerRole }.toSet()
    fun pick(slot: AdviceSlot): TeamPlanPick {
        val catalogRole = BrawlerCatalog.info(slot.key)?.role
        val coverage = when {
            catalogRole == null || roles.isEmpty() -> RoleCoverage.UNKNOWN
            catalogRole in roles -> RoleCoverage.PRESENT
            else -> RoleCoverage.NOT_IN_KNOWN_LINEUP
        }
        return TeamPlanPick(slot.key, slot.role, slot.blueSlot, catalogRole, coverage)
    }

    fun step(group: AdviceGroup, currentStep: Boolean): TeamPlanStep {
        // The preference is an alternate confirmed single own pick only. Never show the server
        // top candidate's reasons beside the alternate, nor change the independently observed NEXT.
        val personal = personalOwn?.takeIf {
            currentStep && turn == AdviceTurn.OWN && group.source == AdviceSource.SERVER &&
                group.slots.size == 1 && group.own != null
        }
        val slots = if (personal != null)
            listOf(group.own!!.copy(key = BrawlerCatalog.canonicalKey(personal.ranked.recommendation.key)))
        else group.slots
        val reasons = if (group.source != AdviceSource.SERVER) emptyList()
        else (personal?.ranked?.recommendation ?: group.rankedChoice)?.reasons.orEmpty()
        return TeamPlanStep(group.source, group.timing, group.boardSignature, slots.map(::pick), reasons,
            personal?.reason, currentStep && turn == AdviceTurn.BOTH &&
                (group.own == null || group.teammates.isEmpty()))
    }

    val nextStep = later?.let { step(it, false) } ?: conditional?.let {
        TeamPlanStep(AdviceSource.LOCAL, AdviceTiming.NEXT, it.boardSignature, it.slots.map(::pick),
            emptyList(), knownBoardOnly = true)
    }
    return TeamPlan(locked, present?.let { step(it, true) }, nextStep)
}
