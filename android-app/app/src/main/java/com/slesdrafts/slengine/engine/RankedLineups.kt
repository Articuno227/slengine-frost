package com.slesdrafts.slengine.engine

import com.slesdrafts.slengine.model.BrawlerCatalog
import com.slesdrafts.slengine.model.BrawlerInfo
import com.slesdrafts.slengine.model.BrawlerRole
import java.time.LocalDate

/** A proposed position, never a new lock. Two interchangeable teammates have no physical assignment. */
internal data class LocalPlanSlot(
    val role: AdviceRole,
    val blueSlot: Int?,
    val primary: BrawlerInfo,
    /** Replace this primary only, holding the rest of the proposed lineup fixed. */
    val alternatives: List<BrawlerInfo>
)

internal data class PlanPosition(val role: AdviceRole, val blueSlot: Int?, val fixedKey: String? = null)

/** Canonical board facts only. No frame, profile, player identifiers or server scores in the cache. */
internal data class LineupRequest(
    val map: String,
    val blue: List<String>,
    val red: List<String>,
    val excluded: Set<String>,
    val positions: List<PlanPosition>,
    val owner: ConditionalOwnPool
)

/** One instance per decoded table. Shares its read-only arrays, never reads an asset or a service. */
internal class RankedLineups(
    private val first: LocalDate, private val expiry: LocalDate,
    keys: List<String>, private val maps: List<String>,
    private val base: ShortArray, private val pairs: ShortArray
) {
    private val catalog = keys.map { requireNotNull(BrawlerCatalog.info(it)) }
    private val width = catalog.size
    private val ids = catalog.indices.associateBy { catalog[it].key }
    private val roles = IntArray(width) { 1 shl catalog[it].role.ordinal }
    private val thrower = 1 shl BrawlerRole.THROWER.ordinal
    private var last: LineupRequest? = null
    private var result: List<LocalPlanSlot>? = null

    @Synchronized
    fun plan(request: LineupRequest, today: LocalDate): List<LocalPlanSlot>? {
        // Gate even a memo hit. A UTC day change within the same valid window changes no scores.
        if (today < first || today >= expiry || ids.size != width) return null
        if (last == request) return result
        val map = maps.indexOf(request.map)
        val size = request.positions.size
        val slots = if (map < 0 || size !in 1..3 || size + request.blue.size > 3) null
            else Search(request, map * width).solve()
        last = request
        result = slots
        return slots
    }

    private inner class Search(val request: LineupRequest, val start: Int) {
        val size = request.positions.size
        val available = BooleanArray(width)
        val allowed = BooleanArray(width)
        val scores = IntArray(width)
        var lockedRoles = 0

        // All values are integer twelfths of a table unit. Match RankedTable.suggestMixed:
        // one half per locked ally, one third per confirmed enemy, and one quarter of
        // each direction for a provisional pair. Count each unordered pair exactly once.
        fun pair(a: Int, b: Int) = 3 * (pairs[(start + a) * width + b] + pairs[(start + b) * width + a])

        fun solve(): List<LocalPlanSlot>? {
            val taken = BooleanArray(width)
            fun locks(keys: List<String>): IntArray? {
                val indices = IntArray(keys.size)
                for ((i, key) in keys.withIndex()) {
                    val id = ids[key] ?: return null
                    if (taken[id] || key in request.excluded || base[start + id] == Short.MIN_VALUE) return null
                    taken[id] = true
                    indices[i] = id
                }
                return indices
            }
            val blue = locks(request.blue) ?: return null
            val red = locks(request.red) ?: return null
            for (a in blue) lockedRoles = lockedRoles or roles[a]
            for (k in catalog.indices) {
                val key = catalog[k].key
                val value = base[start + k].toInt()
                if (taken[k] || key in request.excluded || value == Short.MIN_VALUE.toInt() ||
                    lockedRoles and roles[k] and thrower != 0) continue
                available[k] = true
                allowed[k] = request.owner.permits(key)
                val row = (start + k) * width
                var score = 12 * value
                for (a in blue) score += 6 * pairs[row + a]
                for (b in red) score += 4 * pairs[base.size * width + row + b]
                scores[k] = score
            }

            val chosen = if (request.positions.any { it.fixedKey != null }) fixed() else best()
            if (chosen == null) return null
            for (k in chosen) available[k] = false
            val alternatives = replacements(chosen)
            return request.positions.mapIndexed { i, position ->
                LocalPlanSlot(position.role, position.blueSlot, catalog[chosen[i]], alternatives[i])
            }
        }

        /** Already displayed primaries retain their exact order. Never complete a partial server row. */
        fun fixed(): IntArray? {
            val picks = IntArray(size)
            var mask = lockedRoles
            for ((i, p) in request.positions.withIndex()) {
                val k = ids[p.fixedKey] ?: return null
                if (!available[k] || p.role == AdviceRole.OWN && !allowed[k] ||
                    mask and roles[k] and thrower != 0) return null
                picks[i] = k
                available[k] = false
                mask = mask or roles[k]
            }
            return picks
        }

        /** Exact search, including low solo scores with strong interactions. No top-K truncation. */
        fun best(): IntArray? {
            val pool = catalog.indices.filter { available[it] }.sortedByDescending { scores[it] }.toIntArray()
            if (pool.size < size || pool.none { allowed[it] }) return null
            val upper = IntArray(width)
            if (size == 3) {
                // In sorted order each remaining edge is bounded by its earlier endpoint's maximum.
                for (i in pool.indices) for (j in i + 1 until pool.size) {
                    val k = pool[i]
                    upper[k] = maxOf(upper[k], pair(k, pool[j]))
                }
            }
            val reserves = Reserves(pool)
            val chosen = IntArray(size)
            var filled = -1
            var bestScore = Int.MIN_VALUE
            var coverage = 0
            fun consider(score: Int, mask: Int, a: Int, b: Int = -1, c: Int = -1) {
                if (filled == reserves.limit && score < bestScore) return
                val capacity = reserves.capacity(a, b, c)
                if (capacity < filled || capacity == filled && score < bestScore) return
                val diversity = Integer.bitCount(mask)
                if (capacity == filled && score == bestScore && diversity <= coverage) return
                filled = capacity
                bestScore = score
                coverage = diversity
                chosen[0] = a
                if (size >= 2) chosen[1] = b
                if (size == 3) chosen[2] = c
            }
            for (i in pool.indices) {
                val a = pool[i]
                val mask = lockedRoles or roles[a]
                if (size == 1) {
                    if (allowed[a]) consider(scores[a], mask, a)
                    continue
                }
                for (j in i + 1 until pool.size) {
                    val b = pool[j]
                    if (mask and roles[b] and thrower != 0) continue
                    val both = mask or roles[b]
                    val eligible = allowed[a] || allowed[b]
                    val score = scores[a] + scores[b] + pair(a, b)
                    if (size == 2) {
                        if (eligible) consider(score, both, a, b)
                        continue
                    }
                    val ceiling = score + upper[a] + upper[b]
                    for (k in j + 1 until pool.size) {
                        val c = pool[k]
                        if (filled == reserves.limit && ceiling + scores[c] < bestScore) break
                        if (!eligible && !allowed[c] || both and roles[c] and thrower != 0) continue
                        consider(score + scores[c] + pair(a, c) + pair(b, c), both or roles[c], a, b, c)
                    }
                }
            }
            if (bestScore == Int.MIN_VALUE) return null
            val own = request.positions.indexOfFirst { it.role == AdviceRole.OWN }
            if (own >= 0) {
                val eligible = reserves.ownerIndex(chosen)
                val candidate = chosen[eligible]
                // Move the owner without reversing the two interchangeable teammates.
                for (i in eligible downTo own + 1) chosen[i] = chosen[i - 1]
                for (i in eligible until own) chosen[i] = chosen[i + 1]
                chosen[own] = candidate
            }
            return chosen
        }

        /**
         * Maximize the number of legal substitutes before comparing primary scores. In
         * particular, don't consume the owner's last two favorites as interchangeable mates.
         * This is a capacity check, not a separate matching search for every triple.
         */
        private inner class Reserves(pool: IntArray) {
            private val anonymous = request.positions.first().role == AdviceRole.UNKNOWN
            private val eligible = pool.count { allowed[it] }
            private val ordinary = pool.count { roles[it] != thrower }
            private val eligibleOrdinary = pool.count { allowed[it] && roles[it] != thrower }
            val limit = minOf(pool.size - size, 2 * size, if (anonymous) 2 * size else 2 * (size - 1) + eligible - 1)

            fun capacity(a: Int, b: Int, c: Int): Int {
                if (size == 1 || ordinary >= 3 * size && eligibleOrdinary >= size + 2) return limit
                var used = if (allowed[a]) 1 else 0
                if (allowed[b]) used++
                if (c >= 0 && allowed[c]) used++
                val anyOwner = anonymous && used > 1
                val throwerSlot = when {
                    roles[a] == thrower -> a
                    roles[b] == thrower -> b
                    c >= 0 && roles[c] == thrower -> c
                    else -> -1
                }
                // With no thrower, only the owner's row can be constrained.
                val ownerChoices = if (anyOwner) 2 else minOf(2, eligible - used)
                if (throwerSlot < 0) return minOf(limit, 2 * (size - 1) + ownerChoices)
                // A spare thrower fits only the row with the original thrower. If the
                // owner can play both roles, compare both assignments before binding either.
                if (anyOwner) return minOf(limit, 2 + freeOrdinary)
                val ownsThrower = allowed[throwerSlot]
                val usedOrdinary = if (ownsThrower) used - 1 else used
                val asThrower = if (ownsThrower) withThrowerOwner(used) else -1
                val asOrdinary = if (usedOrdinary > 0) withOrdinaryOwner(usedOrdinary) else -1
                return maxOf(asThrower, asOrdinary)
            }

            private val freeOrdinary = ordinary - (size - 1)

            private fun withThrowerOwner(used: Int): Int {
                // The union of the rows' pools contains only ordinary spares and the
                // owner's remaining throwers. Never count an eligible ordinary spare twice.
                val union = freeOrdinary + eligible - eligibleOrdinary - 1
                return minOf(limit, minOf(union, 2 + freeOrdinary), 2 * (size - 1) + eligible - used)
            }

            private fun withOrdinaryOwner(usedOrdinary: Int): Int =
                minOf(limit, 2 + freeOrdinary, 2 * (size - 1) + eligibleOrdinary - usedOrdinary)

            fun ownerIndex(chosen: IntArray): Int {
                val first = chosen.indexOfFirst { allowed[it] }
                val t = chosen.indexOfFirst { allowed[it] && roles[it] == thrower }
                if (t < 0) return first
                val other = chosen.indexOfFirst { allowed[it] && roles[it] != thrower }
                if (other < 0) return t
                val used = chosen.count { allowed[it] }
                val difference = withThrowerOwner(used) - withOrdinaryOwner(used - 1)
                return when {
                    difference > 0 -> t
                    difference < 0 -> other
                    else -> first
                }
            }
        }

        /**
         * Assign each spare to at most one position. Greedily taking two per row can leave the
         * owner with no choice. A base-3 digit per row counts 0..2 replacements (at most 27
         * states). Maximize filled places, then rows served, then total fit with retained members.
         */
        fun replacements(chosen: IntArray): List<List<BrawlerInfo>> {
            val weights = intArrayOf(1, 3, 9)
            val states = weights[size - 1] * 3
            val total = IntArray(states) { Int.MIN_VALUE }
            val trace = ByteArray(width * states)
            val merit = Array(size) { IntArray(width) { Int.MIN_VALUE } }
            total[0] = 0
            for (i in chosen.indices) {
                var mask = lockedRoles
                var otherEligible = false
                for (j in chosen.indices) if (i != j) {
                    mask = mask or roles[chosen[j]]
                    otherEligible = otherEligible || allowed[chosen[j]]
                }
                val role = request.positions[i].role
                // An anonymous ban trio must still contain at least one legal own option.
                val needsOwner = role == AdviceRole.OWN || role == AdviceRole.UNKNOWN && !otherEligible
                for (k in catalog.indices) {
                    if (!available[k] || needsOwner && !allowed[k] || mask and roles[k] and thrower != 0) continue
                    var score = scores[k]
                    for (j in chosen.indices) if (i != j) score += pair(k, chosen[j])
                    // At most six new roles across all replacements. Break exact score ties only.
                    merit[i][k] = 8 * score + if (mask and roles[k] == 0) 1 else 0
                }
            }
            for (k in catalog.indices) {
                if (!available[k]) continue
                // Descend so that the same candidate cannot be consumed twice.
                for (s in states - 2 downTo 0) {
                    if (total[s] == Int.MIN_VALUE) continue
                    for (i in chosen.indices) {
                        if (merit[i][k] == Int.MIN_VALUE || s / weights[i] % 3 == 2) continue
                        val next = s + weights[i]
                        val value = total[s] + merit[i][k]
                        if (value > total[next]) {
                            total[next] = value
                            trace[k * states + next] = (i + 1).toByte()
                        }
                    }
                }
            }
            fun priority(state: Int): Int {
                var value = 0
                for (i in chosen.indices) {
                    val count = state / weights[i] % 3
                    if (count > 0) value += 4 * count + 1
                }
                return value
            }
            var state = states - 1
            if (total[state] == Int.MIN_VALUE) {
                state = total.indices.filter { total[it] != Int.MIN_VALUE }
                    .maxWith(compareBy<Int> { priority(it) }.thenBy { total[it] })
            }
            val selected = List(size) { ArrayList<Int>(2) }
            for (k in width - 1 downTo 0) {
                val i = trace[k * states + state] - 1
                if (i < 0) continue
                selected[i].add(k)
                state -= weights[i]
            }
            return selected.mapIndexed { i, ids ->
                ids.sortedWith(compareByDescending<Int> { merit[i][it] }.thenBy { it }).map { catalog[it] }
            }
        }
    }
}
