package com.slesdrafts.slengine.update

import android.app.Application
import android.content.Intent
import android.content.pm.PackageInstaller
import com.slesdrafts.slengine.engine.SlengineSessionStore
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Every new attempt clears the last one, and Android calls that one "aborted": this is no answer to the new attempt. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class UpdateAnswerTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val step get() = SlengineSessionStore.state.value.update?.step

    @Before fun installing() {
        AppUpdater.init(app)
        SlengineSessionStore.setUpdate { AppUpdate("1.1.170", 18, step = AppUpdate.Step.INSTALLING, percent = 100, popup = true) }
    }

    @After fun clear() { SlengineSessionStore.setUpdate { null } }

    private fun answer(session: Int, status: Int) = UpdateAnswer().onReceive(app, Intent(app, UpdateAnswer::class.java)
        .putExtra(UpdateAnswer.BY_TAP, true).putExtra(PackageInstaller.EXTRA_SESSION_ID, session).putExtra(PackageInstaller.EXTRA_STATUS, status))

    @Test fun theClearedAttemptDoesNotStopTheNewOne() {
        AppUpdater.session = -1 // the new one is not made yet
        answer(5, PackageInstaller.STATUS_FAILURE_ABORTED)
        assertEquals(AppUpdate.Step.INSTALLING, step)
        AppUpdater.session = 7
        answer(5, PackageInstaller.STATUS_FAILURE_ABORTED)
        assertEquals(AppUpdate.Step.INSTALLING, step)
    }

    @Test fun aNoToTheNewOneCounts() {
        AppUpdater.session = 7
        answer(7, PackageInstaller.STATUS_FAILURE_ABORTED)
        assertEquals(AppUpdate.Step.OFFER, step)
    }

    @Test fun aRealFailureSaysWhy() {
        AppUpdater.session = 7
        answer(7, PackageInstaller.STATUS_FAILURE_STORAGE)
        assertEquals(AppUpdate.Problem.SPACE, SlengineSessionStore.state.value.update?.problem)
    }
}
