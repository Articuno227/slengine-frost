package com.slesdrafts.slengine.engine

import com.slesdrafts.slengine.model.*
import org.json.JSONObject
import java.io.File
import java.util.Random

/**
 * Optional JVM main, outside JUnit. Run from android-app/app with -Xbatch. Pass
 * --without-plan in a separate process for the same classifier with only the old hints.
 * This measures advice projection, including the old TeamPlan, not capture or server work.
 */
object LocalTeamPlanBenchmark {
    @Volatile private var sink: Any? = null

    @JvmStatic fun main(args: Array<String>) {
        val enabled = "--without-plan" !in args
        val catalog = JSONObject(File("src/main/assets/builds.json").readText())
        val keys = catalog.getJSONObject("b").keys().asSequence().sorted().toList()
        val maps = catalog.getJSONArray("maps").let { a -> List(a.length()) { a.getString(it) } }
        val rng = Random(227)
        // Deterministic dense map data with symmetric ally and antisymmetric enemy interactions.
        val matrix = Array(keys.size) { IntArray(keys.size) }
        val table = planTable(keys, maps, base = { _, _ -> rng.nextInt(1201) - 600 }) { enemy, _, a, b ->
            if (a == 0 && b == 0) {
                for (i in keys.indices) for (j in 0 until i) {
                    val value = if (rng.nextInt(3) == 0) 0 else rng.nextInt(601) - 300
                    matrix[i][j] = value
                    matrix[j][i] = if (enemy) -value else value
                }
            }
            matrix[a][b]
        }

        fun evaluate(state: OverlayHudState) {
            val advice = if (enabled) classifyDraftAdviceUsing(state, table, planDay)
                else classifyDraftAdviceUsing(state, null, planDay) { board, settings, pool ->
                    RankedTable.nextAlliedUsing(board, settings, table, planDay, pool)
                }
            sink = advice.teamPlan(state.snapshot!!)
            if (enabled) sink = checkNotNull(advice.localPlan)
        }

        for (kind in listOf("ban", "blue", "red")) {
            val states = List(96) { index ->
                val k = keys.shuffled(kotlin.random.Random(2212 + index))
                val d = DraftSnapshot(maps[index % maps.size], "", "", DraftPhase.PICK, TeamColor.BLUE,
                    emptyList(), emptyList(), k.take(6), k.take(3), k.subList(3, 6), myBlueSlot = index % 3)
                val board = when (kind) {
                    "ban" -> d.copy(phase = DraftPhase.BAN)
                    "blue" -> when (index % 4) {
                        0 -> d
                        1 -> d.copy(bluePicks = k.subList(6, 7), redPicks = k.subList(7, 9))
                        2 -> d.copy(bluePicks = k.subList(6, 8), redPicks = k.subList(8, 10))
                        else -> d.copy(firstPick = TeamColor.RED, bluePicks = k.subList(6, 8), redPicks = k.subList(8, 11))
                    }
                    else -> if (index % 2 == 0) d.copy(bluePicks = k.subList(6, 7))
                        else d.copy(firstPick = TeamColor.RED, bluePicks = k.subList(6, 8), redPicks = k.subList(8, 10))
                }
                val state = OverlayHudState(isLiveActive = true, strictLiveAdvice = true, snapshot = board)
                if (kind != "blue") state else state.copy(quickTeam = QuickTeam(board.changeSignature, board,
                    table.suggest(board, planDay), requestKey = adviceRequestKey(state, board)))
            }
            repeat(4000) { evaluate(states[it % states.size]) }
            for (hit in listOf(false, true)) {
                val ns = LongArray(states.size * 100)
                for (i in ns.indices) {
                    val state = states[if (hit) i / 100 else i % states.size]
                    if (hit && i % 100 == 0) evaluate(state)
                    val start = System.nanoTime()
                    evaluate(state)
                    ns[i] = System.nanoTime() - start
                }
                ns.sort()
                println("plan=$enabled $kind hit=$hit n=${ns.size} p50=${ns[ns.size / 2 - 1]}ns " +
                    "p95=${ns[ns.size * 95 / 100 - 1]}ns")
            }
        }
    }
}
