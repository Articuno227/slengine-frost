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
        fun id(key: String) = ids[BrawlerCatalog.canonicalKey(key)]
        val team = d.bluePicks.mapNotNull(::id).toMutableList()
        val enemy = d.redPicks.mapNotNull(::id)
        val used = (team + enemy + d.bans.mapNotNull(::id)).toMutableSet()
        val width = keys.size
        val out = mutableListOf<String>()
        repeat(if (d.isDoublePickTurn) 2 else 1) {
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

        fun init(context: Context) {
            table = runCatching { context.assets.open("ranked.bin").use { read(it) } }.getOrNull()
        }

        fun quick(d: DraftSnapshot, settings: SlengineSettings): List<String> {
            if (settings.model == "pro" || (d.isMyOwnPickTurn && !d.isDoublePickTurn)) return emptyList()
            if ((d.myBlueSlot == null || d.isMyOwnPickTurn) &&
                (settings.onlyPower11 || settings.mustHave || settings.onlyFavorites)) return emptyList()
            return table?.suggest(d, LocalDate.now(ZoneOffset.UTC)).orEmpty()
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
