package com.slesdrafts.slengine.engine

import android.content.Context
import java.io.File
import java.io.FileOutputStream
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

/** Local notebook: optional result hints are transient; only a player-confirmed entry reaches recommendations. */
internal object FrostMatchNotebook {
    data class ViewState(
        val ready: Boolean = false, val enabled: Boolean = false,
        val stats: Map<String, PersonalMatchNotebook.Stats> = emptyMap(),
        val revision: Int = 0, val failed: Boolean = false,
        val outcomeHintsEnabled: Boolean = false,
        val outcomeHints: Map<Long, MatchOutcomeReader.Hint> = emptyMap()
    )
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()
    private val _state = MutableStateFlow(ViewState())
    val state = _state.asStateFlow()
    @Volatile private var notebook: PersonalMatchNotebook? = null
    private var onScores: (Map<String, Double>) -> Unit = {}
    private var outcomeConsent: File? = null
    private var outcomeHintsEnabled = false
    private val outcomeHints = linkedMapOf<Long, MatchOutcomeReader.Hint>()

    fun init(context: Context, scores: (Map<String, Double>) -> Unit) {
        val app = context.applicationContext
        if (notebook != null) return
        scope.launch {
            lock.withLock {
                if (notebook != null) return@withLock
                onScores = scores
                notebook = PersonalMatchNotebook(app.noBackupFilesDir)
                outcomeConsent = File(app.noBackupFilesDir, "frost-result-hints-consent-v1")
                outcomeHintsEnabled = notebook?.enabled == true && runCatching {
                    outcomeConsent?.let { it.isFile && it.length() == 1L && it.readText() == "1" } == true
                }.getOrDefault(false)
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
            if (ok) outcomeHints.clear()
            publish(!ok)
            ok
        }
    }
    suspend fun setEnabled(enable: Boolean) = withContext(Dispatchers.IO) {
        lock.withLock {
            val ok = notebook?.setEnabled(enable) == true
            val consentOk = if (!enable) disableOutcomeHints() else true
            publish(!ok || !consentOk)
        }
    }

    private fun disableOutcomeHints(): Boolean {
        outcomeHintsEnabled = false
        outcomeHints.clear()
        return runCatching { outcomeConsent?.let { !it.exists() || it.delete() } ?: true }.getOrDefault(false)
    }

    /** This separate, local consent marker is deliberately excluded from manual backups. */
    suspend fun setOutcomeHintsEnabled(enable: Boolean) = withContext(Dispatchers.IO) {
        lock.withLock {
            val ok = if (!enable) disableOutcomeHints() else notebook?.enabled == true &&
                runCatching {
                    val file = outcomeConsent ?: error("Not ready")
                    FileOutputStream(file).use { out -> out.write('1'.code); out.fd.sync() }
                    outcomeHintsEnabled = true
                    true
                }.getOrDefault(false)
            publish(!ok)
        }
    }

    /** A detected final result is an offer only: never train/save from an OCR guess. */
    fun offerOutcome(hint: MatchOutcomeReader.Hint, draft: SavedDraft) {
        scope.launch {
            lock.withLock {
                if (!outcomeHintsEnabled || notebook?.enabled != true || draft.timeMs != hint.timeMs ||
                    draft.signature != hint.signature || notebook?.get(draft.timeMs) != null) return@withLock
                val own = hint.ownKey?.takeIf { it in draft.blue }
                if (hint.timeMs !in outcomeHints) {
                    outcomeHints[hint.timeMs] = hint.copy(ownKey = own)
                    while (outcomeHints.size > DraftArchive.MAX) outcomeHints.remove(outcomeHints.keys.first())
                    publish()
                }
            }
        }
    }

    suspend fun dismissOutcome(timeMs: Long) = withContext(Dispatchers.IO) {
        lock.withLock { if (outcomeHints.remove(timeMs) != null) publish() }
    }

    /** The user selects which allied brawler THEY played and their result. Never infer it. */
    suspend fun record(draft: SavedDraft, key: String, outcome: PersonalMatchNotebook.Outcome) = withContext(Dispatchers.IO) {
        lock.withLock {
            val canonical = BrawlerCatalog.canonicalKey(key)
            val valid = canonical in draft.blue.map(BrawlerCatalog::canonicalKey) &&
                MapCatalog.mapForKey(draft.mapKey) != null
            val ok = valid && notebook?.put(draft.timeMs, canonical, draft.mapKey, outcome) == true
            if (ok) outcomeHints.remove(draft.timeMs)
            publish(!ok)
        }
    }

    suspend fun remove(timeMs: Long) = withContext(Dispatchers.IO) {
        lock.withLock { outcomeHints.remove(timeMs); publish(notebook?.delete(timeMs) == false) }
    }
    fun archiveDeleted(timeMs: Long) {
        if (notebook?.enabled != true) return
        scope.launch { remove(timeMs) }
    }
    suspend fun clear() = withContext(Dispatchers.IO) {
        lock.withLock { outcomeHints.clear(); publish(notebook?.clear() == false) }
    }

    private fun publish(failed: Boolean = false) {
        val current = notebook
        val stats = current?.stats().orEmpty()
        _state.value = ViewState(current != null, current?.enabled == true, stats, _state.value.revision + 1, failed,
            outcomeHintsEnabled && current?.enabled == true, outcomeHints.toMap())
        onScores(stats.mapValues { it.value.familiarity }.filterValues { it > 0.0 })
    }
}
