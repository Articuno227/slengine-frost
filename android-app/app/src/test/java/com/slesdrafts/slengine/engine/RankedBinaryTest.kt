package com.slesdrafts.slengine.engine

import com.slesdrafts.slengine.model.DraftPhase
import com.slesdrafts.slengine.model.DraftSnapshot
import com.slesdrafts.slengine.model.TeamColor
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.time.LocalDate

class RankedBinaryTest {
    private val keys = listOf("RICO", "COLT", "MAX", "SHELLY", "BELLE", "GUS")
    private val maps = listOf("GEMFORT", "DUELINGBEETLES")
    private val n = keys.size
    private val side = maps.size * n * n
    private val base = ShortArray(maps.size * n) { i -> (i * 130 - 900).toShort() }.also { it[4] = Short.MIN_VALUE }
    private val pairs = ShortArray(2 * side).also { a ->
        for (m in maps.indices) for (r in 0 until n) for (c in 0 until n) {
            val k = (m * n + r) * n + c
            a[k] = (m * 5 + (r + c) * 12 - 66).toShort()
            a[side + k] = ((r - c) * (m + 9)).toShort()
        }
    }

    private fun payload(format: Int): ByteArray = ByteArrayOutputStream().also { bytes ->
        DataOutputStream(bytes).use { f ->
            base.forEach { f.writeShort(it.toInt()) }
            if (format == RankedBinary.DCQ1) pairs.forEach { f.writeShort(it.toInt()) }
            else {
                for (m in maps.indices) for (r in 0 until n) for (c in r until n)
                    f.writeShort(pairs[(m * n + r) * n + c].toInt())
                for (m in maps.indices) for (r in 0 until n) for (c in r+1 until n)
                    f.writeShort(pairs[side + (m * n + r) * n + c].toInt())
            }
        }
    }.toByteArray()

    private fun table(format: Int): RankedTable {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { f ->
            f.writeInt(format)
            listOf("2026-12-17", "2027-01-09", keys.joinToString(","), maps.joinToString(",")).forEach(f::writeUTF)
            f.write(payload(format))
        }
        return RankedTable.read(bytes.toByteArray().inputStream())
    }

    @Test fun bitExactDenseReconstruction() {
        for (format in listOf(RankedBinary.DCQ1, RankedBinary.DCQ2)) {
            val scores = RankedBinary.read(DataInputStream(payload(format).inputStream()), format, maps.size, n)
            assertArrayEquals(base, scores.base)
            assertArrayEquals(pairs, scores.pairs)
        }
        assertEquals(2 * side, payload(RankedBinary.DCQ1).size - payload(RankedBinary.DCQ2).size)
    }

    @Test fun adviceDoesNotChangeAcrossFormats() {
        val dense = table(RankedBinary.DCQ1)
        val compact = table(RankedBinary.DCQ2)
        val day = LocalDate.parse("2026-12-29")
        var tested = 0
        for (map in maps) for (first in TeamColor.entries) for (slot in 0..2) for (state in 0..5) {
            val start = DraftSnapshot(map, map, "GEMGRAB", DraftPhase.PICK, first,
                emptyList(), emptyList(), listOf("BELLE"), myBlueSlot = slot)
            val order = start.pickOrder.take(state)
            val blueCount = order.count { it == TeamColor.BLUE }
            val redCount = state - blueCount
            val d = start.copy(bluePicks = listOf("SHELLY", "RICO", "COLT").take(blueCount),
                redPicks = listOf("MAX", "GUS", "BELLE").take(redCount),
                bans = emptyList())
            assertTrue(d.fitsOrder)
            assertEquals(dense.suggest(d, day), compact.suggest(d, day))
            for (pool in listOf(ConditionalOwnPool.Unrestricted, ConditionalOwnPool.Unavailable,
                   ConditionalOwnPool.Eligible(setOf("MAX", "RICO")))) {
                assertEquals(dense.suggestNextAllied(d, day, pool), compact.suggestNextAllied(d, day, pool))
            }
            tested++
        }
        assertEquals(72, tested)
    }

    @Test fun rejectsMalformedCompactPayload() {
        val bytes = payload(RankedBinary.DCQ2)
        fun read(raw: ByteArray) = RankedBinary.read(DataInputStream(raw.inputStream()), RankedBinary.DCQ2, maps.size, n)
        assertTrue(runCatching { read(bytes.copyOf(bytes.size - 1)) }.isFailure)
        assertTrue(runCatching { read(bytes + byteArrayOf(0)) }.isFailure)
        val enemyMin = bytes.clone()
        val firstEnemy = base.size * 2 + maps.size * n * (n + 1)
        enemyMin[firstEnemy] = 0x80.toByte()
        enemyMin[firstEnemy + 1] = 0
        assertTrue(runCatching { read(enemyMin) }.isFailure)
    }
}
