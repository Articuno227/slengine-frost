package com.slesdrafts.slengine.ui

/** Pure state: permission choices never start a recording or imply permission to grant a different right. */
internal data class PermissionSetupState(
    val overlayAllowed: Boolean = false,
    val runtimeNotifications: Boolean = false,
    val notificationsAllowed: Boolean = false,
    val notificationsAsked: Boolean = false,
    val notificationsDeferred: Boolean = false,
    val notificationRationale: Boolean = false,
    val installAllowed: Boolean = false
) {
    val needsNotificationPermission: Boolean get() = runtimeNotifications && !notificationsAllowed
    val canChainNotification: Boolean get() = needsNotificationPermission && !notificationsAsked && !notificationsDeferred
    val notificationSettingsOnly: Boolean get() = needsNotificationPermission && notificationsAsked && !notificationRationale

    /** A previous explicit notification choice is respected; notification permission is optional for Live. */
    val startupSatisfied: Boolean get() = overlayAllowed && (!needsNotificationPermission || notificationsAsked || notificationsDeferred)

    fun shouldOfferStartup(completed: Boolean, termsAccepted: Boolean, directLaunch: Boolean, alreadyLive: Boolean): Boolean =
        termsAccepted && !directLaunch && !alreadyLive &&
            // The legacy completed preference meant "dismissed", not "permissions granted".
            // A missing/revoked required overlay permission must always be recoverable on cold launch.
            (!overlayAllowed || (!completed && !startupSatisfied))

    fun requestAfterAppInfo(explicitChain: Boolean, setupVisible: Boolean): Boolean =
        explicitChain && setupVisible && canChainNotification
}
