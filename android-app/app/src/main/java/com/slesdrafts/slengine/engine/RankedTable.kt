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

    /** Quick, provisional suggestion only. Never used for displayed odds or grading. */
    fun suggest(d: DraftSnapshot, today: LocalDate): List<String> {
        if (today < first || today >= expiry || d.phase != DraftPhase.PICK ||
            !d.fitsOrder || d.currentTurnTeam != TeamColor.BLUE) return emptyList()
        val map = maps.indexOf(d.mapKey)
        if (map < 0) return emptyList()
        return suggestKnown(d, map, if (d.isDoublePickTurn) 2 else 1, d.bans)
    }

    /** A conditional next teammate hint is scored on the actually known board only. It
     * remains a local candidate, never a confirmed evaluation of the unknown enemy picks. */
    fun suggestNextTeammate(d: DraftSnapshot, today: LocalDate): ConditionalNextAdvice? {
        val turn = d.upcomingTeammateTurn() ?: return null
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
        val picks = suggestKnown(d, map, turn.blueSlots.size, exclusions)
        if (picks.size != turn.blueSlots.size) return unavailable(NextLocalUnavailable.INSUFFICIENT)
        val slots = picks.map { key ->
            AdviceSlot(key, AdviceRole.TEAMMATE, turn.blueSlots.singleOrNull())
        }
        return ConditionalNextAdvice(d.changeSignature, turn, slots)
    }

    private fun suggestKnown(d: DraftSnapshot, map: Int, count: Int, exclusions: List<String>): List<String> {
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
                if (k in used || base[index] == Short.MIN_VALUE) continue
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

    companion object {
        @Volatile private var table: RankedTable? = null
        private data class NextMemo(
            val table: RankedTable?, val signature: String, val hover: String?,
            val blueBans: List<String>, val redBans: List<String>, val model: String, val day: LocalDate,
            val result: ConditionalNextAdvice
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
        fun nextTeammate(d: DraftSnapshot, settings: SlengineSettings): ConditionalNextAdvice? =
            nextTeammateUsing(d, settings, table, LocalDate.now(ZoneOffset.UTC))

        @Synchronized
        internal fun nextTeammateUsing(d: DraftSnapshot, settings: SlengineSettings, currentTable: RankedTable?,
                                      day: LocalDate): ConditionalNextAdvice? {
            val turn = d.upcomingTeammateTurn() ?: return null
            val signature = d.changeSignature
            val hover = d.hoveringRed?.let(BrawlerCatalog::canonicalKey)
            nextMemo?.let {
                if (it.table === currentTable && it.signature == signature && it.hover == hover &&
                    it.blueBans == d.blueBans && it.redBans == d.redBans && it.model == settings.model && it.day == day)
                    return it.result
            }
            val result = if (settings.model == "pro")
                ConditionalNextAdvice(signature, turn, unavailable = NextLocalUnavailable.UNSUPPORTED_MODEL)
            else currentTable?.suggestNextTeammate(d, day)
                ?: ConditionalNextAdvice(signature, turn, unavailable = NextLocalUnavailable.NO_DATA)
            nextMemo = NextMemo(currentTable, signature, hover, d.blueBans, d.redBans, settings.model, day, result)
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
