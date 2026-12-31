package com.slesdrafts.slengine.engine

import com.slesdrafts.slengine.model.OverlayStyle
import com.slesdrafts.slengine.model.PickGrade
import com.slesdrafts.slengine.model.PickHistoryEntry
import com.slesdrafts.slengine.model.SlengineSettings
import com.slesdrafts.slengine.model.TeamColor
import com.slesdrafts.slengine.service.HudPosition
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LocalBackupTest {
    @get:Rule val temp = TemporaryFolder()
    private val style = OverlayStyle.FROST
    private val draft = SavedDraft(123456L, "GEMFORT", "Gem Fort", "GEMGRAB", TeamColor.BLUE,
        listOf("RICO","MAX","COLT"), listOf("LOU","BO","NITA"), listOf("PIPER"), listOf("PIPER"), emptyList(),
        62, listOf(PickHistoryEntry("RICO", TeamColor.BLUE, 1, PickGrade.BEST, 1, 0.4, null, 0.0, .62)))
    private val data = LocalBackup.Data(
        SlengineSettings(overlayStyle = style, lang = "uk", english = true, tapThrough = false, autoTapThrough = false,
            tapFade = 47, hideInMatch = true, favoriteBrawlerKeys = listOf("RICO","COLT"), lessComfortableKeys = listOf("BO")),
        listOf(draft), setOf("RICO"), mapOf(style.scaleKey to OverlayStyle.MIN_SCALE, HudPosition.key(style, true, "x") to .72f,
            HudPosition.key(style, true, "y") to 0f), false
    )

    @Test fun manualFileRoundTripsSettingsHistoryComfortAndOverlay() {
        val bytes = LocalBackup.encode(data)
        val restored = LocalBackup.read(bytes.inputStream())
        assertEquals(data, restored)
        assertFalse(String(bytes).contains("accountTag"))
        assertFalse(String(bytes).contains("notebook"))
        assertFalse(String(bytes).contains("daily_until"))
    }

    @Test fun optionalNotebookRetainsOldAndCurrentRowsOnlyOnExplicitSelection() {
        val source = PersonalMatchNotebook(temp.newFolder("source"))
        assertTrue(source.setEnabled(true))
        assertTrue(source.put(draft.timeMs, "RICO", draft.mapKey, PersonalMatchNotebook.Outcome.WIN))
        assertTrue(source.put(654321L, "MAX", "GEMFORT", PersonalMatchNotebook.Outcome.LOSS))
        val withNotes = data.copy(notebook = source.portable())
        val decoded = LocalBackup.decode(LocalBackup.encode(withNotes))
        val root = temp.newFolder("destination")
        val dest = PersonalMatchNotebook(root)
        assertFalse(dest.enabled)
        assertNull(dest.get(draft.timeMs))
        assertTrue(dest.restorePortable(decoded.notebook!!))
        assertEquals(source.stats(), dest.stats())
        assertEquals(source.get(draft.timeMs), PersonalMatchNotebook(root).get(draft.timeMs))
        assertEquals(source.get(654321L), dest.get(654321L))
        assertTrue(dest.setEnabled(false))
        assertFalse(PersonalMatchNotebook(root).enabled)
    }

    @Test fun malformedNotebookNeverReplacesAnExistingLocalRecord() {
        val notebook = PersonalMatchNotebook(temp.newFolder())
        assertTrue(notebook.setEnabled(true))
        assertTrue(notebook.put(draft.timeMs, "RICO", draft.mapKey, PersonalMatchNotebook.Outcome.WIN))
        val before = notebook.portable()!!
        val malformed = before.copy(saltHex = "bad")
        assertFalse(notebook.restorePortable(malformed))
        assertEquals(before, notebook.portable())
        assertEquals(PersonalMatchNotebook.Outcome.WIN, notebook.get(draft.timeMs)?.outcome)
    }

    private fun invalid(change: (JSONObject) -> Unit) {
        val obj = JSONObject(String(LocalBackup.encode(data), Charsets.UTF_8))
        change(obj)
        assertTrue(runCatching { LocalBackup.decode(obj.toString().toByteArray()) }.isFailure)
    }

    @Test fun untrustedDocumentCannotChangePermissionsSecretsOrServerLimits() {
        invalid { it.put("daily_until", 0) }
        invalid { it.getJSONObject("settings").put("token", "secret") }
        invalid { it.getJSONObject("settings").put("tapThrough", "false") }
        invalid { it.getJSONObject("hud").put("path/../token", 0) }
        invalid { it.getJSONObject("settings").put("tapFade", 0) }
        invalid { it.put("version", 99) }
    }

    @Test fun malformedHistoryAndBrokenDocumentsAreRejected() {
        invalid { it.getJSONArray("drafts").getJSONObject(0).put("p", 101) }
        invalid { it.getJSONArray("drafts").getJSONObject(0).put("t", -1) }
        invalid { it.getJSONObject("hud").put(style.scaleKey, 200) }
        assertTrue(runCatching { LocalBackup.read(ByteArray(LocalBackup.MAX_BYTES + 1).inputStream()) }.isFailure)
        assertTrue(runCatching { LocalBackup.decode("[".repeat(2000).toByteArray()) }.isFailure)
        assertTrue(runCatching { LocalBackup.decode(LocalBackup.encode(data) + "garbage".toByteArray()) }.isFailure)
    }
}
