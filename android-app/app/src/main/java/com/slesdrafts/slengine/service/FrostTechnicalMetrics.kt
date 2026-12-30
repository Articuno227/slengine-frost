package com.slesdrafts.slengine.service

import android.content.Context
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Consent and aggregate both stay in noBackupFilesDir; this is never a telemetry client. */
internal object FrostTechnicalMetrics {
    data class ViewState(
        val ready: Boolean = false, val enabled: Boolean = false,
        val analysis: LocalTechnicalMetrics.Summary? = null,
        val answer: LocalTechnicalMetrics.Summary? = null,
        val failed: Boolean = false
    )
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()
    private val _state = MutableStateFlow(ViewState())
    val state = _state.asStateFlow()
    @Volatile private var store: LocalTechnicalMetrics? = null
    private lateinit var consent: File

    fun init(context: Context) {
        val app = context.applicationContext
        if (store != null) return
        scope.launch {
            lock.withLock {
                if (store != null) return@withLock
                consent = File(app.noBackupFilesDir, "frost-technical-consent-v1")
                val allowed = runCatching { consent.isFile && consent.length() == 1L && consent.readText() == "1" }.getOrDefault(false)
                val metrics = LocalTechnicalMetrics(app.noBackupFilesDir, restoreConsent = allowed)
                store = metrics
                DraftDiagnostics.live.attachTechnicalMetrics(metrics.takeIf { it.enabled })
                publish()
            }
        }
    }

    suspend fun setEnabled(enable: Boolean) = withContext(Dispatchers.IO) {
        lock.withLock {
            val metrics = store ?: return@withLock
            if (enable) {
                val ready = metrics.setEnabled(true)
                val saved = ready && runCatching {
                    FileOutputStream(consent).use { stream -> stream.write('1'.code); stream.fd.sync() }
                    true
                }.getOrDefault(false)
                if (!saved) {
                    metrics.setEnabled(false)
                    runCatching { consent.delete() }
                }
                DraftDiagnostics.live.attachTechnicalMetrics(metrics.takeIf { it.enabled })
                publish(!saved)
            } else {
                DraftDiagnostics.live.attachTechnicalMetrics(null)
                // Revoke consent first; a later restart must never resume without it.
                val revoked = runCatching { !consent.exists() || consent.delete() }.getOrDefault(false)
                val erased = metrics.setEnabled(false)
                publish(!revoked || !erased)
            }
        }
    }

    suspend fun clear() = withContext(Dispatchers.IO) {
        lock.withLock { publish(store?.clear() == false) }
    }

    fun onLiveStopped() {
        if (store?.enabled != true) return
        scope.launch { lock.withLock { publish(store?.flush() == false) } }
    }

    suspend fun refresh() = withContext(Dispatchers.IO) {
        lock.withLock { publish(store?.flush() == false) }
    }

    private fun publish(failed: Boolean = false) {
        val metrics = store
        _state.value = ViewState(metrics != null, metrics?.enabled == true,
            metrics?.summary(LocalTechnicalMetrics.Metric.FRAME_TO_ANALYSIS),
            metrics?.summary(LocalTechnicalMetrics.Metric.FRAME_TO_CURRENT_ANSWER), failed)
    }
}
