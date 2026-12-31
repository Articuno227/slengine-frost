package com.slesdrafts.slengine.ui

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.slesdrafts.slengine.engine.DraftArchive
import com.slesdrafts.slengine.engine.LocalBackup
import com.slesdrafts.slengine.engine.LocalBackupPreferences
import com.slesdrafts.slengine.engine.SettingsJson
import com.slesdrafts.slengine.model.OverlayStyle
import com.slesdrafts.slengine.model.SlengineSettings
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class LocalBackupPreferencesTest {
    @Test fun restoreChangesOnlyOwnedFieldsAndCanRollBack() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        fun prefs(name: String) = context.getSharedPreferences(name, Context.MODE_PRIVATE)
        val settings = prefs("slengine_settings")
        val old = SlengineSettings(english = true, tapFade = 55)
        settings.edit().putString("json", SettingsJson.encode(old).toString()).putString("unrelated", "keep").commit()
        val archive = prefs("slengine_archive")
        archive.edit().putStringSet("comfort", setOf("PIPER")).commit()
        val hud = prefs("slengine_hud")
        hud.edit().putFloat(OverlayStyle.KLASSISCH.scaleKey, 1f).putString("other", "keep").commit()
        prefs("slengine_server_limit").edit().putLong("daily_until", 123456789L).commit()
        prefs("slengine_account").edit().putString("profile", "keep").commit()
        val data = LocalBackup.Data(old.copy(tapFade = 40, overlayStyle = OverlayStyle.FROST),
            emptyList(), setOf("RICO"), mapOf(OverlayStyle.FROST.scaleKey to .9f), false)
        val write = LocalBackupPreferences.prepare(context, LocalBackup.decode(LocalBackup.encode(data)))
        assertTrue(write.apply())
        assertEquals(data.settings, SettingsJson.decode(JSONObject(settings.getString("json", "")!!)))
        assertEquals(setOf("RICO"), DraftArchive(archive).comfortKeys)
        assertEquals(.9f, hud.getFloat(OverlayStyle.FROST.scaleKey, 0f), .001f)
        assertFalse(hud.contains(OverlayStyle.KLASSISCH.scaleKey))
        assertEquals("keep", hud.getString("other", null))
        assertEquals("keep", settings.getString("unrelated", null))
        assertEquals(123456789L, prefs("slengine_server_limit").getLong("daily_until", 0L))
        assertEquals("keep", prefs("slengine_account").getString("profile", null))
        assertTrue(write.rollback())
        assertEquals(old, SettingsJson.decode(JSONObject(settings.getString("json", "")!!)))
        assertEquals(setOf("PIPER"), DraftArchive(archive).comfortKeys)
        assertEquals(1f, hud.getFloat(OverlayStyle.KLASSISCH.scaleKey, 0f), .001f)
        assertFalse(hud.contains(OverlayStyle.FROST.scaleKey))
    }
}
