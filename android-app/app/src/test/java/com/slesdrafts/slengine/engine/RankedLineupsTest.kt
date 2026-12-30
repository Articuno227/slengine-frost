package com.slesdrafts.slengine.engine

import com.slesdrafts.slengine.model.BrawlerCatalog
import com.slesdrafts.slengine.model.BrawlerRole
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.time.LocalDate
import kotlin.random.Random

internal val planDay: LocalDate = LocalDate.parse("2026-12-30")
internal val planKeys = listOf("RICO", "COLT", "MAX", "PIPER", "FRANK", "BO", "DYNAMIKE", "TICK",
    "LOU", "GUS", "CHUCK", "8BIT", "POCO", "SHELLY")

/** Use the real table reader with controlled, map-indexed base, ally and enemy cells. */
internal fun planTable(
    keys: List<String> = planKeys,
    maps: List<String> = listOf("GEMFORT"),
    base: (Int, Int) -> Int = { _, k -> 400 - k * 10 },
    pair: (enemy: Boolean, map: Int, a: Int, b: Int) -> Int = { _, _, _, _ -> 0 }
): RankedTable {
    val bytes = ByteArrayOutputStream()
    DataOutputStream(bytes).use { out ->
        out.writeInt(0x44435131)
        listOf("2026-12-17", "2027-01-09", keys.joinToString(","), maps.joinToString(",")).forEach(out::writeUTF)
        for (m in maps.indices) for (a in keys.indices) out.writeShort(base(m, a))
        for (field in 0..1) for (m in maps.indices) for (a in keys.indices) for (b in keys.indices)
            out.writeShort(pair(field == 1, m, a, b))
    }
    return RankedTable.read(bytes.toByteArray().inputStream())
}

class RankedLineupsTest {
    private val own = PlanPosition(AdviceRole.OWN, 2)
    private val mate = PlanPosition(AdviceRole.TEAMMATE, null)
    private val ban = LineupRequest("GEMFORT", emptyList(), emptyList(), emptySet(),
        listOf(own, mate, mate), ConditionalOwnPool.Unrestricted)

    @Test fun searchesPastSoloLeadersAndScoresTheOtherMapIndependently() {
        val data = planTable(maps = listOf("GEMFORT", "HIDEOUT")) { enemy, map, a, b ->
            if (!enemy && map == 1 && a in 3..5 && b in 3..5 && a != b) 250 else 0
        }.lineups
        fun team(map: String) = data.plan(ban.copy(map = map), planDay)!!.map { it.primary.key }
        assertEquals(listOf("RICO", "COLT", "MAX"), team("GEMFORT"))
        assertEquals(listOf("PIPER", "FRANK", "BO"), team("HIDEOUT"))
        val ties = planTable(base = { _, _ -> 0 }).lineups.plan(ban, planDay)!!
        assertEquals(3, ties.map { it.primary.role }.distinct().size)
    }

    @Test fun compareAgainstExhaustiveTriplesWithMixedSignsSparseCellsAndOwnerConstraints() {
        val rng = Random(227)
        val keys = planKeys
        val thrower = keys.map { BrawlerCatalog.info(it)!!.role == BrawlerRole.THROWER }
        val owner = setOf(1, 7, 11)
        val request = ban.copy(excluded = setOf(keys[4]), owner = ConditionalOwnPool.Eligible(owner.map { keys[it] }.toSet()))
        repeat(32) {
            val base = IntArray(keys.size) { rng.nextInt(-500, 501) }
            val ally = Array(keys.size) { IntArray(keys.size) { rng.nextInt(-600, 601) } }
            val data = planTable(base = { _, i -> if (i == 8) -32768 else base[i] }) { enemy, _, a, b ->
                if (enemy) 0 else ally[a][b]
            }
            fun score(a: Int, b: Int, c: Int): Int {
                fun edge(x: Int, y: Int) = ally[x][y] + ally[y][x]
                return 4 * (base[a] + base[b] + base[c]) + edge(a, b) + edge(b, c) + edge(a, c)
            }
            var optimum = Int.MIN_VALUE
            for (a in owner) for (b in keys.indices) for (c in b + 1 until keys.size) {
                if (a == b || a == c || b == 4 || c == 4 || b == 8 || c == 8) continue
                // Exactly three eligible keys. Two must remain for the owner's substitutes.
                if (b in owner || c in owner) continue
                // Check the starting trio AND both retained-mate substitutions independently.
                if (owner.any { replacement -> listOf(replacement, b, c).count { thrower[it] } > 1 }) continue
                optimum = maxOf(optimum, score(a, b, c))
            }
            val team = data.lineups.plan(request, planDay)!!
            val (a, b, c) = team.map { keys.indexOf(it.primary.key) }
            assertTrue(a in owner)
            assertEquals(optimum, score(a, b, c))
            val all = team.flatMap { slot -> listOf(slot.primary.key) + slot.alternatives.map { it.key } }
            assertEquals(9, all.size)
            assertEquals(all.size, all.distinct().size)
            assertTrue(all.none { it == keys[4] || it == keys[8] })
            for ((i, slot) in team.withIndex()) for (alt in slot.alternatives) {
                if (i == 0) assertTrue(keys.indexOf(alt.key) in owner)
                val changed = team.mapIndexed { j, s -> if (i == j) alt else s.primary }
                assertTrue(changed.count { it.role == BrawlerRole.THROWER } <= 1)
            }
        }
    }

