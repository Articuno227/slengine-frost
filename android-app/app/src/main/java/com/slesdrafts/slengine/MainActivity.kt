package com.slesdrafts.slengine

import android.content.ActivityNotFoundException
import android.graphics.Bitmap
import android.graphics.Color
import android.media.projection.MediaProjectionConfig
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import com.slesdrafts.slengine.model.tx
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.slesdrafts.slengine.engine.SlengineSessionStore
import com.slesdrafts.slengine.service.GameWatch
import com.slesdrafts.slengine.service.LiveOverlayService
import com.slesdrafts.slengine.service.LiveReminderService
import com.slesdrafts.slengine.ui.MainActions
import com.slesdrafts.slengine.ui.MainContent
import com.slesdrafts.slengine.ui.OwnRiskNotice
import com.slesdrafts.slengine.ui.PermissionSetupDialog
import com.slesdrafts.slengine.ui.PermissionSetupState
import com.slesdrafts.slengine.ui.hasAcceptedOwnRisk
import com.slesdrafts.slengine.ui.SlengineTheme
import com.slesdrafts.slengine.update.AppUpdater
import com.slesdrafts.slengine.update.UpdateNote
import kotlinx.coroutines.launch

private const val SETUP_COMPLETED = "permissions_setup_completed_v1"
private const val NOTICE_ASKED = "asked_notice" // existing first-Live preference
private const val NOTICE_DEFERRED = "permissions_setup_deferred_notice"

class MainActivity : ComponentActivity() {
    private var hasOverlayPermission by mutableStateOf(false)
    private var riskAccepted by mutableStateOf(false)
    private var setupVisible by mutableStateOf(false)
    private var setupStatus by mutableStateOf(PermissionSetupState())
    private var setupError by mutableStateOf<String?>(null)
    private var notifyAfterAppInfo = false
    private var deferredReminderStart = false
    private var canSeeGame by mutableStateOf(false)
    private var screenshotId by mutableStateOf(0)
    private var screenshotFeedback by mutableStateOf<String?>(null)

