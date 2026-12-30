package com.slesdrafts.slengine.engine

import android.content.Context
import com.slesdrafts.slengine.model.*
import java.io.DataInputStream
import java.io.InputStream
import java.time.LocalDate
import java.time.ZoneOffset

/** Map scores and residuals from complete, post-patch Ranked sets. No player identifiers. */
internal class RankedTable private constructor(
    private val first: LocalDate, private val expiry: LocalDate,
    private val keys: List<String>, private val maps: List<String>,
    private val base: ShortArray, private val pairs: ShortArray
) {
    private val ids = keys.withIndex().associate { it.value to it.index }

    internal val lineups = RankedLineups(first, expiry, keys, maps, base, pairs)

    /** Quick, provisional suggestion only. Never used for displayed odds or grading. */
    fun suggest(d: DraftSnapshot, today: LocalDate): List<String> {
        if (today < first || today >= expiry || d.phase != DraftPhase.PICK ||
            !d.fitsOrder || d.currentTurnTeam != TeamColor.BLUE) return emptyList()
        val map = maps.indexOf(d.mapKey)
        if (map < 0) return emptyList()
        return suggestKnown(d, map, if (d.isDoublePickTurn) 2 else 1, d.bans)
    }

    /** A conditional next allied hint is scored on the actually known board only. It
     * remains a local candidate, never a confirmed evaluation of the unknown enemy picks. */
    fun suggestNextAllied(d: DraftSnapshot, today: LocalDate,
                          ownPool: ConditionalOwnPool = ConditionalOwnPool.Unrestricted): ConditionalNextAdvice? {
        val turn = d.upcomingAlliedTurn() ?: return null
        fun unavailable(reason: NextLocalUnavailable) =
            ConditionalNextAdvice(d.changeSignature, turn, unavailable = reason)
        if (today >= expiry) return unavailable(NextLocalUnavailable.EXPIRED)
        if (today < first) return unavailable(NextLocalUnavailable.NO_DATA)
        val map = maps.indexOf(d.mapKey)
        if (map < 0) return unavailable(NextLocalUnavailable.NO_MAP)
        val locked = (d.bluePicks + d.redPicks).map(BrawlerCatalog::canonicalKey)
        // A partial or unknown locked roster cannot support an honest known-board calculation.
        if (locked.distinct().size != locked.size || locked.any { key ->
                val id = ids[key]
                id == null || base[map * keys.size + id] == Short.MIN_VALUE
            }) return unavailable(NextLocalUnavailable.INSUFFICIENT)
        // Even an unconfirmed enemy hover is not a good candidate to encourage while
        // that opponent may lock it. No hypothetical enemy is added to the scoring board.
        val exclusions = d.bans + d.blueBans + d.redBans + listOfNotNull(d.hoveringRed)
        val knownBans = (d.bans + d.blueBans + d.redBans).map(BrawlerCatalog::canonicalKey).toSet()
        if (locked.any { it in knownBans })
            return unavailable(NextLocalUnavailable.INSUFFICIENT)
        val ownSlot = turn.ownSlot
        if (ownSlot == null) {
            // Existing teammate-only behavior stays unchanged and ignores the owner's pool.
            val picks = suggestKnown(d, map, turn.blueSlots.size, exclusions)
            if (picks.size != turn.blueSlots.size) return unavailable(NextLocalUnavailable.INSUFFICIENT)
            return ConditionalNextAdvice(d.changeSignature, turn, picks.map {
                AdviceSlot(it, AdviceRole.TEAMMATE, turn.blueSlots.singleOrNull())
            })
        }
        if (ownPool == ConditionalOwnPool.Unavailable) return unavailable(NextLocalUnavailable.OWN_POOL_UNKNOWN)
        if (ownPool is ConditionalOwnPool.Eligible && ownPool.keys.isEmpty())
            return unavailable(NextLocalUnavailable.NO_ELIGIBLE_OWN)
        if (turn.blueSlots.size == 1) {
            val key = suggestKnown(d, map, 1, exclusions, ownPool).singleOrNull()
                ?: return unavailable(NextLocalUnavailable.NO_ELIGIBLE_OWN)
            return ConditionalNextAdvice(d.changeSignature, turn, listOf(AdviceSlot(key, AdviceRole.OWN, ownSlot)))
        }
        // A mixed double pick must be a legal pair, not two independent best picks.
        // Score all eligible own/mate combinations once per memoized known board.
        val pair = suggestMixed(d, map, exclusions, ownPool)
            ?: return unavailable(NextLocalUnavailable.NO_ELIGIBLE_OWN)
        return ConditionalNextAdvice(d.changeSignature, turn, listOf(
            AdviceSlot(pair.first, AdviceRole.OWN, ownSlot),
            AdviceSlot(pair.second, AdviceRole.TEAMMATE, turn.teammateSlots.single())
        ))
    }

    private fun suggestKnown(d: DraftSnapshot, map: Int, count: Int, exclusions: List<String>,
                             ownPool: ConditionalOwnPool = ConditionalOwnPool.Unrestricted): List<String> {
        fun id(key: String) = ids[BrawlerCatalog.canonicalKey(key)]
        val team = d.bluePicks.mapNotNull(::id).toMutableList()
        val enemy = d.redPicks.mapNotNull(::id)
        val used = (team + enemy + exclusions.mapNotNull(::id)).toMutableSet()
        val width = keys.size
        val out = mutableListOf<String>()
        repeat(count) {
            var best = -1
            var score = Double.NEGATIVE_INFINITY
            val hasThrower = team.any { BrawlerCatalog.info(keys[it])?.role == BrawlerRole.THROWER }
            for (k in keys.indices) {
                val index = map * width + k
                if (k in used || base[index] == Short.MIN_VALUE || !ownPool.permits(keys[k])) continue
                if (hasThrower && BrawlerCatalog.info(keys[k])?.role == BrawlerRole.THROWER) continue
                val start = index * width
                var value = base[index].toDouble()
                for (a in team) value += pairs[start + a] / 2.0
                for (b in enemy) value += pairs[base.size * width + start + b] / 3.0
                if (value > score) { best = k; score = value }
            }
            if (best < 0) return emptyList()
            out.add(keys[best])
            team.add(best)
            used.add(best)
        }
        return out
    }

    private fun suggestMixed(d: DraftSnapshot, map: Int, exclusions: List<String>,
                             ownPool: ConditionalOwnPool): Pair<String, String>? {
        fun id(key: String) = ids[BrawlerCatalog.canonicalKey(key)]
        val team = d.bluePicks.mapNotNull(::id)
        val enemy = d.redPicks.mapNotNull(::id)
        val used = (team + enemy + exclusions.mapNotNull(::id)).toSet()
        val width = keys.size
        val thrower = BooleanArray(width) { BrawlerCatalog.info(keys[it])?.role == BrawlerRole.THROWER }
        val hasThrower = team.any { thrower[it] }
        val scores = DoubleArray(width) { Double.NEGATIVE_INFINITY }
        for (k in keys.indices) {
            val index = map * width + k
            if (k in used || base[index] == Short.MIN_VALUE || hasThrower && thrower[k]) continue
            val start = index * width
            var value = base[index].toDouble()
            for (a in team) value += pairs[start + a] / 2.0
            for (b in enemy) value += pairs[base.size * width + start + b] / 3.0
            scores[k] = value
        }
        var bestOwn = -1
        var bestMate = -1
        var bestScore = Double.NEGATIVE_INFINITY
        for (own in keys.indices) {
            if (!scores[own].isFinite() || !ownPool.permits(keys[own])) continue
            for (mate in keys.indices) {
                if (mate == own || !scores[mate].isFinite() || thrower[own] && thrower[mate]) continue
                // Both picks are only provisional; the local pair residual is a heuristic,
                // never a displayed chance and never applied to an unobserved enemy.
                val ally = (pairs[(map * width + own) * width + mate] +
                    pairs[(map * width + mate) * width + own]) / 4.0
                val value = scores[own] + scores[mate] + ally
                if (value > bestScore) { bestScore = value; bestOwn = own; bestMate = mate }
            }
        }
        return if (bestOwn < 0) null else keys[bestOwn] to keys[bestMate]
    }

    companion object {
        @Volatile private var table: RankedTable? = null
        internal val active: RankedTable? get() = table

        private data class NextMemo(
            val table: RankedTable?, val signature: String, val hover: String?,
            val blueBans: List<String>, val redBans: List<String>, val model: String, val day: LocalDate,
            val ownPool: ConditionalOwnPool, val result: ConditionalNextAdvice
        )
        @Volatile private var nextMemo: NextMemo? = null

        fun init(context: Context) {
            table = runCatching { context.assets.open("ranked.bin").use { read(it) } }.getOrNull()
        }

        fun quick(d: DraftSnapshot, settings: SlengineSettings): List<String> {
            if (settings.model == "pro" || (d.isMyOwnPickTurn && !d.isDoublePickTurn)) return emptyList()
            if ((d.myBlueSlot == null || d.isMyOwnPickTurn) &&
                (settings.onlyPower11 || settings.mustHave || settings.onlyFavorites)) return emptyList()
            return table?.suggest(d, LocalDate.now(ZoneOffset.UTC)).orEmpty()
        }

        /** Memoize one real source board, so continuous capture/diagnostic updates do not
         * repeatedly score all brawlers. Include hover, explicit bans, date and table generation. */
        fun nextAllied(d: DraftSnapshot, settings: SlengineSettings, ownPool: ConditionalOwnPool): ConditionalNextAdvice? =
            nextAlliedUsing(d, settings, table, LocalDate.now(ZoneOffset.UTC), ownPool)

        @Synchronized
        internal fun nextAlliedUsing(d: DraftSnapshot, settings: SlengineSettings, currentTable: RankedTable?,
                                     day: LocalDate, ownerEligibility: ConditionalOwnPool = ConditionalOwnPool.Unrestricted): ConditionalNextAdvice? {
            val turn = d.upcomingAlliedTurn() ?: return null
            val ownPool = if (turn.ownSlot == null) ConditionalOwnPool.Unrestricted else ownerEligibility
            val signature = d.changeSignature
            val hover = d.hoveringRed?.let(BrawlerCatalog::canonicalKey)
            nextMemo?.let {
                if (it.table === currentTable && it.signature == signature && it.hover == hover &&
                    it.blueBans == d.blueBans && it.redBans == d.redBans && it.model == settings.model && it.day == day &&
                    it.ownPool == ownPool)
                    return it.result
            }
            val result = if (settings.model == "pro")
                ConditionalNextAdvice(signature, turn, unavailable = NextLocalUnavailable.UNSUPPORTED_MODEL)
            else currentTable?.suggestNextAllied(d, day, ownPool)
                ?: ConditionalNextAdvice(signature, turn, unavailable = NextLocalUnavailable.NO_DATA)
            nextMemo = NextMemo(currentTable, signature, hover, d.blueBans, d.redBans, settings.model, day, ownPool, result)
            return result
        }

        fun read(stream: InputStream): RankedTable = DataInputStream(stream.buffered()).use { input ->
            require(input.readInt() == 0x44435131)
            val start = LocalDate.parse(input.readUTF())
            val end = LocalDate.parse(input.readUTF())
            val keys = input.readUTF().split(',')
            val maps = input.readUTF().split(',')
            require(start < end && keys.size in 1..200 && maps.size in 1..128)
            require(keys.distinct().size == keys.size && keys.all { BrawlerCatalog.info(it) != null })
            require(maps.distinct().size == maps.size)
            val count = keys.size * maps.size
            val base = ShortArray(count) { input.readShort() }
            val pairs = ShortArray(2 * count * keys.size) { input.readShort() }
            require(input.read() == -1)
            RankedTable(start, end, keys, maps, base, pairs)
        }
    }
}
