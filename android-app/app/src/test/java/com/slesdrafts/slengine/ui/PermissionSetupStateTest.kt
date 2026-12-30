package com.slesdrafts.slengine.ui

import org.junit.Assert.*
import org.junit.Test

class PermissionSetupStateTest {
    private val fresh = PermissionSetupState(runtimeNotifications = true)

    @Test fun freshSetupIsOfferedOnlyAfterTermsOnNormalFirstLaunch() {
        assertTrue(fresh.shouldOfferStartup(completed = false, termsAccepted = true, directLaunch = false, alreadyLive = false))
        assertFalse(fresh.shouldOfferStartup(completed = false, termsAccepted = false, directLaunch = false, alreadyLive = false))
        assertTrue(fresh.shouldOfferStartup(completed = true, termsAccepted = true, directLaunch = false, alreadyLive = false))
        assertFalse(fresh.shouldOfferStartup(completed = false, termsAccepted = true, directLaunch = true, alreadyLive = false))
        assertFalse(fresh.shouldOfferStartup(completed = false, termsAccepted = true, directLaunch = false, alreadyLive = true))
    }

    @Test fun grantedOrPreviouslyDecidedRightsDoNotTrapExistingUsers() {
        for (s in listOf(
            fresh.copy(overlayAllowed = true, notificationsAllowed = true),
            fresh.copy(overlayAllowed = true, notificationsAsked = true),
            fresh.copy(overlayAllowed = true, notificationsDeferred = true),
            PermissionSetupState(overlayAllowed = true, runtimeNotifications = false)
        )) {
            assertTrue(s.startupSatisfied)
            assertFalse(s.shouldOfferStartup(false, true, false, false))
        }
        assertTrue(fresh.copy(notificationsAllowed = true).shouldOfferStartup(false, true, false, false))
    }

    @Test fun legacyDismissalAndRevokedRequiredPermissionCanRecoverButOptionalNotificationsDoNotBlock() {
        val deferred = fresh.copy(overlayAllowed = true, notificationsDeferred = true)
        assertFalse(deferred.shouldOfferStartup(true, true, false, false))
        assertTrue(deferred.copy(overlayAllowed = false).shouldOfferStartup(true, true, false, false))
        assertTrue(deferred.copy(overlayAllowed = false).shouldOfferStartup(false, true, false, false))
        assertFalse(deferred.copy(overlayAllowed = false).shouldOfferStartup(true, true, true, false))
        assertFalse(deferred.copy(overlayAllowed = false).shouldOfferStartup(true, true, false, true))
        // Existing users who already completed overlay setup don't get trapped by notifications.
        assertFalse(fresh.copy(overlayAllowed = true).shouldOfferStartup(true, true, false, false))
    }

    @Test fun installPermissionNeverGatesStartupCompletion() {
        val ready = fresh.copy(overlayAllowed = true, notificationsDeferred = true)
        for (allowed in listOf(false, true)) {
            val state = ready.copy(installAllowed = allowed)
            assertTrue(state.startupSatisfied)
            assertFalse(state.shouldOfferStartup(false, true, false, false))
            assertFalse(state.canChainNotification)
            assertTrue(state.copy(overlayAllowed = false).shouldOfferStartup(true, true, false, false))
        }
    }

    @Test fun explicitCombinedPathIsOneShotAndNotAResumeTrigger() {
        assertTrue(fresh.canChainNotification)
        assertTrue(fresh.requestAfterAppInfo(explicitChain = true, setupVisible = true))
        assertFalse(fresh.requestAfterAppInfo(explicitChain = false, setupVisible = true))
        assertFalse(fresh.requestAfterAppInfo(explicitChain = true, setupVisible = false))
        assertFalse(fresh.copy(notificationsAsked = true).requestAfterAppInfo(true, true))
        assertFalse(fresh.copy(notificationsAllowed = true).requestAfterAppInfo(true, true))
        assertFalse(fresh.copy(notificationsDeferred = true).requestAfterAppInfo(true, true))
    }

    @Test fun olderAndroidNeverRequestsNotificationRuntimePermission() {
        val s = PermissionSetupState(runtimeNotifications = false)
        assertFalse(s.needsNotificationPermission)
        assertFalse(s.canChainNotification)
        assertFalse(s.notificationSettingsOnly)
        assertFalse(s.requestAfterAppInfo(true, true))
        // Overlay remains independent.
        assertTrue(s.shouldOfferStartup(false, true, false, false))
    }

    @Test fun blockedNotificationRequestOpensSettingsAndDeferredChoiceCanRequestManually() {
        val blocked = fresh.copy(notificationsAsked = true, notificationRationale = false)
        assertTrue(blocked.notificationSettingsOnly)
        assertFalse(blocked.canChainNotification)
        val allowedRetry = blocked.copy(notificationRationale = true)
        assertFalse(allowedRetry.notificationSettingsOnly)
        val deferred = fresh.copy(notificationsDeferred = true)
        assertFalse(deferred.notificationSettingsOnly)
        assertFalse(deferred.canChainNotification)
        assertTrue(deferred.needsNotificationPermission)
    }
}
