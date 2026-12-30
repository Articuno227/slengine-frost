package com.slesdrafts.slengine.engine

import android.content.Context
import com.slesdrafts.slengine.model.BoostCatalog
import com.slesdrafts.slengine.model.MapCatalog
import com.slesdrafts.slengine.vision.ReferenceMatcher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.util.concurrent.TimeUnit

/** Each option is one existing GET. There is deliberately no "refresh all" action. */
enum class DraftDataSource(internal val url: String) {
    MAPS("https://slesdrafts.com/.netlify/functions/bs-slengine?skelett=1"),
    REFERENCE_BASE("https://slesdrafts.com/sle-ref.json?v=4"),
    REFERENCE_STANDARD("https://slesdrafts.com/.netlify/functions/bs-live-muster?standard=1"),
    BOOSTS("https://slesdrafts.com/boost.json")
}

/** Called only from an explicit Settings tap. No scheduler, fallback, retry or prefetch. */
internal object ManualDraftData {
    private val one = Mutex()
    private val client by lazy {
        SlesdraftsApp.clientBuilder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    suspend fun refresh(context: Context, source: DraftDataSource): Boolean = withContext(Dispatchers.IO) {
        if (SlesdraftsApp.isBlocked || !one.tryLock()) return@withContext false
        try {
            // The normal shared circuit gate also checks the actual redirect destination.
            requestOnce(source, { url ->
                val req = Request.Builder().url(url).get().header("Cache-Control", "no-cache").build()
                client.newCall(req).execute().use { r -> if (r.isSuccessful) r.body?.string() else null }
            }) { body ->
                currentCoroutineContext().ensureActive()
                when (source) {
                    DraftDataSource.MAPS -> {
                        if (!MapCatalog.loadCatalogJson(body)) false else {
                            context.getSharedPreferences("slengine_maps", Context.MODE_PRIVATE)
                                .edit().putString("catalog_v1", body).apply()
                            true
                        }
                    }
                    DraftDataSource.REFERENCE_BASE -> ReferenceMatcher.saveManualReference(context, body, true)
                    DraftDataSource.REFERENCE_STANDARD -> ReferenceMatcher.saveManualReference(context, body, false)
                    DraftDataSource.BOOSTS -> {
                        if (!BoostCatalog.load(body)) false else {
                            context.getSharedPreferences("slengine_boost", Context.MODE_PRIVATE)
                                .edit().putString("boost_v1", body).apply()
                            true
                        }
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        } finally {
            one.unlock()
        }
    }

    internal suspend fun requestOnce(
        source: DraftDataSource,
        fetch: suspend (String) -> String?,
        accept: suspend (String) -> Boolean
    ): Boolean {
        val body = fetch(source.url) ?: return false
        return accept(body)
    }
}