    private val overlayPermLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        refreshSetupPermissions()
        // The user tapped "Start live" to get here: go on without a second tap.
        if (hasOverlayPermission) {
            if (SlengineSessionStore.state.value.isLiveActive) showOverlay() else startLiveFlow()
        }
    }

    private val notifPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { refreshSetupPermissions(); askForCapture() } // Live also works without the notification.

    // Setup has independent launchers. Granting/denying setup rights must never launch capture.
    private val setupNotificationLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { refreshSetupPermissions() }

    private val setupOverlayLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { refreshSetupPermissions() }

    // Management only: returning from this permission screen never installs anything.
    private val setupInstallSettingsLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { refreshSetupPermissions() }

    private val setupNotificationSettingsLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { refreshSetupPermissions() }

    private val setupAppInfoLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        val explicitlyChained = notifyAfterAppInfo
        notifyAfterAppInfo = false
        refreshSetupPermissions()
        if (setupStatus.requestAfterAppInfo(explicitlyChained, setupVisible && riskAccepted)) {
            requestSetupNotification()
        }
    }

    private val screenCaptureLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null && !SlengineSessionStore.restoringLocalBackup) {
            val svcIntent = Intent(this, LiveOverlayService::class.java).apply {
                action = LiveOverlayService.ACTION_START
                putExtra(LiveOverlayService.EXTRA_RESULT_CODE, result.resultCode)
                putExtra(LiveOverlayService.EXTRA_RESULT_DATA, result.data)
            }
            ContextCompat.startForegroundService(this, svcIntent)
            if (backToGame) openGame()
        }
        backToGame = false
    }

    /** Live was started from the notice over the game: go back there afterwards. */
    private var backToGame = false
    /** The reminder was just switched on and may still need a second right. */
    private var askForReminder = false

    private val screenshotPickerLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri == null) return@registerForActivityResult
        lifecycleScope.launch {
            screenshotFeedback = tx("Liest den Screenshot …", "Reading the screenshot …")
            val bmp = withContext(Dispatchers.IO) { loadScreenshot(uri) }
            if (bmp == null) {
                screenshotFeedback = tx("Das Bild konnte nicht geladen werden.", "The image could not be loaded.")
                return@launch
            }
            screenshotFeedback = try {
                SlengineSessionStore.analyzeScreenshot(bmp) { screenshotId++ }
            } finally {
                if (!bmp.isRecycled) bmp.recycle()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT))
        super.onCreate(savedInstanceState)
        screenshotId = savedInstanceState?.getInt("screenshotId") ?: 0
        setupVisible = savedInstanceState?.getBoolean("setupVisible") ?: false
        notifyAfterAppInfo = savedInstanceState?.getBoolean("notifyAfterAppInfo") ?: false
        deferredReminderStart = savedInstanceState?.getBoolean("deferredReminderStart") ?: false
        SlengineSessionStore.init(this)
        riskAccepted = hasAcceptedOwnRisk(this)
        refreshSetupPermissions()
        // A skipped screen stays dismissed on rotation/activity recreation, not on the next cold launch.
        if (!setupVisible && savedInstanceState == null) offerStartupSetup()

        setContent {
            val st by SlengineSessionStore.state.collectAsStateWithLifecycle()
            SlengineTheme(st.settings.english, st.settings.language, allowWallpaperAccent = true) {
                MainContent(
                    state = st,
                    hasOverlayPermission = hasOverlayPermission,
                    screenshotFeedback = screenshotFeedback,
                    actions = MainActions(
                        onRequestOverlayPermission = { openOverlayPermissionSettings() },
                        onStartLive = { startLiveFlow() },
                        onShowOverlay = { showOverlay(); openGame() },
                        onStopLive = { LiveOverlayService.stop(this) },
                        onPickScreenshot = { screenshotPickerLauncher.launch("image/*") },
                        onOpenGame = { openGame() },
                        onOpenUrl = { open(Intent(Intent.ACTION_VIEW, Uri.parse(it))) },
                        onReminder = { setReminder(it) },
                        onUpdate = { AppUpdater.tapped(::allowInstalls) },
                        onShowUpdate = AppUpdater::askAgain,
                        onUpdateLater = { AppUpdater.later() },
                        onUpdateSeen = { AppUpdater.welcomed() },
                        onPermissionsSetup = { showPermissionsSetup() }
                    ),
                    screenshotId = screenshotId, canSeeGame = canSeeGame,
                    notificationPermissionPending = setupStatus.needsNotificationPermission
                )
                if (!riskAccepted) OwnRiskNotice(onLeave = { finish() }, onAccepted = {
                    riskAccepted = true
                    if (deferredReminderStart) startRequestedReminderLive() else offerStartupSetup()
                })
                else if (setupVisible) PermissionSetupDialog(
                    setupStatus, setupError, ::openSetupAppInfo, ::openSetupOverlay,
                    ::requestSetupNotification, ::openSetupInstallSettings, ::finishPermissionsSetup
                )
            }
        }
        if (savedInstanceState == null) startFromReminder(intent)
        else if (riskAccepted && deferredReminderStart) startRequestedReminderLive()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt("screenshotId", screenshotId)
        outState.putBoolean("setupVisible", setupVisible)
        outState.putBoolean("notifyAfterAppInfo", notifyAfterAppInfo)
        outState.putBoolean("deferredReminderStart", deferredReminderStart)
        super.onSaveInstanceState(outState)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        startFromReminder(intent)
    }

    private fun startFromReminder(intent: Intent?) {
        if (intent?.action == UpdateNote.ACTION) AppUpdater.askAgain()
        if (intent?.action == UpdateNote.ACTION_DONE) AppUpdater.welcome()
        if (intent?.action != LiveReminderService.ACTION_START_LIVE || SlengineSessionStore.state.value.isLiveActive) return
        if (!riskAccepted) {
            deferredReminderStart = true
            return
        }
        startRequestedReminderLive()
    }

    private fun startRequestedReminderLive() {
        deferredReminderStart = false
        if (SlengineSessionStore.state.value.isLiveActive) return
        if (setupVisible) finishPermissionsSetup()
        backToGame = true
        startLiveFlow()
    }

    private fun refreshSetupPermissions() {
        val prefs = getPreferences(MODE_PRIVATE)
        val runtime = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        val allowed = runtime && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        hasOverlayPermission = Settings.canDrawOverlays(this)
        setupStatus = PermissionSetupState(
            overlayAllowed = hasOverlayPermission, runtimeNotifications = runtime, notificationsAllowed = allowed,
            notificationsAsked = prefs.getBoolean(NOTICE_ASKED, false),
            notificationsDeferred = prefs.getBoolean(NOTICE_DEFERRED, false),
            notificationRationale = runtime && !allowed && shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS),
            installAllowed = runCatching { packageManager.canRequestPackageInstalls() }.getOrDefault(false)
        )
    }

    /** A startup policy only, not a resume trigger. Direct reminder/update launches retain their normal purpose. */
    private fun offerStartupSetup() {
        if (!riskAccepted || setupVisible) return
        val prefs = getPreferences(MODE_PRIVATE)
        val completed = prefs.getBoolean(SETUP_COMPLETED, false)
        val action = intent?.action
        val directLaunch = action == LiveReminderService.ACTION_START_LIVE || action == UpdateNote.ACTION || action == UpdateNote.ACTION_DONE
        val live = SlengineSessionStore.state.value.isLiveActive
        if (setupStatus.shouldOfferStartup(completed, riskAccepted, directLaunch, live)) setupVisible = true
        else if (!completed && setupStatus.startupSatisfied) prefs.edit().putBoolean(SETUP_COMPLETED, true).apply()
    }

    /** Always available again from Settings, even when the first setup was skipped. */
    private fun showPermissionsSetup() {
        if (!riskAccepted) return
        setupError = null
        refreshSetupPermissions()
        setupVisible = true
    }

    private fun finishPermissionsSetup() {
        notifyAfterAppInfo = false
        // Closing the screen is not proof that the required permission has been granted.
        refreshSetupPermissions()
        val edit = getPreferences(MODE_PRIVATE).edit().putBoolean(SETUP_COMPLETED, setupStatus.overlayAllowed)
        if (setupStatus.needsNotificationPermission && !setupStatus.notificationsAsked) {
            // Skipping is an explicit choice, not permission denial and not a reason to prompt again at Start Live.
            edit.putBoolean(NOTICE_DEFERRED, true)
        }
        edit.apply()
        setupVisible = false
        setupError = null
        refreshSetupPermissions()
    }

    private fun openSetupAppInfo(withNotifications: Boolean) {
        setupError = null
        refreshSetupPermissions()
        notifyAfterAppInfo = withNotifications && setupVisible && setupStatus.canChainNotification
        val page = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
        try {
            setupAppInfoLauncher.launch(page)
        } catch (_: RuntimeException) {
            notifyAfterAppInfo = false
            setupPageUnavailable()
        }
    }

    private fun openSetupOverlay() {
        setupError = null
        refreshSetupPermissions()
        if (hasOverlayPermission) return
        try {
            setupOverlayLauncher.launch(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        } catch (_: RuntimeException) {
            openSetupAppInfo(false)
        }
    }

    private fun openSetupInstallSettings() {
        if (!riskAccepted || !setupVisible) return
        setupError = null
        refreshSetupPermissions()
        val page = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.fromParts("package", packageName, null))
        try {
            setupInstallSettingsLauncher.launch(page)
        } catch (_: RuntimeException) {
            setupPageUnavailable()
        }
    }

    private fun requestSetupNotification() {
        setupError = null
        refreshSetupPermissions()
        if (!setupVisible || !setupStatus.needsNotificationPermission) return
        if (setupStatus.notificationSettingsOnly) {
            try {
                setupNotificationSettingsLauncher.launch(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
            } catch (_: RuntimeException) {
                openSetupAppInfo(false)
            }
            return
        }
        getPreferences(MODE_PRIVATE).edit().putBoolean(NOTICE_ASKED, true).remove(NOTICE_DEFERRED).apply()
        try {
            setupNotificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } catch (_: RuntimeException) {
            // If Android could not show the dialog, no permission decision has actually occurred.
            val edit = getPreferences(MODE_PRIVATE).edit().putBoolean(NOTICE_ASKED, setupStatus.notificationsAsked)
            if (setupStatus.notificationsDeferred) edit.putBoolean(NOTICE_DEFERRED, true) else edit.remove(NOTICE_DEFERRED)
            edit.apply()
            refreshSetupPermissions()
            setupPageUnavailable()
        }
    }

    private fun setupPageUnavailable() {
        setupError = tx("Android-Einstellungen konnten nicht geöffnet werden. Öffne die App-Info über die Systemeinstellungen.",
            "Android settings could not be opened. Open App info from your device settings.")
    }

    private fun setReminder(on: Boolean) {
        SlengineSessionStore.updateSettings { it.copy(liveReminder = on) }
        askForReminder = on
        nextReminderRight()
        LiveReminderService.sync(this)
    }

    /** One right at a time; coming back from the first page opens the second one. */
    private fun nextReminderRight() {
        if (!askForReminder) return
        if (!Settings.canDrawOverlays(this)) {
            open(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            return
        }
        askForReminder = false
        if (!GameWatch.allowed(this)) open(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
    }

    override fun onStart() {
        super.onStart()
        AppUpdater.onVisible()
    }

    override fun onStop() {
        AppUpdater.onHidden()
        super.onStop()
    }

    /** Android's page with the switch "Allow from this source". */
    private fun allowInstalls() {
        val page = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName"))
        try {
            startActivity(page)
        } catch (_: Exception) { // Some phones hide it: then the file is loaded by hand.
            open(Intent(Intent.ACTION_VIEW, Uri.parse(AppUpdater.APK)))
        }
    }

    override fun onResume() {
        super.onResume()
        refreshSetupPermissions()
        canSeeGame = GameWatch.allowed(this)
        if (askForReminder && hasOverlayPermission) nextReminderRight()
        LiveReminderService.sync(this)
        LiveOverlayService.appInFront.value = !isInMultiWindowMode // Split screen: the game is visible too.
    }

    override fun onPause() {
        LiveOverlayService.appInFront.value = false
        super.onPause()
    }

    private fun openOverlayPermissionSettings() {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:$packageName")
        )
        try {
            overlayPermLauncher.launch(intent)
        } catch (_: ActivityNotFoundException) {
            overlayPermLauncher.launch(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        }
    }

    private fun showOverlay() {
        startService(Intent(this, LiveOverlayService::class.java).setAction(LiveOverlayService.ACTION_SHOW))
    }

    private fun startLiveFlow() {
        if (SlengineSessionStore.restoringLocalBackup) return
        screenshotFeedback = null
        if (!Settings.canDrawOverlays(this)) {
            openOverlayPermissionSettings()
            return
        }
        val needsNotice = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
            !getPreferences(MODE_PRIVATE).getBoolean(NOTICE_ASKED, false) &&
            !getPreferences(MODE_PRIVATE).getBoolean(NOTICE_DEFERRED, false)
        if (needsNotice) {
            getPreferences(MODE_PRIVATE).edit().putBoolean(NOTICE_ASKED, true).apply()
            notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else askForCapture()
    }

    private fun askForCapture() {
        val mpm = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        // Android 14+ can record a single app. Then our window is not in the picture, but the game has to be picked from a list.
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            mpm.createScreenCaptureIntent(
                if (SlengineSessionStore.state.value.settings.seeThrough) MediaProjectionConfig.createConfigForUserChoice()
                else MediaProjectionConfig.createConfigForDefaultDisplay()
            )
        } else mpm.createScreenCaptureIntent()
        screenCaptureLauncher.launch(intent)
    }

    private fun openGame() {
        val game = packageManager.getLaunchIntentForPackage(GameWatch.GAME)
        if (game != null) open(game) else screenshotFeedback = tx("Brawl Stars ist nicht installiert.", "Brawl Stars is not installed.")
    }

    private fun open(intent: Intent) {
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
        }
    }

    /** Large photos are loaded smaller: the recognition works on about 1600 px anyway. */
    private fun loadScreenshot(uri: Uri): Bitmap? = try {
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, size) }
        val o = BitmapFactory.Options()
        while (maxOf(size.outWidth, size.outHeight) / (o.inSampleSize.coerceAtLeast(1) * 2) >= 1600) o.inSampleSize = o.inSampleSize.coerceAtLeast(1) * 2
        contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
    } catch (_: Exception) {
        null
    } catch (_: OutOfMemoryError) {
        null
    }
}
