package com.slesdrafts.slengine.service

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Optional aggregate of local processing durations. Instantiate once with the application's
 * noBackupFilesDir (not an external/shared/backup directory). Off unless explicitly enabled;
 * pass restoreConsent=true only from a separately persisted explicit consent switch.
 * disabling deletes the aggregate. No event log, identities, device details, dates, precise
 * timestamps, board metadata, screenshot data, or networking. Each duration becomes only a
 * bounded histogram count. Keep recording in memory; call [flush] off the capture/main thread
 * on Live stop or when explicitly requested. The file is written only by an opted-in instance.
 */
internal class LocalTechnicalMetrics(noBackupDir: File, restoreConsent: Boolean = false) {
    enum class Metric {
        ANALYZER, FRAME_TO_ANALYSIS, FRAME_TO_HANDLER, FRAME_TO_CURRENT_ANSWER,
        HANDLER_TO_CURRENT_ANSWER, LOCAL_FIRST_ANSWER, EVALUATED_FIRST_ANSWER, RETAINED_FIRST_ANSWER
    }

    /** Inclusive bounds in milliseconds. A missing upper bound represents an overflow bucket. */
    data class Range(val lowerMs: Int, val upperMs: Int?)
    data class Summary(val samples: Int, val p50: Range?, val p95: Range?, val saturated: Boolean)

    // Fixed paths in an app-private directory; temporary files are never read for consent.
    private val file = File(noBackupDir, "frost-technical-metrics-v1.bin")
    private val temp = File(noBackupDir, "frost-technical-metrics-v1.tmp")
    private val bins = Array(Metric.entries.size) { IntArray(LOWER.size) }
    private val totals = IntArray(Metric.entries.size)
    private var dirty = false
    private var active = restoreConsent && readExisting()

    @get:Synchronized
    val enabled: Boolean get() = active

    /** Enablement is durable only after the empty aggregate is saved. Disabling clears all data.
     * False means the disk operation failed; the caller should communicate this, never claim saved.
     * On a failed disable collection is stopped immediately even if disk deletion failed. */
    @Synchronized fun setEnabled(enable: Boolean): Boolean {
        if (!enable) {
            active = false
            clearMemory()
            val saved = remove(file)
            val staged = remove(temp)
            return saved && staged
        }
        if (active) return true
        clearMemory()
        active = writeAggregate()
        dirty = false
        return active
    }

    /** Reject invalid duration values. Overflow is explicit; no exact sample is retained. */
    @Synchronized fun record(metric: Metric, durationMs: Long) {
        if (!active || durationMs < 0) return
        val id = metric.ordinal
        if (totals[id] >= MAX_SAMPLES) return
        val bucket = bucket(durationMs)
        bins[id][bucket]++
        totals[id]++
        dirty = true
    }

    /** Flush only the aggregate counts of opted-in recording, no per-sample I/O. */
    @Synchronized fun flush(): Boolean {
        if (!active || !dirty) return true
        if (!writeAggregate()) return false
        dirty = false
        return true
    }

    /** Clear persisted and in-memory observations. While enabled keep an empty opt-in marker. */
    @Synchronized fun clear(): Boolean {
        clearMemory()
        if (active) {
            dirty = true
            return flush()
        }
        val saved = remove(file)
        val staged = remove(temp)
        return saved && staged
    }

    @Synchronized fun summary(metric: Metric): Summary {
        val id = metric.ordinal
        val n = totals[id]
        fun quantile(percent: Int): Range? {
            if (n == 0) return null
            val rank = (n.toLong() * percent + 99L) / 100L
            var cumulative = 0L
            for (i in bins[id].indices) {
                cumulative += bins[id][i]
                if (cumulative >= rank) return Range(LOWER[i], LOWER.getOrNull(i + 1)?.minus(1))
            }
            return null
        }
        return Summary(n, quantile(50), if (n >= 20) quantile(95) else null, n >= MAX_SAMPLES)
    }

    private fun clearMemory() {
        bins.forEach { it.fill(0) }
        totals.fill(0)
        dirty = false
    }

    private fun readExisting(): Boolean {
        if (!file.isFile || file.length() != FILE_SIZE) return false
        val valid = runCatching {
            DataInputStream(file.inputStream().buffered()).use { input ->
                check(input.readInt() == MAGIC && input.readInt() == VERSION)
                check(input.readInt() == Metric.entries.size && input.readInt() == LOWER.size)
                for (id in bins.indices) {
                    var n = 0L
                    for (i in LOWER.indices) {
                        val value = input.readInt()
                        check(value >= 0)
                        bins[id][i] = value
                        n += value
                    }
                    check(n <= MAX_SAMPLES)
                    totals[id] = n.toInt()
                }
                check(input.read() == -1)
            }
        }.isSuccess
        if (!valid) clearMemory()
        return valid
    }

    private fun writeAggregate(): Boolean {
        val written = runCatching {
            check(file.parentFile?.isDirectory == true)
            FileOutputStream(temp).use { stream ->
                val output = DataOutputStream(stream.buffered())
                output.writeInt(MAGIC)
                output.writeInt(VERSION)
                output.writeInt(Metric.entries.size)
                output.writeInt(LOWER.size)
                for (metric in bins) for (count in metric) output.writeInt(count)
                output.flush()
                stream.fd.sync()
            }
            // minSdk=26 supports java.nio.file. If atomic replacement is not supported, fail
            // without trusting a partial opt-in marker or replacing the last valid aggregate.
            Files.move(temp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        }.isSuccess
        if (!written) remove(temp)
        return written
    }

    private fun remove(target: File): Boolean = runCatching { !target.exists() || target.delete() }.getOrDefault(false)

    private fun bucket(ms: Long): Int {
        // Search for the last lower bound <= duration without converting large Longs to Ints.
        var lo = 0
        var hi = LOWER.lastIndex
        while (lo < hi) {
            val mid = (lo + hi + 1) / 2
            if (LOWER[mid] <= ms) lo = mid else hi = mid - 1
        }
        return lo
    }

    private companion object {
        const val MAGIC = 0x46544d31 // FTM1
        const val VERSION = 1
        const val MAX_SAMPLES = 1_000_000_000
        // 1 ms through 99, 5 ms through 999, 20 ms through 9999,
        // 200 ms through 59999, and an explicit >=60000 ms bucket.
        val LOWER = ((0..99).toList() + (100..995 step 5).toList() +
            (1000..9980 step 20).toList() + (10000..59800 step 200).toList() + 60000).toIntArray()
        val FILE_SIZE = 16L + 4L * Metric.entries.size * LOWER.size
    }
}
