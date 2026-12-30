package com.slesdrafts.slengine.engine

import android.app.Application
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class AccountFamiliarityParseTest {
    @Test fun profileTrophiesMissingMalformedAndZeroAreNotConflated() {
        val json = """{"name":"Synthetic","brawlers":[
            {"name":"SHELLY","trophies":0},{"name":"EL PRIMO","trophies":700},
            {"name":"COLT"},{"name":"NITA","trophies":null},{"name":"BO","trophies":-1},
            {"name":"FRANK","trophies":5.5},{"name":"BULL","trophies":"unknown"},
            {"name":"BARLEY","trophies":2147483648}]}"""
        val account = AccountEloService.parseAccount(JSONObject(json), "TEST", 1L)
        assertEquals(mapOf("SHELLY" to 0, "ELPRIMO" to 700), account.brawlerTrophies)
        assertEquals(8, account.brawlerPowers.size)
        assertEquals(1, account.familiarity.observedBrawlerCount)
        assertFalse(account.familiarity.hasEvidence(1L))
    }

}
