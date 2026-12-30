package com.slesdrafts.slengine

import android.app.Application
import com.slesdrafts.slengine.engine.SlengineSessionStore
import com.slesdrafts.slengine.engine.SlesdraftsApp

class SlengineApplication : Application(), coil.ImageLoaderFactory {
    override fun newImageLoader() = com.slesdrafts.slengine.service.PictureStore.loader(this)

    override fun onCreate() {
        super.onCreate()
        val serverLimits = getSharedPreferences("slengine_server_limit", MODE_PRIVATE)
        SlesdraftsApp.restoreDailyLimit(serverLimits.getLong("daily_until", 0L)) { until ->
            // A stop must survive an immediate process exit. This write is rare (429 only).
            serverLimits.edit().putLong("daily_until", until).commit()
        }
        SlesdraftsApp.restorePause(serverLimits.getLong("pause_until", 0L)) { until ->
            serverLimits.edit().putLong("pause_until", until).commit()
        }
        SlengineSessionStore.init(this)
        com.slesdrafts.slengine.update.AppUpdater.init(this)
        com.slesdrafts.slengine.relay.MirrorRelay.restore(this)
    }
}
