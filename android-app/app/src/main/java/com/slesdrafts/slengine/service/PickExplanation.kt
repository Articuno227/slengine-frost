package com.slesdrafts.slengine.service

private val explanationWhitespace = Regex("\\s+")

/**
 * Use a positive reason attached to this exact recommendation by the existing evaluation.
 * Never manufacture a matchup/role claim from the score, borrow another candidate's reason,
 * or attribute a duo's explanation to only one member. The caller renders a duo as a single row.
 */
internal fun concisePickReason(reasons: List<String>): String =
    reasons.firstOrNull { it.isNotBlank() }
        ?.trim()?.replace(explanationWhitespace, " ").orEmpty()
