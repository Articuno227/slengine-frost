package com.slesdrafts.slengine.engine

import android.content.Context
import com.slesdrafts.slengine.model.DraftSnapshot
import com.slesdrafts.slengine.model.TeamColor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Finished drafts for a better Slengine, only while the player has switched it on (`SlengineSettings.shareDrafts`).
 * Only drafts whose pick order was seen completely. Never a name, a player tag or a picture; the random number is
 * kept on the phone so that the player can delete them again.
 */
class DraftShare(context: Context, private val scope: CoroutineScope, private val allowed: () -> Boolean) {
    private val prefs = context.getSharedPreferences("slengine_shared_drafts", Context.MODE_PRIVATE)
    private val client = OkHttpClient.Builder().addInterceptor(SlesdraftsApp.interceptor)
        .connectTimeout(10, TimeUnit.SECONDS).readTimeout(15, TimeUnit.SECONDS).build()

    private class Shared(val id: String, val draft: DraftSnapshot, val startMs: Long, val rank: Int?)
    private var current: Shared? = null
    private var job: Job? = null

    val count: Int get() = ids().size

    /** Called with every picture of a finished draft; a pick that is taken back replaces it. */
    fun finished(draft: DraftSnapshot, rank: Int?) {
        val order = draft.order ?: return
        if (!allowed()) return
        val old = current
        if (old != null && old.draft.order == order && old.draft.mapKey == draft.mapKey) return
        // Corrected within the waiting time: the same draft, not a second one.
        val waits = old != null && job?.isActive == true && old.draft.mapKey == draft.mapKey
        val s = Shared(if (waits) old!!.id else UUID.randomUUID().toString(), draft, System.currentTimeMillis(), rank)
        current = s
        if (waits) job?.cancel()
        job = scope.launch {
            delay(WAIT_MS)
            if (allowed()) send(s, null)
        }
    }

    /** The set of [draft] is over and all six brawlers were found in the battle log. */
    fun result(draft: DraftSnapshot, won: Boolean, score: String?) {
        val s = current ?: return
        if (!allowed() || s.draft.mapKey != draft.mapKey || s.draft.bluePicks != draft.bluePicks || s.draft.redPicks != draft.redPicks) return
        job?.cancel()
        job = scope.launch { send(s, won to score) }
    }

    /** The next draft may have the same brawlers on the same map. */
    fun newDraft() {
        val s = current ?: return
        current = null
        if (job?.isActive == true) {
            job?.cancel()
            job = scope.launch { if (allowed()) send(s, null) }
        }
    }

    private suspend fun send(s: Shared, result: Pair<Boolean, String?>?) {
        remember(s.id)
        val body = body(s.id, s.draft, s.startMs, s.rank, SlesdraftsApp.versionName, result) ?: return
        withContext(Dispatchers.IO) { post(LobbyElo.ENDPOINT, body) }
    }

    /** Deletes everything this phone has shared. */
    suspend fun deleteAll(): Boolean {
        job?.cancel()
        current = null
        val all = ids()
        if (all.isEmpty()) return true
        val ok = withContext(Dispatchers.IO) { post("${LobbyElo.ENDPOINT}?weg=1", JSONObject().put("ids", JSONArray(all))) }
        if (ok) prefs.edit().remove("ids").apply()
        return ok
    }

    private fun post(url: String, body: JSONObject): Boolean = try {
        val req = Request.Builder().url(url).post(body.toString().toRequestBody("application/json".toMediaType())).build()
        client.newCall(req).execute().use { it.isSuccessful && JSONObject(it.body?.string().orEmpty()).optBoolean("ok") }
    } catch (_: Exception) {
        false
    }

    private fun ids(): List<String> = prefs.getString("ids", null)?.split(",")?.filter { it.isNotEmpty() }.orEmpty()

    private fun remember(id: String) {
        if (id !in ids()) prefs.edit().putString("ids", (ids() + id).takeLast(MAX_IDS).joinToString(",")).apply()
    }

    companion object {
        /** Long enough that a last pick taken back again is not sent. */
        const val WAIT_MS = 20_000L
        /** The server deletes at most 500 at once. */
        const val MAX_IDS = 500

        /** The names of the website (`lvDraftEnde`): a = team with the first pick. */
        internal fun body(id: String, d: DraftSnapshot, startMs: Long, rank: Int?, version: String, result: Pair<Boolean, String?>?): JSONObject? {
            val order = d.order ?: return null
            val blueFirst = order.first == TeamColor.BLUE
            return JSONObject().apply {
                put("id", id)
                put("t0", startMs)
                put("mo", d.modeKey)
                put("ma", d.mapKey)
                put("wir", if (blueFirst) "a" else "b")
                put("picks", JSONArray(order.picks))
                put("seiten", JSONArray(listOf("a", "b", "b", "a", "a", "b")))
                put("bans", JSONArray(d.bans))
                put("bansA", JSONArray(if (blueFirst) d.blueBans else d.redBans))
                put("bansB", JSONArray(if (blueFirst) d.redBans else d.blueBans))
                put("fpq", "zug")
                put("bw", "gggggg")
                put("gen", if (order.exact) 2 else 1)
                put("profil", "android")
                put("build", version)
                if (rank != null && rank in 1..22) put("rang", rank)
                if (result != null) {
                    put("sieg", result.first)
                    result.second?.let { put("stand", it) }
                    put("geprueft", true)
                }
            }
        }
    }
}
