package com.slesdrafts.slengine.engine

import com.slesdrafts.slengine.model.tx
import android.content.Context
import com.slesdrafts.slengine.model.BrawlerCatalog
import com.slesdrafts.slengine.model.ConnectedAccount
import com.slesdrafts.slengine.model.EloEstimate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Explicit account connection/refresh via the existing bs-player GET.
 * Account familiarity and own-rank estimates use the saved profile.
 * Automatic lobby polling is disabled; own-rank estimates are never labelled exact lobby Elo.
 */
class AccountEloService(private val context: Context) {
    private val prefs = context.getSharedPreferences("slengine_account", Context.MODE_PRIVATE)
    private val client = OkHttpClient.Builder()
        .retryOnConnectionFailure(false)
        .addInterceptor(com.slesdrafts.slengine.engine.SlesdraftsApp.interceptor)
        .addNetworkInterceptor(com.slesdrafts.slengine.engine.SlesdraftsApp.wireInterceptor)
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    @Volatile
    var activeAccount: ConnectedAccount? = null
        private set

    @Volatile
    var eloEstimate: EloEstimate? = null
        private set

    /** iOS 33e9be4 `lobbyEloEstimate`: only a prediction from the real lobby players, never from our own Elo alone. */
    val lobbyEloEstimate: EloEstimate? get() = eloEstimate?.takeIf { it.isExactLobby }

    @Volatile
    private var fallbackRankElo: Int = 9000

    init {
        loadPersistedAccount()
        recomputePreGameEstimate()
    }

    fun syncFallbackRank(rankLevel: Int) {
        fallbackRankElo = when {
            rankLevel >= 7 -> 11500 // Pro
            rankLevel == 6 -> 9250  // Legendary / Masters
            rankLevel == 5 -> 7200  // Mythic
            rankLevel == 4 -> 5200  // Diamond
            rankLevel == 3 -> 3600  // Gold
            rankLevel == 2 -> 2100  // Silver
            rankLevel == 1 -> 900   // Bronze
            else -> 9000
        }
        recomputePreGameEstimate()
    }

    /** New draft = new lobby: the Elo of the previous set must not show up here. */
    fun markDraftStarted() {
        eloEstimate = null
        recomputePreGameEstimate()
    }

    fun disconnect() {
        activeAccount = null
        eloEstimate = null
        prefs.edit().remove("account_json").apply()
        recomputePreGameEstimate()
    }

