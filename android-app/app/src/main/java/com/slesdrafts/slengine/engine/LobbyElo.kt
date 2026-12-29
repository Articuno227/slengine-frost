package com.slesdrafts.slengine.engine

import com.slesdrafts.slengine.model.DraftSnapshot
import org.json.JSONObject
import java.net.URLEncoder
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt

/** Request, answer and formula of the lobby Elo (`bs-draft`), port of iOS `queryDraftEndpoint` / `RankedEloEstimate`. */
object LobbyElo {
    const val ENDPOINT = "https://slesdrafts.com/.netlify/functions/bs-draft"

    const val MASTERS = 8250

    /** [setScore] e.g. "1:0", null while no game was found. [stakes] = 2:0, 2:1, 1:2, 0:2. */
    class Answer(val stakes: List<Int>?, val ourAverage: Int, val enemyAverage: Int, val setScore: String?, val setFinished: Boolean, val inexact: Boolean = false,
        /** Of the finished set, only if map and all six brawlers of the draft are those of the battle log. */
        val won: Boolean? = null,
        /** Elo of the player right now, null when the server did not get it. */
        val myElo: Int? = null)

    /** What a set with this score brought, and whether that was read: the profile may be late or already show another set. */
    fun result(score: String?, before: Int?, after: Int?, stakes: List<Int>?): Pair<Int, Boolean>? {
        val i = com.slesdrafts.slengine.model.Bo3.LABELS.indexOf(score)
        if (i < 0) return null
        val real = if (before != null && after != null) after - before else 0
        if (real != 0 && (real > 0) == (i < 2) && kotlin.math.abs(real) <= MOST) return real to true
        return stakes?.getOrNull(i)?.let { it to false }
    }

    /** No set brings or costs more. */
    private const val MOST = 250

    fun url(tag: String, draft: DraftSnapshot, sinceMs: Long, includePicks: Boolean): String {
        fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
        val sb = StringBuilder("$ENDPOINT?tag=${enc(tag)}&ab=$sinceMs&ma=${enc(draft.mapKey)}&elo=immer&profile=1")
        if (includePicks) {
            if (draft.bluePicks.isNotEmpty()) sb.append("&br=").append(enc(draft.bluePicks.joinToString(",")))
            if (draft.redPicks.isNotEmpty()) sb.append("&geg=").append(enc(draft.redPicks.joinToString(",")))
        }
        return sb.toString()
    }

    fun parse(json: String, accountElo: Int?): Answer {
        val root = JSONObject(json)
        fun elo(o: JSONObject): Int? = if (o.isNull("elo")) null else o.optInt("elo", 0).takeIf { it > 0 }
        val ours = ArrayList<Int>()
        val enemies = ArrayList<Int>()
        var fresh = elo(root)
        var mine = fresh ?: accountElo
        val players = root.optJSONArray("spieler")
        if (players != null) for (i in 0 until players.length()) {
            val p = players.optJSONObject(i) ?: continue
            val e = elo(p) ?: continue
            if (p.optBoolean("wir", false)) ours.add(e) else enemies.add(e)
            if (p.optBoolean("ich", false)) { mine = e; fresh = e }
        }
        val known = ours.isNotEmpty() && enemies.isNotEmpty()
        return Answer(
            stakes = if (known) stakes(ours, enemies, mine) else null,
            ourAverage = if (known) ours.average().roundToInt() else 0,
            enemyAverage = if (known) enemies.average().roundToInt() else 0,
            setScore = root.optString("stand").takeIf { it.isNotEmpty() && it != "null" && it != "0:0" },
            setFinished = root.optBoolean("fertig", false),
            won = if (root.optBoolean("fertig") && root.optBoolean("geprueft") && !root.isNull("sieg")) root.optBoolean("sieg") else null,
            inexact = known && (mine ?: ours.average().roundToInt()) < MASTERS,
            myElo = fresh,
        )
    }

    /** Website `lvEloErg` (Build 753 from Masters, Build 798 below). */
    fun stakes(ourElos: List<Int>, enemyElos: List<Int>, myElo: Int?): List<Int> {
        val we = ourElos.average()
        val d = enemyElos.average() - we
        val me = (myElo ?: we.roundToInt()).toDouble()
        val meInt = me.roundToInt()
        if (me < MASTERS) {
            val x = doubleArrayOf(1.0, d / 1000.0, (me - we) / 1000.0, me / 1000.0 - 7.0)
            val winC: DoubleArray
            val lossC: DoubleArray
            if (me >= 6000.0) {
                winC = doubleArrayOf(102.251, 50.219, -16.683, 0.383)
                lossC = doubleArrayOf(-100.855, 42.934, -10.651, -11.935)
            } else {
                winC = doubleArrayOf(107.158, 51.382, -38.502, 1.997)
                lossC = doubleArrayOf(-117.645, 45.793, -21.971, -20.573)
            }
            val gain = max(0.0, x.indices.sumOf { winC[it] * x[it] })
            val loss = max(0.0, -x.indices.sumOf { lossC[it] * x[it] })
            fun lose(f: Double): Int {
                var v = (loss * f).roundToInt()
                if (meInt > 6000 && meInt - v < 6000) v = meInt - 6000
                return max(0, v)
            }
            return listOf((gain * 1.05).roundToInt(), (gain * 0.96).roundToInt(), -lose(0.96), -lose(1.05))
        }
        return listOf(eloX(d, 1.05, 50), eloX(d, 0.96, 50), -eloLoss(-d, 0.96, meInt), -eloLoss(-d, 1.05, meInt))
    }

    private fun eloX(d: Double, f: Double, minBase: Int): Int {
        val b = max((200.0 / (1.0 + 10.0.pow(-d / 2000.0))).roundToInt(), minBase)
        return if (f < 1.0 && b >= 120) (b * 0.951).roundToInt() else floor(b * f + 1e-9).toInt()
    }

    private fun eloLoss(d: Double, f: Double, me: Int): Int {
        var x = eloX(d, f, if (me >= 9250) 90 else if (me >= 8250) 80 else 0)
        if (me > 8250 && me - x < 8250) x = me - 8250
        return max(0, x)
    }
}
