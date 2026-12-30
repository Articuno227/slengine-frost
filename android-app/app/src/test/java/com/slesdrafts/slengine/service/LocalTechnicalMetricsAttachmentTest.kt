package com.slesdrafts.slengine.service

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LocalTechnicalMetricsAttachmentTest {
    @get:Rule val directory = TemporaryFolder()

    @Test fun sampledDiagnosticsStillRunButAggregateRequiresOptInAndExplicitFlush() {
        val diag = DraftDiagnostics(capacity = 4, sampleEvery = 2)
        val metrics = LocalTechnicalMetrics(directory.root)
        val analyzer = LocalTechnicalMetrics.Metric.ANALYZER
        val frame = LocalTechnicalMetrics.Metric.FRAME_TO_ANALYSIS
        diag.attachTechnicalMetrics(metrics)
        var run = diag.start(100)
        diag.analysis(run, 110, 115, 120, true, false)
        assertEquals(0, metrics.summary(analyzer).samples)
        assertTrue(directory.root.listFiles()!!.isEmpty())

        assertTrue(metrics.setEnabled(true))
        val initial = directory.root.listFiles()!!.single().readBytes()
        diag.analysis(run, 130, 135, 143, true, false) // second eligible frame is not sampled
        diag.analysis(run, 150, 155, 165, true, false)
        diag.analysis(run, 170, 174, 190, false, false) // not draft
        diag.analysis(run, 200, 204, 212, true, true) // flash
        diag.analysis(run, 220, 219, 230, true, false) // invalid times
        diag.stop(run, 240)
        assertEquals(1, metrics.summary(analyzer).samples)
        assertEquals(LocalTechnicalMetrics.Range(10, 10), metrics.summary(analyzer).p50)
        assertEquals(LocalTechnicalMetrics.Range(15, 15), metrics.summary(frame).p50)
        assertArrayEquals(initial, directory.root.listFiles()!!.single().readBytes())
        run = diag.start(300)
        diag.analysis(run, 310, 313, 333, true, false)
        diag.stop(run, 350)
        assertEquals(2, metrics.summary(analyzer).samples) // same opted-in store, two sessions
        assertTrue(metrics.flush())
        assertEquals(metrics.summary(analyzer), LocalTechnicalMetrics(directory.root, true).summary(analyzer))
        assertTrue(metrics.setEnabled(false))
        run = diag.start(400)
        diag.analysis(run, 410, 413, 433, true, false)
        assertEquals(0, metrics.summary(analyzer).samples)
        assertTrue(directory.root.listFiles()!!.isEmpty())
    }
}
