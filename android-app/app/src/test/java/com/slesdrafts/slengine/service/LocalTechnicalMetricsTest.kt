package com.slesdrafts.slengine.service

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LocalTechnicalMetricsTest {
    @get:Rule val directory = TemporaryFolder()
    private val kind = LocalTechnicalMetrics.Metric.ANALYZER

    @Test fun disabledByDefaultAndNoWritesWhenNotConsented() {
        val m = LocalTechnicalMetrics(directory.root)
        assertFalse(m.enabled)
        repeat(100) { m.record(kind, it.toLong()) }
        assertEquals(0, m.summary(kind).samples)
        assertTrue(m.flush())
        assertTrue(directory.root.listFiles()!!.isEmpty())
    }

    @Test fun optInIsDurableAndRecordIsOnlyInMemoryUntilExplicitFlush() {
        val m = LocalTechnicalMetrics(directory.root)
        assertTrue(m.setEnabled(true))
        assertTrue(m.enabled)
        val file = directory.root.listFiles()!!.single()
        val initial = file.readBytes()
        for(i in 1L..20L) m.record(kind, i)
        assertArrayEquals(initial, file.readBytes())
        assertEquals(LocalTechnicalMetrics.Summary(20, LocalTechnicalMetrics.Range(10,10),
            LocalTechnicalMetrics.Range(19,19), false), m.summary(kind))
        assertTrue(m.flush())
        assertEquals(initial.size, file.length().toInt())
        assertFalse(LocalTechnicalMetrics(directory.root).enabled) // the file alone does not grant consent
        val restored = LocalTechnicalMetrics(directory.root, restoreConsent = true)
        assertTrue(restored.enabled)
        assertEquals(m.summary(kind), restored.summary(kind))
        assertEquals(0, restored.summary(LocalTechnicalMetrics.Metric.FRAME_TO_CURRENT_ANSWER).samples)
    }

    @Test fun fileContainsOnlyFixedAggregateCountsAndNoEventSequence() {
        val aDir = directory.newFolder("a")
        val bDir = directory.newFolder("b")
        val a = LocalTechnicalMetrics(aDir)
        val b = LocalTechnicalMetrics(bDir)
        assertTrue(a.setEnabled(true))
        assertTrue(b.setEnabled(true))
        for (v in listOf(100L, 511L, 14000L, 60001L, 112L)) a.record(kind,v)
        for (v in listOf(114L, 69999L, 14150L, 510L, 104L)) b.record(kind,v)
        assertTrue(a.flush())
        assertTrue(b.flush())
        assertArrayEquals(aDir.listFiles()!!.single().readBytes(), bDir.listFiles()!!.single().readBytes())
    }

    @Test fun boundedQuantilesRespectBucketIntervalsAndOverflow() {
        val m = LocalTechnicalMetrics(directory.root)
        assertTrue(m.setEnabled(true))
        m.record(kind, -1)
        repeat(10) { m.record(kind, 107) }
        repeat(8) { m.record(kind, 1234) }
        repeat(2) { m.record(kind, Long.MAX_VALUE) }
        val s = m.summary(kind)
        assertEquals(20, s.samples)
        assertEquals(LocalTechnicalMetrics.Range(105,109), s.p50)
        assertEquals(LocalTechnicalMetrics.Range(60000,null), s.p95)
        val other = LocalTechnicalMetrics.Metric.RETAINED_FIRST_ANSWER
        m.record(other, 19)
        assertEquals(LocalTechnicalMetrics.Range(19,19), m.summary(other).p50)
        assertNull(m.summary(other).p95)
    }

    @Test fun clearKeepsOptInAndDisableErasesAllRecords() {
        val m = LocalTechnicalMetrics(directory.root)
        assertTrue(m.setEnabled(true))
        m.record(kind, 20)
        assertTrue(m.flush())
        assertTrue(m.clear())
        val cleared = LocalTechnicalMetrics(directory.root, restoreConsent = true)
        assertTrue(cleared.enabled)
        assertEquals(0, cleared.summary(kind).samples)
        assertTrue(cleared.setEnabled(false))
        assertFalse(cleared.enabled)
        cleared.record(kind, 99)
        assertTrue(cleared.flush())
        assertFalse(LocalTechnicalMetrics(directory.root, restoreConsent = true).enabled)
        assertTrue(directory.root.listFiles()!!.isEmpty())
    }

    @Test fun corruptOrMissingDirectoryDoesNotSilentlyEnable() {
        val m = LocalTechnicalMetrics(directory.root)
        assertTrue(m.setEnabled(true))
        val file = directory.root.listFiles()!!.single()
        val original = file.readBytes()
        // Wrong header but exact file length; consent is never recovered from a corrupt file.
        original[0] = 0
        file.writeBytes(original)
        val failed = LocalTechnicalMetrics(directory.root, restoreConsent = true)
        assertFalse(failed.enabled)
        failed.record(kind, 25)
        assertEquals(0, failed.summary(kind).samples)
        assertTrue(failed.setEnabled(false))
        val missing = directory.root.resolve("not-created")
        val noDir = LocalTechnicalMetrics(missing)
        assertFalse(noDir.setEnabled(true))
        assertFalse(noDir.enabled)
        assertFalse(missing.exists())
    }
}
