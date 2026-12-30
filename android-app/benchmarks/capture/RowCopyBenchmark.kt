package com.slesdrafts.slengine.benchmark

import com.slesdrafts.slengine.service.CaptureWatch
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.system.measureNanoTime

/**
 * Desktop JVM comparison of the unpadded-last-row fallback, not Android or end-to-end latency.
 * From android-app: kotlinc app/src/main/java/com/slesdrafts/slengine/service/CaptureWatch.kt \
 *     benchmarks/capture/RowCopyBenchmark.kt -include-runtime -d /tmp/capture.jar
 *     java -Xms128m -Xmx256m -jar /tmp/capture.jar
 */
private fun previous(from: ByteBuffer, rowStride: Int, w: Int, h: Int, to: IntArray) {
    val b = from.duplicate().order(ByteOrder.LITTLE_ENDIAN)
    val base = from.position()
    for (y in 0 until h) for (x in 0 until w) {
        val at = base + y * rowStride + x * 4
        if (at + 4 > b.limit()) return
        val v = b.getInt(at)
        to[y * w + x] = (v and 0xFF00FF00.toInt()) or ((v and 255) shl 16) or ((v shr 16) and 255)
    }
}

private fun summary(label: String, nanos: LongArray) {
    val sorted = nanos.sorted()
    println("$label p50=%.3fms p95=%.3fms".format(sorted[sorted.size / 2] / 1e6, sorted[(sorted.size * .95).toInt() - 1] / 1e6))
}

fun main() {
    val w = 1488
    val h = 670
    val stride = w * 4 + 64
    val from = ByteBuffer.allocateDirect((h - 1) * stride + w * 4)
    val bytes = ByteArray(from.capacity()).also(java.util.Random(7)::nextBytes)
    from.put(bytes).rewind()
    val baseline = IntArray(w * h)
    val scratch = IntArray(w * h)
    repeat(100) {
        previous(from, stride, w, h, baseline)
        CaptureWatch.copyRows(from, stride, 4, w, h, scratch)
    }
    check(baseline.contentEquals(scratch))
    val old = LongArray(200)
    val new = LongArray(200)
    repeat(old.size) { i ->
        fun p() { old[i] = measureNanoTime { previous(from, stride, w, h, baseline) } }
        fun n() { new[i] = measureNanoTime { CaptureWatch.copyRows(from, stride, 4, w, h, scratch) } }
        if (i % 2 == 0) { p(); n() } else { n(); p() }
    }
    check(baseline.contentEquals(scratch))
    summary("old row copy, reused destination (isolates copy speed)", old)
    summary("new bulk copy, reused destination", new)
    println("Equal pixels: ${scratch.size}; former per-frame transient bytes avoided: ${scratch.size * 4}")
}
