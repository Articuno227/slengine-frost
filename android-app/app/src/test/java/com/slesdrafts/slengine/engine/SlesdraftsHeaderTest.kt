package com.slesdrafts.slengine.engine

import okhttp3.Request
import org.junit.Assert.*
import org.junit.Test

class SlesdraftsHeaderTest {
    @Test fun tagIsAlwaysFrostAndAcceptsOnlyAllowedVersionCharacters() {
        assertEquals("android-frost/0+0", SlesdraftsApp.appTag(null, 0))
        assertEquals("android-frost/1.4-Preview2+143", SlesdraftsApp.appTag("1.4-Preview2", 143))
        assertEquals("android-frost/0+0", SlesdraftsApp.appTag("", -1))
        for (name in listOf("v1_4", "1.4 β", "!?/ 6", "1.4\r\nX-Test: bad")) {
            assertTrue(name, Regex("android-frost/[0-9][A-Za-z0-9.-]*\\+[0-9]+").matches(SlesdraftsApp.appTag(name, 1)))
        }
    }

    @Test fun everyRedirectExchangeGetsHeaderOnlyForActualSlesdraftsHost() {
        val beforeName = SlesdraftsApp.versionName
        val beforeCode = SlesdraftsApp.versionCode
        try {
            SlesdraftsApp.setVersion("1.4", 143)
            val first = Request.Builder().url("https://slesdrafts.com/img/brawler/a.png")
                .header("x-sd-app", "android/1.3+142").build()
            val tagged = SlesdraftsApp.requestForHost(first)
            assertEquals("android-frost/1.4+143", tagged.header("x-sd-app"))
            assertEquals("GET", tagged.method)
            // A follow-up Request can retain an arbitrary custom header from the previous hop.
            val external = SlesdraftsApp.requestForHost(tagged.newBuilder().url("https://cdn.brawlify.com/a.png").build())
            assertNull(external.header("x-sd-app"))
            val returning = SlesdraftsApp.requestForHost(external.newBuilder().url("https://img.slesdrafts.com/a.png").build())
            assertEquals("android-frost/1.4+143", returning.header("x-sd-app"))
            val lookalike = SlesdraftsApp.requestForHost(returning.newBuilder().url("https://slesdrafts.com.example.org/a.png").build())
            assertNull(lookalike.header("x-sd-app"))
            // An absolute DNS name is still the same destination, not a limit workaround.
            val absolute = SlesdraftsApp.requestForHost(lookalike.newBuilder().url("https://slesdrafts.com./a.png").build())
            assertEquals("android-frost/1.4+143", absolute.header("x-sd-app"))
        } finally {
            SlesdraftsApp.setVersion(beforeName, beforeCode)
        }
    }
}
