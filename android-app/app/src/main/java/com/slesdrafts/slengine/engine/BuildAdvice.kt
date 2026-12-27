package com.slesdrafts.slengine.engine

import android.content.Context
import com.slesdrafts.slengine.model.BoostCatalog
import com.slesdrafts.slengine.model.BrawlerCatalog
import com.slesdrafts.slengine.model.ConnectedAccount
import com.slesdrafts.slengine.model.SlengineSettings
import com.slesdrafts.slengine.model.tx
import org.json.JSONObject

/** Gadget, Star Power or Hypercharge of the build for one brawler. */
data class BuildPart(
    val kind: Kind,
    /** false = the player does not own it. */
    val owned: Boolean,
    /** The player owns its Buffie: the icon with the rainbow edge. */
    val buffie: Boolean,
    /** The brawler can have Buffies and the player's are known, but this one is missing. */
    val noBuffie: Boolean,
    val url: String,
    /** The plain icon, in case the one with the rainbow edge cannot be loaded. */
    val plain: String,
) {
    enum class Kind(val letter: Char, private val word: String) {
        GADGET('g', "Gadget"), STAR_POWER('s', "Star Power"), HYPERCHARGE('h', "Hypercharge");

        val label: String get() = tx(word, word)
        val missing: String get() = tx("$word fehlt dir", "$word missing")
    }

    /** "Star Power missing". */
    val note: String? get() = if (owned) null else kind.missing
}

/**
 * Which Gadget and Star Power Slesta plays on a map (`builds.json`, the same list as on the website) and what of it the
 * player owns. Advice, not a statistic: it never changes a number.
 *
 * Letters of the server (`fe`, only for power 11): G/S/H = Buffie missing, h = Hypercharge missing, g<id>/s<id> = this
 * Gadget or Star Power missing (without an id: at least one of them), r = fewer than two Gears.
 */
object BuildAdvice {
    private class Tip(val picks: List<String>, val ids: List<Int>)

    private var maps: List<String> = emptyList()
    private var tips: Map<String, Tip> = emptyMap()

    fun init(context: Context) {
        if (tips.isEmpty()) runCatching { load(context.assets.open("builds.json").use { it.readBytes().toString(Charsets.UTF_8) }) }
    }

    fun load(json: String) {
        val o = JSONObject(json)
        val b = o.getJSONObject("b")
        maps = o.getJSONArray("maps").let { a -> List(a.length()) { a.getString(it) } }
        tips = b.keys().asSequence().associateWith { k ->
            val v = b.getJSONArray(k)
            val ids = v.getJSONArray(2)
            Tip(listOf(v.getString(0), v.getString(1)), List(ids.length()) { ids.getInt(it) })
        }
    }

    private val TOKEN = Regex("[gs]\\d*|[GSHhr]")
    private fun missing(account: ConnectedAccount, key: String) = TOKEN.findAll(account.brawlerMissing[key].orEmpty()).map { it.value }.toList()

    /** Gadget, Star Power, and Hypercharge if it matters; empty = no advice for this brawler. */
    fun of(brawlerKey: String, mapKey: String?, account: ConnectedAccount?): List<BuildPart> {
        val key = BrawlerCatalog.canonicalKey(brawlerKey)
        val known = account != null && account.brawlerMissing.isNotEmpty() && (account.brawlerPowers[key] ?: 0) >= 11
        val gaps = if (known) missing(account!!, key) else emptyList()
        val buffies = known && key in account!!.brawlerBuffies
        val own = "https://slesdrafts.com/img/fehlt/${key.lowercase()}-"
        val out = ArrayList<BuildPart>(3)
        tips[key]?.let { tip ->
            val map = maps.indexOf(mapKey.orEmpty())
            for ((i, kind) in listOf(BuildPart.Kind.GADGET, BuildPart.Kind.STAR_POWER).withIndex()) {
                // One letter = the same on every map; else one per map, and the last one for all the others.
                val row = tip.picks[i]
                val n = (if (row.length == 1 || map < 0) row.last() else row[map]).digitToIntOrNull() ?: continue
                val id = tip.ids.getOrNull(i * 2 + n) ?: continue
                val owned = "${kind.letter}$id" !in gaps && "${kind.letter}" !in gaps
                val buffie = owned && buffies && "${kind.letter.uppercaseChar()}" !in gaps
                val plain = "https://cdn.brawlify.com/${if (i == 0) "gadgets" else "star-powers"}/regular/$id.png"
                out.add(BuildPart(kind, owned, buffie, owned && buffies && !buffie, if (buffie) "$own${id}b.webp" else plain, plain))
            }
        }
        val owned = "h" !in gaps
        if (out.isNotEmpty() || !owned) {
            val buffie = owned && buffies && "H" !in gaps
            out.add(BuildPart(BuildPart.Kind.HYPERCHARGE, owned, buffie, owned && buffies && !buffie, own + (if (buffie) "Hb" else "h") + ".webp", own + "h.webp"))
        }
        return out
    }

    /** What the player lacks for this build, the most important first; null = nothing. */
    fun note(parts: List<BuildPart>): String? = listOf(BuildPart.Kind.STAR_POWER, BuildPart.Kind.GADGET, BuildPart.Kind.HYPERCHARGE)
        .firstNotNullOfOrNull { k -> parts.firstOrNull { it.kind == k }?.note }

    /** "Must have": does the player own everything the settings ask for on this brawler? */
    fun fits(account: ConnectedAccount, brawlerKey: String, s: SlengineSettings): Boolean {
        val key = BrawlerCatalog.canonicalKey(brawlerKey)
        // Boosted for the season: comes with everything.
        if (key in BoostCatalog.boostedKeys) return true
        // Brawlers without Buffies in the game are not in this list and always count.
        if ((account.brawlerBuffies[key] ?: 3) < s.minBuffies) return false
        val power = account.brawlerPowers[key] ?: 0
        // Below power 11 the server only says the power; earlier than this there is no such thing.
        if (s.needGadget && power < 7 || s.needStarPower && power < 9 || s.needHypercharge && power < 11) return false
        if (power < 11) return true
        val gaps = missing(account, key)
        fun none(c: Char) = gaps.filter { it[0] == c }.let { it.size > 1 || it.firstOrNull() == "$c" }
        return !(s.needGadget && none('g') || s.needStarPower && none('s') || s.needHypercharge && "h" in gaps)
    }
}
