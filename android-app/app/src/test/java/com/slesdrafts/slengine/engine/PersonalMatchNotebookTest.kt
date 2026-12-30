package com.slesdrafts.slengine.engine

import com.slesdrafts.slengine.engine.PersonalMatchNotebook.Outcome
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PersonalMatchNotebookTest {
    @get:Rule val directory = TemporaryFolder()

    @Test fun freshOffAndExplicitManualResultCanBeCorrectedOrRemoved() {
        val notes = PersonalMatchNotebook(directory.root)
        assertFalse(notes.enabled)
        assertFalse(notes.put(12345678901, "RICO", "GEMFORT", Outcome.WIN))
        assertTrue(directory.root.listFiles()!!.isEmpty())
        assertTrue(notes.setEnabled(true))
        assertTrue(notes.put(12345678901, "RICO", "GEMFORT", Outcome.WIN))
        assertTrue(notes.put(12345678901, "RICO", "GEMFORT", Outcome.WIN))
        assertEquals(1, notes.stats().getValue("RICO").wins)
        assertTrue(notes.put(12345678901, "RICO", "GEMFORT", Outcome.LOSS))
        assertEquals(PersonalMatchNotebook.Stats(0,1,0), notes.stats().getValue("RICO"))
        val reopened = PersonalMatchNotebook(directory.root)
        assertEquals(Outcome.LOSS, reopened.get(12345678901)?.outcome)
        assertTrue(reopened.delete(12345678901))
        assertTrue(reopened.stats().isEmpty())
        assertTrue(reopened.setEnabled(false))
        assertTrue(directory.root.listFiles()!!.isEmpty())
        assertFalse(PersonalMatchNotebook(directory.root).enabled)
    }

    @Test fun boundedPositiveSignalIsNeutralWithoutEvidence() {
        val notes = PersonalMatchNotebook(directory.root)
        assertTrue(notes.setEnabled(true))
        repeat(7) { assertTrue(notes.put(it+1L, "RICO", "GEMFORT", Outcome.WIN)) }
        assertEquals(0.0, notes.stats().getValue("RICO").familiarity, 0.0)
        assertTrue(notes.put(8, "RICO", "GEMFORT", Outcome.WIN))
        assertTrue(notes.stats().getValue("RICO").familiarity in 0.001..0.99)
        repeat(140) { assertTrue(notes.put(it+20L, "LOU", "GEMFORT", Outcome.LOSS)) }
        assertEquals(PersonalMatchNotebook.MAX, notes.stats().getValue("LOU").samples)
        assertEquals(0.0, notes.stats().getValue("LOU").familiarity, 0.0)
        assertTrue(notes.clear())
        assertTrue(notes.stats().isEmpty())
        assertTrue(notes.enabled)
    }
}