    /** [refresh]: same tag again; dropped when the player disconnected or switched meanwhile. */
    suspend fun connect(rawTag: String, refresh: Boolean = false): Result<ConnectedAccount> = withContext(Dispatchers.IO) {
        val cleaned = cleanTag(rawTag)
        if (!isTag(cleaned)) {
            return@withContext Result.failure(IllegalArgumentException(tx("Diesen Tag gibt es nicht. Ein Tag sieht so aus: #2PP8Y9QR", "This tag does not exist. A tag looks like this: #2PP8Y9QR")))
        }

        val url = "https://slesdrafts.com/.netlify/functions/bs-player?tag=$cleaned"
        val fallback = IllegalStateException(tx("Profil konnte nicht geladen werden.", "The profile could not be loaded."))
        try {
            // One explicit user action, one GET: no retry, fallback query, or scheduled work.
            val req = Request.Builder().url(url).header("Cache-Control", "no-cache").build()
            client.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) throw IllegalStateException(problem(resp.code, runCatching { JSONObject(text).optString("error") }.getOrDefault("")))
                val account = parseAccount(JSONObject(text), cleaned)
                if (refresh && (activeAccount?.tag != account.tag || account.brawlerPowers.isEmpty())) return@withContext Result.failure(fallback)
                if (activeAccount?.tag != account.tag) eloEstimate = null
                activeAccount = account
                persistAccount(account)
                recomputePreGameEstimate()
                Result.success(account)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(if (e is IllegalStateException) e else fallback)
        }
    }

    private fun recomputePreGameEstimate() {
        // iOS 5b774a3: known lobby Elo stays until the next draft (account refresh, rank setting).
        if (lobbyEloEstimate != null) return
        val myElo = activeAccount?.rankedElo ?: fallbackRankElo
        val stakes = LobbyElo.stakes(listOf(myElo), listOf(myElo), myElo)
        val label = if (activeAccount?.rankedElo != null) "Account-Elo ($myElo)" else tx("Schätzung", "Estimate") + " (~$myElo)"
        eloEstimate = EloEstimate(stakes, isExactLobby = false, sourceLabel = label)
    }

    private fun persistAccount(account: ConnectedAccount) {
        val obj = JSONObject().apply {
            put("tag", account.tag)
            put("name", account.name)
            put("trophies", account.trophies)
            if (account.rankedElo != null) put("rankedElo", account.rankedElo)
            if (account.rankedRank != null) put("rankedRank", account.rankedRank)
            val pObj = JSONObject()
            for ((k, v) in account.brawlerPowers) pObj.put(k, v)
            put("powers", pObj)
            put("hcs", JSONArray(account.brawlerHypercharges.toList()))
            put("cups", JSONObject(account.brawlerTrophies))
            put("buffies", JSONObject(account.brawlerBuffies))
            put("missing", JSONObject(account.brawlerMissing))
            put("loadedAt", account.loadedAtMs)
        }
        prefs.edit().putString("account_json", obj.toString()).apply()
    }

    private fun loadPersistedAccount() {
        val raw = prefs.getString("account_json", null) ?: return
        try {
            val obj = JSONObject(raw)
            val powers = HashMap<String, Int>()
            obj.optJSONObject("powers")?.let { pObj ->
                val it = pObj.keys()
                while (it.hasNext()) {
                    val k = it.next()
                    powers[k] = pObj.optInt(k, 1)
                }
            }
            val hcs = HashSet<String>()
            obj.optJSONArray("hcs")?.let { arr ->
                for (i in 0 until arr.length()) hcs.add(arr.optString(i))
            }
            val cups = HashMap<String, Int>()
            obj.optJSONObject("cups")?.let { c -> c.keys().forEach { key -> readTrophyCount(c, key)?.let { cups[key] = it } } }
            val buffies = HashMap<String, Int>()
            obj.optJSONObject("buffies")?.let { c -> c.keys().forEach { buffies[it] = c.optInt(it, 0) } }
            val missing = HashMap<String, String>()
            obj.optJSONObject("missing")?.let { c -> c.keys().forEach { missing[it] = c.optString(it) } }
            activeAccount = ConnectedAccount(
                tag = obj.optString("tag"),
                name = obj.optString("name"),
                trophies = obj.optInt("trophies", 0),
                rankedElo = if (obj.has("rankedElo")) obj.optInt("rankedElo") else null,
                rankedRank = if (obj.has("rankedRank")) obj.optInt("rankedRank") else null,
                brawlerPowers = powers,
                brawlerHypercharges = hcs,
                brawlerTrophies = cups,
                brawlerBuffies = buffies,
                brawlerMissing = missing,
                loadedAtMs = obj.optLong("loadedAt", 0L)
            )
        } catch (_: Exception) {
        }
    }

    companion object {
        /** "#2pp o8" as typed becomes 2PP08; out of a pasted sentence like "Tag: #2PP08" only the tag is taken. */
        fun cleanTag(raw: String): String {
            val s = raw.uppercase().replace('O', '0')
            val all = s.filter { it.isLetterOrDigit() }
            return if (isTag(all)) all else Regex("#\\s*([0-9A-Z]{3,14})").find(s)?.groupValues?.get(1) ?: all
        }

        /** Missing/malformed fields are unknown, never evidence of zero experience. */
        private fun readTrophyCount(obj: JSONObject, key: String): Int? {
            val value = (obj.opt(key) as? Number)?.toDouble() ?: return null
            if (value !in 0.0..Int.MAX_VALUE.toDouble() || value != value.toInt().toDouble()) return null
            return value.toInt()
        }

        /** Answer of `bs-player`: {name, trophies, ranked: {elo, rank}, brawlers: [{name, power, trophies, hyper, buf, fe}]}. */
        internal fun parseAccount(root: JSONObject, tag: String, nowMs: Long = System.currentTimeMillis()): ConnectedAccount {
            val ranked = root.optJSONObject("ranked")
            fun number(key: String): Int? = ranked?.takeIf { it.has(key) && !it.isNull(key) }?.optInt(key)
            val powers = HashMap<String, Int>()
            val hcs = HashSet<String>()
            val cups = HashMap<String, Int>()
            val buffies = HashMap<String, Int>()
            val missing = HashMap<String, String>()
            val brawlers = root.optJSONArray("brawlers")
            for (i in 0 until (brawlers?.length() ?: 0)) {
                val b = brawlers?.optJSONObject(i) ?: continue
                val name = b.optString("name")
                if (name.isEmpty()) continue
                val k = BrawlerCatalog.canonicalKey(name)
                powers[k] = b.optInt("power", 1)
                readTrophyCount(b, "trophies")?.let { cups[k] = it }
                if (b.optInt("hyper", 0) > 0) hcs.add(k)
                if (b.has("buf")) buffies[k] = b.optInt("buf", 0)
                b.optString("fe").takeIf { it.isNotEmpty() }?.let { missing[k] = it }
            }
            return ConnectedAccount(tag, root.optString("name").ifEmpty { "#$tag" }, root.optInt("trophies", 0), number("elo"), number("rank"), powers, hcs, cups, buffies, missing, nowMs)
        }

        internal fun problem(status: Int, error: String): String = when {
            error == "not-found" || error == "bad-tag" -> tx("Diesen Spieler gibt es nicht. Stimmt der Tag?", "This player does not exist. Is the tag right?")
            error == "rate-limit" -> tx("Gerade zu viele Anfragen. Versuch es gleich nochmal.", "Too many requests right now. Try again in a moment.")
            error == "maintenance" -> tx("Brawl Stars ist gerade in Wartung.", "Brawl Stars is under maintenance.")
            else -> tx("Profil konnte nicht geladen werden.", "The profile could not be loaded.") + " ($status)"
        }

        fun isTag(cleaned: String) = cleaned.length in 3..14 && cleaned.all { it in "0289PYLQGRJCUV" }

    }
}
