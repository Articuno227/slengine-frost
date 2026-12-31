package com.slesdrafts.slengine.engine

import android.content.Context
import com.slesdrafts.slengine.model.BrawlerCatalog
import com.slesdrafts.slengine.model.MapCatalog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Local manual-only notebook. No automatic match capture, no account identifiers, no network. */
internal object FrostMatchNotebook {
    data class ViewState(
        val ready: Boolean = false, val enabled: Boolean = false,
        val stats: Map<String, PersonalMatchNotebook.Stats> = emptyMap(),
        val revision: Int = 0, val failed: Boolean = false
    )
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()
    private val _state = MutableStateFlow(ViewState())
    val state = _state.asStateFlow()
    @Volatile private var notebook: PersonalMatchNotebook? = null
    private var onScores: (Map<String, Double>) -> Unit = {}

    fun init(context: Context, scores: (Map<String, Double>) -> Unit) {
        val app = context.applicationContext
        if (notebook != null) return
        scope.launch {
            lock.withLock {
                if (notebook != null) return@withLock
                onScores = scores
                notebook = PersonalMatchNotebook(app.noBackupFilesDir)
                publish()
            }
        }
    }

    fun note(timeMs: Long) = notebook?.get(timeMs)

    suspend fun portable(): PersonalMatchNotebook.Portable? = withContext(Dispatchers.IO) {
        lock.withLock { notebook?.portable() }
    }

    suspend fun restorePortable(data: PersonalMatchNotebook.Portable): Boolean = withContext(Dispatchers.IO) {
        lock.withLock {
            val ok = notebook?.restorePortable(data) == true
            publish(!ok)
            ok
        }
    }
    suspend fun setEnabled(enable: Boolean) = withContext(Dispatchers.IO) {
        lock.withLock { publish(notebook?.setEnabled(enable) != true) }
    }

    /** The user selects which allied brawler THEY played and their result. Never infer it. */
    suspend fun record(draft: SavedDraft, key: String, outcome: PersonalMatchNotebook.Outcome) = withContext(Dispatchers.IO) {
        lock.withLock {
            val canonical = BrawlerCatalog.canonicalKey(key)
            val valid = canonical in draft.blue.map(BrawlerCatalog::canonicalKey) &&
                MapCatalog.mapForKey(draft.mapKey) != null
            publish(!valid || notebook?.put(draft.timeMs, canonical, draft.mapKey, outcome) != true)
        }
    }

    suspend fun remove(timeMs: Long) = withContext(Dispatchers.IO) {
        lock.withLock { publish(notebook?.delete(timeMs) == false) }
    }
    fun archiveDeleted(timeMs: Long) {
        if (notebook?.enabled != true) return
        scope.launch { remove(timeMs) }
    }
    suspend fun clear() = withContext(Dispatchers.IO) {
        lock.withLock { publish(notebook?.clear() == false) }
    }

    private fun publish(failed: Boolean = false) {
        val current = notebook
        val stats = current?.stats().orEmpty()
        _state.value = ViewState(current != null, current?.enabled == true, stats, _state.value.revision + 1, failed)
        onScores(stats.mapValues { it.value.familiarity }.filterValues { it > 0.0 })
    }
}
