package com.slesdrafts.slengine.engine

import com.slesdrafts.slengine.model.MapCatalog
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class ManualDraftDataTest {
    @Test fun eachExplicitSourceHasExactlyOneRequestAndNoRetry() = runBlocking {
        for (source in DraftDataSource.entries) {
            val calls = mutableListOf<String>()
            var applied = 0
            assertTrue(ManualDraftData.requestOnce(source, { url -> calls += url; "data" }, { body ->
                assertEquals("data", body); applied++; true
            }))
            assertEquals(listOf(source.url), calls)
            assertEquals(1, applied)
            calls.clear()
            assertFalse(ManualDraftData.requestOnce(source, { url -> calls += url; null }, {
                error("A failed fetch must not replace cached data")
            }))
            assertEquals(listOf(source.url), calls)
            calls.clear()
            assertFalse(ManualDraftData.requestOnce(source, { url -> calls += url; "bad" }, { false }))
            assertEquals(listOf(source.url), calls)
        }
    }

    @Test fun invalidCatalogDoesNotReplaceExistingMaps() {
        val original = MapCatalog.maps
        try {
            assertFalse(MapCatalog.loadCatalogJson("""{"ok":true,"ranked":{"maps":[]}}"""))
            assertEquals(original, MapCatalog.maps)
            assertTrue(MapCatalog.loadCatalogJson("""{"ok":true,"ranked":{"maps":[{"k":"HIDEOUT","name":"Hideout","mo":"BOUNTY","n":5}]}}"""))
            assertEquals("HIDEOUT", MapCatalog.maps.single().key)
            assertFalse(MapCatalog.loadCatalogJson("bad"))
            assertEquals("HIDEOUT", MapCatalog.maps.single().key)
        } finally {
            MapCatalog.update(original)
        }
    }

    @Test fun commonHttpClientDoesNotAutomaticallyRetryConnections() {
        assertFalse(SlesdraftsApp.clientBuilder().build().retryOnConnectionFailure)
    }
}