    @Test fun scarceAlternativesAreSharedWithoutStealingTheOwnersOnlyOptions() {
        val pool = ConditionalOwnPool.Eligible(setOf("RICO", "PIPER", "FRANK"))
        val data = planTable(keys = planKeys.take(10)).lineups
        val request = ban.copy(positions = listOf(mate, mate, own), owner = pool)
        val team = data.plan(request, planDay)!!
        assertEquals("RICO", team.last().primary.key)
        assertEquals(listOf("PIPER", "FRANK"), team.last().alternatives.map { it.key })
        assertTrue(team.all { it.alternatives.size == 2 })
        val smaller = data.plan(request.copy(excluded = setOf("BO", "GUS", "LOU", "TICK")), planDay)!!
        assertTrue(smaller.all { it.alternatives.size == 1 })
        val anonymous = data.plan(ban.copy(owner = pool,
            positions = List(3) { PlanPosition(AdviceRole.UNKNOWN, null) }), planDay)!!
        val onlyEligible = anonymous.single { it.primary.key in pool.keys }
        assertTrue(onlyEligible.alternatives.all { it.key in pool.keys })
    }

    @Test fun fullCoverageWhenThreeOwnerFavoritesWouldOtherwiseAllStart() {
        val data = planTable().lineups
        val pool = ConditionalOwnPool.Eligible(setOf("RICO", "COLT", "MAX"))
        val team = data.plan(ban.copy(owner = pool), planDay)!!
        assertEquals(listOf("RICO", "PIPER", "FRANK"), team.map { it.primary.key })
        assertEquals(listOf("COLT", "MAX"), team.first().alternatives.map { it.key })
        assertTrue(team.all { it.alternatives.size == 2 })
        val throwers = ConditionalOwnPool.Eligible(setOf("RICO", "TICK", "DYNAMIKE"))
        val limited = data.plan(ban.copy(owner = throwers), planDay)!!
        assertTrue(limited.all { it.alternatives.size == 2 })
        assertEquals(setOf("TICK", "DYNAMIKE"), limited.first().alternatives.map { it.key }.toSet())
    }

    @Test fun eligibleNonThrowersCannotCountForOwnerAndTeammatesSimultaneously() {
        val keys = listOf("DYNAMIKE", "BO", "TARA", "SHELLY", "MAX", "RICO", "PIPER",
            "TICK", "BARLEY", "BERRY", "JUJU", "SPROUT")
        val pool = ConditionalOwnPool.Eligible(setOf("DYNAMIKE", "SHELLY", "MAX"))
        val team = planTable(keys).lineups.plan(ban.copy(owner = pool), planDay)!!
        assertEquals(listOf("SHELLY", "BO", "TARA"), team.map { it.primary.key })
        assertEquals(setOf("DYNAMIKE", "MAX"), team.first().alternatives.map { it.key }.toSet())
        assertEquals(6, team.flatMap { it.alternatives }.distinct().size)
    }

    @Test fun substitutionsRetainThePartnerAndUseBothConfirmedSides() {
        val data = planTable(maps = listOf("HIDEOUT", "GEMFORT")) { enemy, map, a, b ->
            when {
                map == 0 -> 0
                enemy && a == 8 && b == 3 -> 600
                !enemy && a == 10 && b == 2 -> 500
                !enemy && a == 11 && b == 1 -> 600
                else -> 0
            }
        }.lineups
        val duo = ban.copy(blue = listOf("MAX"), red = listOf("PIPER", "GUS"),
            positions = listOf(own.copy(fixedKey = "RICO"), mate.copy(fixedKey = "COLT")))
        val slots = data.plan(duo, planDay)!!
        assertEquals(listOf("RICO", "COLT"), slots.map { it.primary.key })
        assertTrue(slots[0].alternatives.any { it.key == "8BIT" })
        assertTrue(slots.flatMap { it.alternatives }.map { it.key }.containsAll(listOf("CHUCK", "LOU")))
        val single = data.plan(duo.copy(positions = listOf(mate)), planDay)!!.single()
        assertEquals("CHUCK", single.primary.key)
        assertEquals("LOU", single.alternatives.first().key)
    }

    @Test fun sparseContradictoryAndTooSmallBoardsFailClosedEvenWithFixedChoices() {
        val data = planTable(base = { _, k -> if (k == 0) -32768 else 100 }).lineups
        val answer = data.plan(ban, planDay)!!
        assertTrue(answer.none { it.primary.key == "RICO" || it.alternatives.any { alt -> alt.key == "RICO" } })
        val single = ban.copy(positions = listOf(own), blue = listOf("COLT"), red = listOf("PIPER"))
        for (bad in listOf(single.copy(blue = listOf("RICO")), single.copy(red = listOf("COLT")),
            single.copy(excluded = setOf("PIPER")), single.copy(red = listOf("UNKNOWN")),
            single.copy(positions = listOf(own.copy(fixedKey = "COLT"))),
            single.copy(positions = listOf(own.copy(fixedKey = "TICK"), mate.copy(fixedKey = "DYNAMIKE"))),
            single.copy(positions = listOf(own.copy(fixedKey = "MAX"), mate.copy(fixedKey = "MAX"))),
            ban.copy(excluded = planKeys.drop(3).toSet()), ban.copy(owner = ConditionalOwnPool.Unavailable))) {
            assertNull(bad.toString(), data.plan(bad, planDay))
        }
    }
}
