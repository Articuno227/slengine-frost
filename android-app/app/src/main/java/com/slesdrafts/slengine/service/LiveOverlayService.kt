package com.slesdrafts.slengine.service

import com.slesdrafts.slengine.model.OverlayStyle
import com.slesdrafts.slengine.model.TapThroughPolicy
import com.slesdrafts.slengine.model.tx
import com.slesdrafts.slengine.model.L
import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.graphics.RectF
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import androidx.core.app.NotificationCompat
import com.slesdrafts.slengine.MainActivity
import com.slesdrafts.slengine.R
import com.slesdrafts.slengine.engine.SlengineSessionStore
import com.slesdrafts.slengine.model.DraftPhase
import com.slesdrafts.slengine.model.MapCatalog
import com.slesdrafts.slengine.relay.MirrorRelay
import com.slesdrafts.slengine.vision.ArgbFrameBuffer
import com.slesdrafts.slengine.vision.GridFinder
import com.slesdrafts.slengine.vision.GridScroll
import com.slesdrafts.slengine.vision.FrameAnalysisResult
import com.slesdrafts.slengine.vision.DraftFrameAnalyzer
import com.slesdrafts.slengine.vision.DraftStateTracker
import com.slesdrafts.slengine.vision.LiveBlueSlot
import com.slesdrafts.slengine.vision.LiveCaptureSize
import com.slesdrafts.slengine.vision.GameFontRenderer
import com.slesdrafts.slengine.vision.MapNameMatcher
import com.slesdrafts.slengine.vision.MapOcrRecognizer
import com.slesdrafts.slengine.vision.MapRecognitionResult
import com.slesdrafts.slengine.vision.ReferenceMatcher
import com.slesdrafts.slengine.vision.core.DraftAreas
import com.slesdrafts.slengine.vision.core.NamePlace
import com.slesdrafts.slengine.vision.core.NormRect
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import coil.imageLoader
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Android Foreground Service (`mediaProjection`) that:
 * 1. Captures the live screen (Brawl Stars / Discord streams) via MediaProjection + ImageReader
 * 2. Runs the full Slengine DraftFrameAnalyzer + ML Kit Map/Player OCR + DraftStateTracker pipeline
 * 3. Renders the interactive, freely draggable `FloatingHudView` directly on top of Brawl Stars!
 */
class LiveOverlayService : Service() {
    companion object {
        const val ACTION_START = "com.slesdrafts.slengine.action.START"
        const val ACTION_STOP = "com.slesdrafts.slengine.action.STOP"
        /** Brings the window back that hid itself for the match. */
        const val ACTION_SHOW = "com.slesdrafts.slengine.action.SHOW"
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_RESULT_DATA = "result_data"

        private const val UNNAMED_MS = 2_500L
        /** One picture of the screen, until a moved mark is visible. */
        private const val REST_MS = 220L
        private const val AHEAD = 10
        private const val DRAW_MS = 17.0
        private const val SCROLL_SCAN_MS = 90L
        /** The grid starts or stops: look at once, but not at every picture while it trembles. */
        private const val TURN_MS = 45L
        /** In cells of the grid. */
        private const val MAX_AHEAD = .6
        private const val CHANNEL_ID = "slengine_live_channel"
        private const val NOTIF_ID = 47821
        private const val ENDED_NOTIF_ID = 47824
        private const val HUD_MARGIN_DP = 12

        /** Our own app fills the screen: it shows everything itself, the window would only lie on its buttons. */
        val appInFront = MutableStateFlow(false)
        private val resetPlacements = MutableSharedFlow<OverlayStyle>(extraBufferCapacity = 1)

        /** Explicit reset also clears both orientation placements of the selected look. */
        fun resetHudPlacement(context: Context, style: OverlayStyle) {
            context.getSharedPreferences("slengine_hud", Context.MODE_PRIVATE).edit().apply {
                HudPosition.keys(style).forEach { remove(it) }
            }.apply()
            resetPlacements.tryEmit(style)
        }

        fun stop(context: Context) {
            val intent = Intent(context, LiveOverlayService::class.java).apply { action = ACTION_STOP }
            context.startService(intent)
        }
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var stateCollectJob: Job? = null

    private var windowManager: WindowManager? = null
    private var hudView: FloatingHudView? = null
    private var hudParams: WindowManager.LayoutParams? = null

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null

    private var visionThread: HandlerThread? = null
    private var visionHandler: Handler? = null
    private var relayThread: HandlerThread? = null
    private var relayHandler: Handler? = null
    @Volatile private var relayBusy = false
    private var lastRelayMs = 0L

    private val frameBuffer = ArgbFrameBuffer()
    private val analyzer = DraftFrameAnalyzer()
    private val tracker = DraftStateTracker()
    private val ocrRecognizer = MapOcrRecognizer()
    private val matchOutcomeReader = com.slesdrafts.slengine.engine.MatchOutcomeReader()
    private var lastResultBoard: com.slesdrafts.slengine.engine.MatchOutcomeAnchor? = null
    private var resultRun: Long = -1L
    private val matchStartProbe = MatchStartProbe() // used only on the capture worker
    private var matchStartRun = Long.MIN_VALUE
    private val pace = ReadPace()
    @Volatile private var banScreen = false
    /** The phone is getting hot: read half as often. Null before Android 10 and while Live is off. */
    private var heat: android.os.PowerManager.OnThermalStatusChangedListener? = null

    private fun watchHeat(on: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        val power = getSystemService(POWER_SERVICE) as? android.os.PowerManager ?: return
        heat?.let { runCatching { power.removeThermalStatusListener(it) } }
        heat = null
        pace.hot = false
        if (!on) return
        var told = false
        val l = android.os.PowerManager.OnThermalStatusChangedListener {
            pace.hot = it >= android.os.PowerManager.THERMAL_STATUS_MODERATE
            hudView?.pip?.calm = pace.hot
            if (it >= android.os.PowerManager.THERMAL_STATUS_SEVERE && !told && SlengineSessionStore.state.value.settings.markGrid) {
                told = true
                android.widget.Toast.makeText(this, tx("Dein Gerät wird sehr heiß. Schalte „Im Spiel markieren“ in Slengine Frost aus.", "Your device is getting very hot. Turn off “Mark in the game” in Slengine Frost."), android.widget.Toast.LENGTH_LONG).show()
            }
        }
        // Some devices offer no temperature at all.
        if (runCatching { power.addThermalStatusListener(l) }.isSuccess) heat = l
    }
    private val mapNameMatcher by lazy { MapNameMatcher(GameFontRenderer(this)) }

    @Volatile
    private var isProcessingFrame = false
    private var frameBitmap: Bitmap? = null
    // The rare unpadded capture-plane fallback runs on the main thread. Reuse its pixel workspace.
    private var frameCopyScratch = IntArray(0)
    private var lastFrameMs = 0L
    private var diagnosticCollectJob: Job? = null
    private var diagnosticRun = 0L
    private var lastMapOcrMs = 0L
    private var lastTextMs = 0L
    private var nonDraftStreak = 0
    /** Since when a draft without a map is on the screen without a break; 0 = not. */
    private var unnamedSinceMs = 0L
    /** What the last picture gave, for the state line in the log. */
    @Volatile private var lastReading = ""
    private val player = LiveBlueSlot()
    private var captureW = 0
    private var captureH = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        SlengineSessionStore.init(this)
        ReferenceMatcher.loadBundledIfNeeded(this)
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_SHOW) {
            // Without a running Live there is nothing to show (an old notification).
            if (mediaProjection == null) stopSelf() else {
                matchHiding.manualChanged()
                showFloatingOverlayIfPermitted()
                hudView?.setMinimized(false)
                showWindows()
            }
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_STOP) {
            stopEverything()
            stopSelf()
            return START_NOT_STICKY
        }

        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED) ?: Activity.RESULT_CANCELED
        val resultData: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent?.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent?.getParcelableExtra(EXTRA_RESULT_DATA)
        }

        if (resultCode != Activity.RESULT_OK || resultData == null) {
            stopSelf()
            return START_NOT_STICKY
        }

        // CRITICAL for Android 14/15: MUST enter foreground with MEDIA_PROJECTION type BEFORE creating MediaProjection!
        val notif = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(NOTIF_ID, notif)
        }

        // "Start live" while it is already running: replace the old capture without its stop callback ending the new one.
        releaseProjection()
        diagnosticCollectJob?.cancel()
        diagnosticRun = DraftDiagnostics.live.start(SystemClock.elapsedRealtime())
        startVisionThread()
        showFloatingOverlayIfPermitted()
        startMediaProjection(resultCode, resultData)
        watchHeat(true)

        SlengineSessionStore.setLiveActive(true, tx("Live läuft · Öffne Brawl Stars", "Live is on · Open Brawl Stars"))
        val run = diagnosticRun
        diagnosticCollectJob = serviceScope.launch {
            SlengineSessionStore.state.collect { DraftDiagnostics.live.observe(run, it, SystemClock.elapsedRealtime()) }
        }
        return START_NOT_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // Turning the phone changes the screen; dark mode in the evening or another keyboard does not and must not move the window.
        if (mediaProjection != null) mainHandler.postDelayed({ if (mediaProjection != null) followScreen() }, 220L)
    }

    /**
     * The game lies in front now and needs the memory. A service with a notification never gets the later, stronger
     * calls, so the pictures of our own pages are dropped as soon as the pages are out of sight.
     */
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        android.util.Log.i("SlengineLive", "trim memory $level")
        imageLoader.memoryCache?.clear()
        if (level != TRIM_MEMORY_UI_HIDDEN) hudView?.dropUnusedPictures()
    }

    override fun onDestroy() {
        stopEverything()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun startVisionThread() {
        if (relayThread == null) {
            relayThread = HandlerThread("SlengineRelay", android.os.Process.THREAD_PRIORITY_DISPLAY).also {
                it.start()
                relayHandler = Handler(it.looper)
            }
        }
        if (visionThread != null) return
        val thread = HandlerThread("SlengineVision", android.os.Process.THREAD_PRIORITY_BACKGROUND)
        thread.start()
        visionThread = thread
        visionHandler = Handler(thread.looper)
    }

    private fun startMediaProjection(resultCode: Int, data: Intent) {
        val mpm = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val mp = mpm.getMediaProjection(resultCode, data) ?: run {
            stopEverything()
            stopSelf()
            return
        }
        mp.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                mainHandler.post {
                    if (mediaProjection !== mp) return@post
                    android.util.Log.i("SlengineLive", "Android ended the recording")
                    tellEnded()
                    stopEverything()
                    stopSelf()
                }
            }
        }, mainHandler)
        mediaProjection = mp
        getSystemService(NotificationManager::class.java)?.cancel(ENDED_NOTIF_ID)
        // Without the setting only the whole screen can be recorded: our window is always in the picture.
        inPicture = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && SlengineSessionStore.state.value.settings.seeThrough) WindowInPicture() else null
        seesThrough = false
        MirrorRelay.server.isIngestActive = true
        watch.start(SystemClock.elapsedRealtime())
        rebuildVirtualDisplay()
        mainHandler.removeCallbacks(watchPictures)
        mainHandler.postDelayed(watchPictures, StillScreen.EVERY_MS)
    }

    /**
     * Creates the capture surface, or – on rotation – resizes the existing one.
     *
     * Android 14+ allows only ONE `createVirtualDisplay` per MediaProjection: the old code released and
     * re-created the display on every rotation, which threw a SecurityException, killed the service and
     * made the overlay vanish as soon as the phone was turned. Now the display is resized and pointed at a
     * new ImageReader of the new size.
     */
    private fun rebuildVirtualDisplay() {
        val mp = mediaProjection ?: return
        val oldReader = imageReader

        val dm = DisplayMetrics()
        @Suppress("DEPRECATION")
        windowManager?.defaultDisplay?.getRealMetrics(dm)
        val rawW = max(320, dm.widthPixels)
        val rawH = max(320, dm.heightPixels)

        // 960 px long side like iOS, but the short side stays >= 670 px (wide phones: 1488×670 on 20:9),
        // otherwise the draft is only ~430 px high and the portraits no longer match.
        val (cw, ch) = LiveCaptureSize.fit(rawW, rawH)
        if (frameCopyScratch.size != cw * ch) frameCopyScratch = IntArray(0)
        captureW = cw
        captureH = ch
        recordedScreen = Triple(dm.widthPixels, dm.heightPixels, dm.densityDpi)

        val reader = ImageReader.newInstance(captureW, captureH, PixelFormat.RGBA_8888, 2)
        reader.setOnImageAvailableListener({ r ->
            val img = try {
                r.acquireLatestImage()
            } catch (_: Exception) {
                null
            } ?: return@setOnImageAvailableListener

            val now = SystemClock.elapsedRealtime()
            lastImageMs = now
            // Right after turning, pictures in the old size still arrive: read in the new size they are garbled, or run over their end.
            if (img.width != captureW || img.height != captureH) {
                img.close()
                mainHandler.removeCallbacks(askForPicture)
                mainHandler.postDelayed(askForPicture, 400L)
                return@setOnImageAvailableListener
            }
            // PC Wi-Fi mirror: its own pace (≤ 30 / 20 FPS), independent of the analysis below.
            if (MirrorRelay.wantsFrames && now - lastRelayMs >= MirrorRelay.quality.intervalMs) {
                lastRelayMs = now
                relayFrame(img)
            }
            val wasMoving = scrollSpeed != 0.0 || scrollSpeedX != 0.0
            followGrid(img, now)
            val moving = scrollSpeed != 0.0 || scrollSpeedX != 0.0
            // While the grid scrolls, brawlers come into view: look more often, but not on a hot phone.
            val swiping = gridArea != null && !pace.hot && now - lastScrollMs < 500L
            val interval = when {
                gridArea != null && !pace.hot && moving != wasMoving -> TURN_MS
                swiping && !pace.confirming -> SCROLL_SCAN_MS
                else -> pace.pictureMs(nonDraftStreak, tracker.isFinished, banScreen, tracker.currentMapInfo != null, now)
            }
            if (isProcessingFrame || now - lastFrameMs < interval) {
                img.close()
                // This may have been the last picture for a while (Android sends none of a still screen): ask for one more.
                mainHandler.removeCallbacks(askForPicture)
                mainHandler.postDelayed(askForPicture, pace.wakeDelay(interval, now - lastFrameMs, swiping))
                return@setOnImageAvailableListener
            }

            isProcessingFrame = true
            pace.pictureTaken()
            lastFrameMs = now
            mainHandler.removeCallbacks(askForPicture)

            val bitmap = try {
                val plane = img.planes[0]
                val buffer = plane.buffer
                val pixelStride = plane.pixelStride
                val rowStride = plane.rowStride
                val rowPadding = rowStride - pixelStride * captureW
                val paddedW = captureW + rowPadding / pixelStride
                // One picture buffer for the whole recording (only one picture is read at a time): a new one five
                // times a second takes memory away from the game.
                val raw = frameBitmap?.takeIf { it.width == paddedW && it.height == captureH }
                    ?: Bitmap.createBitmap(paddedW, captureH, Bitmap.Config.ARGB_8888).also { frameBitmap = it }
                if (buffer.remaining() >= raw.byteCount) raw.copyPixelsFromBuffer(buffer)
                else {
                    val count = captureW * captureH
                    if (frameCopyScratch.size != count) frameCopyScratch = IntArray(count)
                    CaptureWatch.copyRows(buffer, rowStride, pixelStride, captureW, captureH, frameCopyScratch)
                    raw.setPixels(frameCopyScratch, 0, captureW, 0, 0, captureW, captureH)
                }
                raw
            } catch (e: Exception) {
                watch.failed(now, "copy: $e")
                null
            } catch (_: OutOfMemoryError) {
                watch.failed(now, "copy: out of memory")
                null
            } finally {
                img.close()
            }

            if (bitmap == null) {
                isProcessingFrame = false
                return@setOnImageAvailableListener
            }

            val width = captureW
            val scrolled = scroll.total
            val scrolledX = scroll.totalX
            val marks = if (!seesThrough && (now - dimSinceMs < 250L || !scroll.settled)) null else marksInPicture
            val epoch = scroll.epoch
            val run = diagnosticRun
            visionHandler?.post {
                try {
                    processCapturedBitmap(bitmap, width, now, scrolled, scrolledX, epoch, marks, run)
                } catch (e: RuntimeException) {
                    // One picture that cannot be read must not end Live in the middle of a draft; the next one comes at once.
                    android.util.Log.e("SlengineLive", "reading a picture failed", e)
                    watch.failed(now, "read: $e")
                    analyzer.resetCache()
                } catch (e: OutOfMemoryError) {
                    // The game needs the memory: give back what can be loaded again and skip this picture.
                    android.util.Log.w("SlengineLive", "reading a picture: out of memory")
                    watch.failed(now, "read: out of memory")
                    analyzer.resetCache()
                    mainHandler.post {
                        imageLoader.memoryCache?.clear()
                        hudView?.dropUnusedPictures()
                    }
                } finally {
                    ocrRecognizer.closeIfIdle()
                    isProcessingFrame = false
                }
            } ?: run {
                isProcessingFrame = false
            }
        }, mainHandler)

        imageReader = reader
        val vd = virtualDisplay
        try {
            if (vd != null) {
                // First the surface, then the size. The size makes Android 14+ measure the surface and scale the picture to it;
                // the other way round it could still find the old one, and the game stayed small in a corner (seen on 15).
                vd.surface = reader.surface
                vd.resize(captureW, captureH, dm.densityDpi)
            } else {
                virtualDisplay = mp.createVirtualDisplay(
                    "SlengineCapture",
                    captureW,
                    captureH,
                    dm.densityDpi,
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                    reader.surface,
                    null,
                    mainHandler
                )
            }
        } catch (e: RuntimeException) {
            // Never let a capture problem take the overlay down with it.
            android.util.Log.w("SlengineLive", "virtual display setup failed", e)
            watch.failed(SystemClock.elapsedRealtime(), "display: $e")
        }
        oldReader?.setOnImageAvailableListener(null, null)
        // Android may still be drawing into the old surface. Closing it at once can stop the capture for good
        // ("BufferQueue has been abandoned", seen on Android 10 after turning the phone).
        if (oldReader != null) mainHandler.postDelayed({ oldReader.close() }, 1_000L)
        if (vd != null) checkCapture(reader, SystemClock.elapsedRealtime(), 3)
        // New frame size: drop the cached game rect.
        gridArea = null
        resetTracking()
        clearMarks()
        visionHandler?.post { analyzer.resetCache(); lastAnalysis = null }
    }

    private val watch = CaptureWatch()
    private var recordedScreen = Triple(0, 0, 0)
    // The HUD is positioned before the capture starts. Capture may already have adopted
    // the new display by the time followScreen runs; it must not mask a stale HUD anchor.
    private var positionedScreen: HudPosition.Screen? = null
    private var lastRead = ""

    /**
     * The recording has to follow the screen: turned, unfolded, another resolution. Not every device tells a service
     * about that, so it is compared here too.
     */
    private fun followScreen() {
        val dm = DisplayMetrics()
        @Suppress("DEPRECATION")
        windowManager?.defaultDisplay?.getRealMetrics(dm)
        if (dm.widthPixels <= 0 || dm.heightPixels <= 0) return
        val current = HudPosition.Screen(dm.widthPixels, dm.heightPixels)
        val captureChanged = recordedScreen != Triple(dm.widthPixels, dm.heightPixels, dm.densityDpi)
        if (captureChanged) {
            android.util.Log.i("SlengineLive", "screen is now ${dm.widthPixels}x${dm.heightPixels}, recording follows")
            rebuildVirtualDisplay()
        }
        if (hudView != null && (captureChanged || HudPosition.needsReanchor(positionedScreen, current))) {
            reanchorOverlayAfterRotation()
        }
    }

    /** For the error report in the settings: numbers only. */
    private fun writeReport() {
        val s = screenSize()
        LiveReport.live = "screen ${s.x}x${s.y}, recording ${captureW}x$captureH, pictures ${watch.pictures}, with draft ${watch.drafts}, " +
            "last picture ${SystemClock.elapsedRealtime() - lastImageMs} ms ago, problem ${watch.problem(SystemClock.elapsedRealtime())}, map ${tracker.currentMapInfo?.key}, " +
            "window ${if (ownAppInFront) "behind our app" else if (hudView?.isMinimized == true) "minimized" else "shown"}, draft finished ${tracker.isFinished}, " +
            "error ${watch.lastError.ifEmpty { "-" }},$windowRefused reading: $lastReading"
    }

    private var windowRefused = ""
    @Volatile private var lastImageMs = 0L
    private val stillScreen = StillScreen()

    /**
     * Android sends no pictures of a screen that stands still. If the last one was skipped (the window had just moved, a
     * flash, still busy), the draft would stay unread until something moves. So a new picture is asked for after a pause.
     */
    private val watchPictures = object : Runnable {
        override fun run() {
            if (mediaProjection == null) return
            mainHandler.postDelayed(this, StillScreen.EVERY_MS)
            followScreen()
            writeReport()
            // Without our window in the picture a still screen simply sends nothing; then silence proves nothing.
            val problem = watch.problem(SystemClock.elapsedRealtime())
            val shown = if (inPicture != null && problem == CaptureWatch.Problem.NO_PICTURE) CaptureWatch.Problem.NONE else problem
            if (shown != SlengineSessionStore.state.value.captureProblem) android.util.Log.i("SlengineLive", "problem: $shown ${watch.lastError}")
            SlengineSessionStore.setCaptureProblem(shown)
            // While only the game is recorded (or that is being found out), redrawing our window brings nothing.
            if (inPicture != null && inPicture?.answer != true) return
            val v = hudView?.takeIf { it.visibility == View.VISIBLE } ?: return
            when (stillScreen.next(SystemClock.elapsedRealtime() - lastImageMs)) {
                StillScreen.Step.NOTHING -> {}
                StillScreen.Step.REDRAW -> v.invalidate()
                StillScreen.Step.RECONNECT -> imageReader?.let { r ->
                    android.util.Log.i("SlengineLive", "no picture for ${SystemClock.elapsedRealtime() - lastImageMs} ms, connecting the surface again")
                    runCatching { virtualDisplay?.surface = null; virtualDisplay?.surface = r.surface }
                    v.invalidate()
                }
            }
        }
    }

    /** After a rotation: if no picture arrives, connect the surface once more. */
    private fun checkCapture(reader: ImageReader, since: Long, tries: Int) {
        mainHandler.postDelayed({
            if (imageReader !== reader || lastImageMs >= since || tries <= 0) return@postDelayed
            android.util.Log.w("SlengineLive", "no picture after the rotation, connecting the surface again")
            try {
                virtualDisplay?.surface = null
                virtualDisplay?.surface = reader.surface
            } catch (e: RuntimeException) {
                android.util.Log.w("SlengineLive", "surface setup failed", e)
            }
            hudView?.invalidate()
            checkCapture(reader, since, tries - 1)
        }, 1_200L)
    }

    /** Copies the captured image into a bitmap and hands it to the relay thread (latest frame wins). */
    private fun relayFrame(img: android.media.Image) {
        if (relayBusy) return
        val plane = img.planes[0]
        val paddedW = plane.rowStride / plane.pixelStride
        val bmp = try {
            Bitmap.createBitmap(paddedW, captureH, Bitmap.Config.ARGB_8888).also {
                plane.buffer.rewind()
                it.copyPixelsFromBuffer(plane.buffer)
                plane.buffer.rewind()
            }
        } catch (_: Exception) {
            return
        } catch (_: OutOfMemoryError) {
            return
        }
        val handler = relayHandler ?: run { bmp.recycle(); return }
        relayBusy = true
        handler.post {
            try {
                MirrorRelay.encodeAndPush(bmp, captureW, captureH)
            } catch (_: Exception) {
            } catch (_: OutOfMemoryError) {
            } finally {
                bmp.recycle()
                relayBusy = false
            }
        }
    }

    private var draftSeen = false

    /** Emulator test only: the test creates this folder over adb. Without it no picture is ever written. */
    private fun keepTestFrame(nowMs: Long) {
        val dir = java.io.File(getExternalFilesDir(null) ?: return, "test-frames")
        if (!dir.isDirectory) return
        runCatching {
            val b = Bitmap.createBitmap(frameBuffer.pixels, frameBuffer.width, frameBuffer.height, Bitmap.Config.ARGB_8888)
            java.io.File(dir, "$nowMs-$nonDraftStreak.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
            b.recycle()
            android.util.Log.i("SlengineLive", "kept $nowMs-$nonDraftStreak hud=$hudNormRects")
        }.onFailure { android.util.Log.w("SlengineLive", "test frame", it) }
    }

    private var inPicture: WindowInPicture? = null
    /** Only the game is recorded, so our window hides nothing. */
    @Volatile private var seesThrough = false

    /** Compares this picture with our own window until it is clear whether the window is part of it. */
    private fun checkOwnWindow() {
        val check = inPicture ?: return
        if (check.answer != null) return
        mainHandler.removeCallbacks(askForPicture)
        mainHandler.postDelayed(askForPicture, 400L)
        val at = hudNormRects.firstOrNull() ?: return
        val w = captureW
        val h = captureH
        if (frameBuffer.width != w || frameBuffer.height != h) return
        val x0 = (at.x * w).roundToInt().coerceIn(0, w - 1)
        val y0 = (at.y * h).roundToInt().coerceIn(0, h - 1)
        val cw = (at.width * w).roundToInt().coerceAtMost(w - x0)
        val ch = (at.height * h).roundToInt().coerceAtMost(h - y0)
        if (cw < 20 || ch < 20) return
        val picture = IntArray(cw * ch) { i -> frameBuffer.pixels[(y0 + i / cw) * w + x0 + i % cw] }
        mainHandler.post {
            val v = hudView ?: return@post
            val part = v.parts().firstOrNull() ?: return@post
            if (inPicture !== check || check.answer != null || hudNormRects.firstOrNull() != at) return@post
            val b = Bitmap.createBitmap(cw, ch, Bitmap.Config.ARGB_8888)
            android.graphics.Canvas(b).apply {
                scale(cw / part.width().toFloat(), ch / part.height().toFloat())
                translate(-part.left.toFloat(), -part.top.toFloat())
                v.draw(this)
            }
            val window = IntArray(cw * ch).also { b.getPixels(it, 0, cw, 0, 0, cw, ch) }
            b.recycle()
            check.compare(window, picture)
            val answer = check.answer ?: return@post
            android.util.Log.i("SlengineLive", "own window in the picture: $answer")
            if (!answer) {
                seesThrough = true
                refreshNotice()
            }
        }
    }

    /** The last picture may be finished only after Live was stopped; it must not bring "Reading map" back. */
    private fun whileLive(show: () -> Unit) { mainHandler.post { if (mediaProjection != null) show() } }

    private fun processCapturedBitmap(bitmap: Bitmap, width: Int, nowMs: Long, scrolled: Int, scrolledX: Int, epoch: Int, marks: Map<String, NormRect>?, run: Long) {
        if (matchStartRun != run) {
            matchStartRun = run
            matchStartProbe.reset()
        }
        // This picture may still show the window at its old place.
        if (!seesThrough && nowMs - lastHudMoveMs < 250L) return
        // The capture is already at analysis size (LiveCaptureSize); never scale it down again.
        if (!frameBuffer.loadFromBitmap(bitmap, max(width, bitmap.height), width)) return
        val moving = frameEpoch == epoch && (frameScroll != scrolled || frameScrollX != scrolledX)
        frameScroll = scrolled
        frameScrollX = scrolledX
        frameMarks = marks
        frameEpoch = epoch
        // When swiping on the same grid, locate new portraits before doing the full draft analysis.
        val early = lastAnalysis?.takeIf { moving && !it.isTransientFlash && gridArea != null && it.isDraftScreen && it.areas != null }
        if (early != null) markGrid(early, nowMs)
        val (lockedPicks, lockedBans) = tracker.confirmedExclusions
        checkOwnWindow()
        val windows = if (seesThrough) emptyList() else recentWindows.with(hudNormRects, nowMs)
        analyzer.setOcclusion(windows)
        val analysisStartedAt = SystemClock.elapsedRealtime()
        val analysis = analyzer.analyze(frameBuffer, lockedPicks, lockedBans, allowBlueReassignment = tracker.isFinished)
        if (resultRun != run) {
            resultRun = run
            matchOutcomeReader.reset()
            lastResultBoard = null
        }
        DraftDiagnostics.live.analysis(run, nowMs, analysisStartedAt, SystemClock.elapsedRealtime(),
            analysis.isDraftScreen, analysis.isTransientFlash)
        val blackFrame = CaptureWatch.isBlack(frameBuffer.pixels, frameBuffer.width, frameBuffer.height, hudNormRects.map {
            floatArrayOf(it.x.toFloat(), it.y.toFloat(), (it.x + it.width).toFloat(), (it.y + it.height).toFloat())
        })
        watch.picture(nowMs, blackFrame, analysis.isDraftScreen)
        lastReading = "${analysis.diagnosticSummary} draft=${analysis.isDraftScreen} flash=${analysis.isTransientFlash}"

        if (analysis.isTransientFlash) {
            whileLive { if (run == diagnosticRun) matchHiding.interrupt() }
            player.interrupt()
            lastAnalysis = null
            if (gridArea != null) {
                gridArea = null
                mainHandler.post { resetTracking(); hideMarks() }
            }
            return
        }

        // On a pick frame publish the new board before searching the grid. Searching
        // for the previous turn's portraits here can block the first useful tip.
        val scanGrid = early == null || !analysis.isDraftScreen || early.areas?.picks != analysis.areas?.picks
        val afterPick = analysis.isDraftScreen && analysis.isPickPhase && scanGrid
        if (scanGrid && !afterPick) markGrid(analysis, nowMs) else lastAnalysis = analysis

        if (!analysis.isDraftScreen) {
            player.interrupt()
            nonDraftStreak++
            unnamedSinceMs = 0L
            if (nonDraftStreak == 4) pace.draftGone()
            if (nonDraftStreak == 4) android.util.Log.i("SlengineLive", "draft: lost")
            if (nonDraftStreak == 4 || nonDraftStreak == 16) keepTestFrame(nowMs)
            tracker.update(analysis, null)?.let { last ->
                // The draft closed right after the last pick. Capture the owner before posting.
                val closed = last.copy(myBlueSlot = player.slot)
                whileLive {
                    val before = SlengineSessionStore.state.value.snapshot
                    val entry = SystemClock.elapsedRealtime()
                    SlengineSessionStore.onLiveSnapshot(closed, analysis.diagnosticSummary)
                    noteAccepted(run, before, nowMs, entry)
                }
            }
            val countdownVisual = countdownVisual(windows, blackFrame, nowMs)
            val matchStartCue = readMatchStartCue(nowMs, countdownVisual)
            if (blackFrame) whileLive { if (run == diagnosticRun) matchHiding.interrupt() }
            else updateMatchMinimizer(analysis, nowMs, run, matchStartCue, countdownVisual)
            readMatchOutcome(nowMs, windows, run, matchStartCue)
            if (nonDraftStreak >= 4) publishAreas(null)
            if (nonDraftStreak == 4) lastRead = "" // the next draft is written to the log again, also on the same screen
            if (nonDraftStreak == 4 && SlengineSessionStore.state.value.readingMap) whileLive { SlengineSessionStore.updateLiveStatus("") }
            return
        }

        if (nonDraftStreak >= 4 || !draftSeen) android.util.Log.i("SlengineLive", "draft: found")
        draftSeen = true
        nonDraftStreak = 0
        banScreen = analysis.isBanPhase

        // 1) Map recognition: name in the game font (website Build 867), then ML Kit OCR, then 480-dim vectors
        var mapResult: MapRecognitionResult? = null
        val needsName = matchHiding.autoMinimized && !tracker.mapNamed
        val ocrInterval = when {
            tracker.currentMapInfo == null || tracker.hasPendingMapSwitch || tracker.isMapOutdated || needsName -> 550L
            analysis.isBanPhase -> 1400L
            else -> 3200L
        }
        if (tracker.currentMapInfo == null || nowMs - lastMapOcrMs >= ocrInterval) {
            lastMapOcrMs = nowMs
            val byName = runCatching { mapNameMatcher.match(analysis.mapNameText, analysis.modeColorHint) }.getOrNull()
            if (byName?.sure == true) mapResult = MapRecognitionResult(byName.map, byName.score, byName.map.name)
            // Reading the text is the most expensive step of all: with a known map only a check now and then.
            val searching = tracker.currentMapInfo == null || tracker.hasPendingMapSwitch || tracker.isMapOutdated || needsName ||
                byName != null && byName.map.key != tracker.currentMapInfo?.key
            val ocrPause = pace.mapTextMs(searching)
            if (mapResult == null && nowMs - lastTextMs >= ocrPause) analysis.mapHeaderNormalizedRect?.let { rect ->
                lastTextMs = nowMs
                frameBuffer.cropBitmap(rect)?.let { crop ->
                    try {
                        mapResult = ocrRecognizer.recognizeMap(crop, analysis.modeColorHint)
                        // A window over the name says nothing about the language.
                        if (searching && SlengineSessionStore.state.value.notice?.kind != HudNotice.Kind.MAP) pace.mapTried(mapResult != null)
                    } finally {
                        if (!crop.isRecycled) crop.recycle()
                    }
                }
            }
            // Close call: only if OCR found nothing, and it needs a second frame (confidence below 0.64).
            if (mapResult == null && byName != null) mapResult = MapRecognitionResult(byName.map, 0.60, byName.map.name)
        }
        if (mapResult == null && tracker.currentMapInfo == null && analysis.mapTextVectors.isNotEmpty()) {
            ReferenceMatcher.matchMap(analysis.mapTextVectors, analysis.modeColorHint)?.let { m ->
                MapCatalog.mapForKey(m.key)?.let { info ->
                    mapResult = MapRecognitionResult(info, m.score.toDouble(), info.name)
                }
            }
        }

        val fitted = tracker.suggestionsFit(analysis.isBanPhase)
        val wasFinished = tracker.isFinished
        val update = tracker.updateLive(analysis, mapResult)
        val resultEnabled = com.slesdrafts.slengine.engine.FrostMatchNotebook.state.value.outcomeHintsEnabled
        val resultAnchor = if (resultEnabled && tracker.isFinished) SlengineSessionStore.matchResultAnchor() else null
        lastResultBoard = resultAnchor
        matchOutcomeReader.observe(resultEnabled, draft = true, complete = tracker.isFinished,
            board = resultAnchor, countdown = false, now = nowMs)
        matchStartProbe.observeDraft(tracker.isFinished)
        updateMatchMinimizer(analysis, nowMs, run)
        val resumedAtPicks = wasFinished && update?.phase == DraftPhase.PICK && update.totalPicks < 5 && tracker.mapNamed
        // Of a still screen no further picture may come: mark as soon as the draft read here is passed on.
        val refit = !fitted && tracker.suggestionsFit(analysis.isBanPhase)
        val gone = lockedPicks.keys - tracker.confirmedExclusions.first.keys
        if (gone.isNotEmpty()) {
            android.util.Log.i("SlengineLive", "picks taken back: $gone, window moved ${nowMs - lastHudMoveMs} ms ago")
            keepTestFrame(nowMs)
        }
        val waiting = tracker.waitsForSecondLook
        pace.known(update?.let { listOf(it.mapKey, it.phase, it.bluePicks, it.redPicks, it.bans, it.hoveringBlue, it.hoveringRed, it.unresolvedLockedPick) } to waiting, nowMs)
        pace.pendingLock(update?.phase == DraftPhase.PICK && (waiting.any { it.startsWith("p") } || update.unresolvedLockedPick) || tracker.finalAssignmentPending)
        if (pace.confirming) whileLive {
            // The accepted frame may have been the last picture of a still screen.
            if (pace.confirming && lastFrameMs == nowMs) {
                mainHandler.removeCallbacks(askForPicture)
                mainHandler.postDelayed(askForPicture,
                    pace.wakeDelay(ReadPace.CONFIRM_MS, SystemClock.elapsedRealtime() - nowMs, false))
            }
        }
        if (mapResult != null) pace.mapTried(true)
        publishAreas(analysis.areas)
        "${update?.mapKey} at ${captureW}x$captureH".let { if (it != lastRead) { lastRead = it; android.util.Log.i("SlengineLive", "reads $it, screen ${recordedScreen.first}x${recordedScreen.second}") } }
        if (update != null) unnamedSinceMs = 0L
        val snap = update ?: run {
            player.interrupt()
            // Retain the last verified board without restarting the draft or evaluating a guessed turn.
            if (tracker.waitingForOpeningTurn) return
            if (afterPick || refit) markGrid(analysis, nowMs)
            // The player search looks like a draft in single pictures: the window jumped between "waiting" and "draft detected".
            if (unnamedSinceMs == 0L) unnamedSinceMs = nowMs
            if (tracker.nameMissing) whileLive { SlengineSessionStore.dropOldDraft() }
            if (nowMs - unnamedSinceMs >= UNNAMED_MS) whileLive {
                SlengineSessionStore.updateLiveStatus(tx("Draft erkannt · Lese Map …", "Draft detected · Reading map …"), analysis.diagnosticSummary, readingMap = true, mapUnreadable = pace.mapUnreadable)
            }
            return
        }

        // 2) Verify ownership before choosing either a hover or a forecast for this frame.
        val state = SlengineSessionStore.state.value
        val previous = state.snapshot
        val timeCritical = snap.phase == DraftPhase.PICK && (waiting.any { it.startsWith("p") } ||
            previous == null || previous.changeSignature != snap.copy(myBlueSlot = previous.myBlueSlot).changeSignature ||
            previous.hoveringRed != snap.hoveringRed || previous.hoveringBlue != tracker.liveBlueHover(snap))
        val slot = player.read(snap, state.account?.name, nowMs, resumedAtPicks,
            allowOcr = !timeCritical && analysis.blueNameNormalizedRects.size == 3 &&
                (windows.isEmpty() || analysis.blueNameNormalizedRects.none { LiveBlueSlot.covered(it.nameStrip(), windows) }),
            shapes = { nameShapes(analysis, windows) },
            recognize = { name ->
                val strips = analysis.blueNameNormalizedRects.mapNotNull { frameBuffer.cropBitmap(it) }
                try {
                    if (strips.size == 3) ocrRecognizer.recognizePlayerSlot(strips, name) else null
                } finally {
                    strips.forEach { if (!it.isRecycled) it.recycle() }
                }
            })
        val manual = SlengineSessionStore.manualMyBlueSlot
        val ownerMoving = player.moving && manual == null
        val finalSnap = tracker.forPlayer(snap, manual ?: slot)
        val coming = if (snap.phase == DraftPhase.PICK && !ownerMoving) tracker.coming else null

        whileLive {
            val before = SlengineSessionStore.state.value.snapshot
            val entry = SystemClock.elapsedRealtime()
            SlengineSessionStore.onLiveSnapshot(finalSnap, analysis.diagnosticSummary, resumedAtPicks, coming, ownerMoving)
            noteAccepted(run, before, nowMs, entry)
            if (afterPick || refit) requestGridScan()
        }
    }

    /** Observe the board the existing handler actually accepted, not an unconfirmed tracker guess. */
    private fun noteAccepted(run: Long, before: com.slesdrafts.slengine.model.DraftSnapshot?, arrived: Long, entry: Long) {
        val state = SlengineSessionStore.state.value
        if (!state.isLiveActive) return
        DraftDiagnostics.live.accepted(run, before, state.snapshot, arrived, entry, SystemClock.elapsedRealtime())
        // The first answer may have been produced synchronously inside the handler.
        DraftDiagnostics.live.observe(run, state, SystemClock.elapsedRealtime())
    }

    private fun RectF.nameStrip() = NormRect(left.toDouble(), top.toDouble(), width().toDouble(), height().toDouble())

    private fun nameShapes(analysis: FrameAnalysisResult, windows: List<NormRect>) = analysis.blueNameNormalizedRects.map { r ->
        val strip = r.nameStrip()
        if (LiveBlueSlot.covered(strip, windows)) return@map null
        val px = frameBuffer.pixels
        val w = frameBuffer.width
        NamePlace.shape(w, frameBuffer.height, strip) { x, y ->
            val c = px[y * w + x]
            minOf(c shr 16 and 255, c shr 8 and 255, c and 255)
        }
    }

    // ── Marks in the grid of the game ──

    private var gridFinder: GridFinder? = null
    private var gridMarks: GridMarks? = null
    /** Where the grid is while a draft runs, null = nothing to follow. */
    @Volatile private var gridArea: NormRect? = null

    // Vision thread
    private var frameScroll = 0
    private var frameScrollX = 0
    private var frameMarks: Map<String, NormRect>? = emptyMap()
    private var frameEpoch = 0
    private var foundScroll = 0
    private var foundScrollX = 0
    private var gridTries = 0
    private var gridNext = emptySet<String>()
    private var gridAsked = emptySet<String>()
    @Volatile private var lastAnalysis: FrameAnalysisResult? = null

    // Main thread
    private var gridDim = false
    private var dimSinceMs = 0L
    private val rest = Runnable { placeMarks() }
    private val scroll = GridScroll()
    private val followed = FollowedMarks()
    private var gridTipsNow = emptyMap<String, GridTip>()
    private var dividerButton: NormRect? = null
    private var lastStepMs = 0L
    private var lastScrollMs = 0L
    /** Pixels per ms. */
    private var scrollSpeed = 0.0
    private var scrollSpeedX = 0.0
    /** From the picture on the screen until our mark is there. */
    private var delayMs = 0.0
    private val settle = Runnable { scrollSpeed = 0.0; scrollSpeedX = 0.0; placeMarks() }

    private fun resetTracking() {
        mainHandler.removeCallbacks(rest)
        gridDim = false
        mainHandler.removeCallbacks(settle)
        scrollSpeed = 0.0
        scrollSpeedX = 0.0
        lastScrollMs = 0L
        dividerButton = null
        followed.clear()
        scroll.reset()
    }

    private fun clearMarks() {
        hudView?.pip?.locate(emptyMap(), emptyMap())
        gridMarks?.clear()
        countMarks(emptyMap())
    }

    private fun hideMarks(still: Boolean = true) {
        hudView?.pip?.locate(emptyMap(), emptyMap())
        gridMarks?.hide(still)
        countMarks(emptyMap())
    }

    /** For the emulator test: how many marks there are and where the best one lies. */
    private fun countMarks(at: Map<String, NormRect>) {
        marksInPicture = if (seesThrough) emptyMap() else at
        if (at.size == markCount) return
        markCount = at.size
        val best = at.minByOrNull { gridTipsNow.getValue(it.key).rank }?.value
        android.util.Log.i("SlengineLive", "grid marks: $markCount" + (best?.let {
            " (${at.keys.joinToString()}) best at ${((it.x + it.width / 2) * recordedScreen.first).toInt()},${((it.y + it.height / 2) * recordedScreen.second).toInt()}"
        } ?: ""))
    }

    /** Main thread, every picture: moves the marks along with the grid, long before the brawlers are found again. */
    private fun followGrid(img: android.media.Image, now: Long) {
        val area = gridArea ?: return
        val plane = img.planes[0]
        val b = plane.buffer
        val row = plane.rowStride
        val px = plane.pixelStride
        val epoch = scroll.epoch
        if (!scroll.settled && now - dimSinceMs > 2_000L) scroll.stopWaiting()
        val oldX = scroll.totalX
        val wasMoving = scrollSpeed != 0.0 || scrollSpeedX != 0.0
        val by = scroll.next(captureW, captureH, area, if (seesThrough) emptyList() else hudNormRects) { x, y ->
            val o = y * row + x * px
            (((b.get(o).toInt() and 255) * 2 + (b.get(o + 1).toInt() and 255) * 5 + (b.get(o + 2).toInt() and 255)) shr 3)
        }
        if (!scroll.settled) {
            // Not at once: every redraw brings the next picture, up to 120 a second on a fast screen.
            mainHandler.removeCallbacks(redrawAfterMove)
            mainHandler.postDelayed(redrawAfterMove, 60L)
            return
        }
        val dx = scroll.totalX - oldX
        if (scroll.epoch != epoch) followed.clear()
        val elapsed = (now - lastStepMs).coerceAtLeast(8)
        fun smooth(last: Double, step: Int): Double {
            val speed = step.toDouble() / elapsed
            return if (last * speed > 0) (last + speed) / 2 else speed
        }
        scrollSpeed = smooth(scrollSpeed, by)
        scrollSpeedX = smooth(scrollSpeedX, dx)
        lastStepMs = now
        delayMs = ((System.nanoTime() - img.timestamp) / 1e6).coerceIn(0.0, 500.0) + DRAW_MS
        val moving = dx != 0 || by != 0
        if (moving) {
            lastScrollMs = now
            mainHandler.removeCallbacks(rest)
            mainHandler.postDelayed(rest, REST_MS + 10)
        }
        if (!moving && !wasMoving && scroll.epoch == epoch) return
        placeMarks()
        // The last step brings no further picture: then the mark goes from the expected place to the measured one.
        mainHandler.removeCallbacks(settle)
        if (moving) mainHandler.postDelayed(settle, 50L)
    }

    private fun placeMarks() {
        val base = hudParams
        val wm = windowManager
        val area = gridArea
        if (area == null || base == null || wm == null || ownAppInFront || hudView?.visibility != View.VISIBLE) { clearMarks(); return }
        // The picture is already a little old when it arrives.
        val ahead = scrollSpeed * delayMs
        val aheadX = scrollSpeedX * delayMs
        val at = followed.at(scroll.total, ahead, captureH, area, hudNormRects, scroll.totalX, aheadX, captureW)
            .filterKeys { it in gridTipsNow }
        // Too far ahead to be sure of the right brawler.
        val cell = at.values.firstOrNull()
        val settings = SlengineSessionStore.state.value.settings
        val now = SystemClock.elapsedRealtime()
        val dim = settings.markDim && if (now - lastScrollMs >= REST_MS) at.isNotEmpty() else gridDim
        if (dim != gridDim) {
            gridDim = dim
            android.util.Log.i("SlengineLive", "grid dark: $dim")
            dimSinceMs = now
            if (!seesThrough) {
                scroll.pause()
                mainHandler.removeCallbacks(redrawAfterMove)
                mainHandler.postDelayed(redrawAfterMove, 290L)
            }
        }
        if (cell == null && !dim) { hideMarks(settings.reduceMotion); return }
        if (cell != null && (kotlin.math.abs(ahead) > cell.height * captureH * MAX_AHEAD ||
            kotlin.math.abs(aheadX) > cell.width * captureW * MAX_AHEAD)) { hideMarks(); return }
        val shade = when {
            !dim -> GridShade.OFF
            seesThrough -> GridShade.DARK
            else -> GridShade.LIGHT
        }
        val guide = hudView?.pip?.takeIf { settings.overlayStyle == OverlayStyle.PIP }
        val origin = hudNormRects.firstOrNull()?.takeIf { guide != null && hudView?.isMinimized == false }
        val hook = guide?.locate(if (origin != null) at else emptyMap(), gridTipsNow, origin != null && origin.x + origin.width < area.x)
        val shown = (gridMarks ?: GridMarks(this, wm, minOf(throughAlpha, 0.8f)).also { gridMarks = it })
            .show(at, gridTipsNow, base, recordedScreen.first, recordedScreen.second, area, hudNormRects, shade, dividerButton, settings.markStyle, hook, origin,
                (scrollSpeed * recordedScreen.second / captureH).toFloat(), settings.reduceMotion)
        if (!shown) guide?.locate(emptyMap(), emptyMap())
        countMarks(if (shown) at else emptyMap())
    }
    private var markCount = 0
    /** Our marks as the recording sees them. */
    private var marksInPicture = emptyMap<String, NormRect>()

    /** New suggestions on a still screen: no new picture comes, the last one is still true. */
    private fun remark(s: com.slesdrafts.slengine.model.OverlayHudState) {
        if (!s.settings.markGrid) {
            if (gridArea == null) return
            gridArea = null
            resetTracking()
            clearMarks()
            return
        }
        if (lastAnalysis?.isDraftScreen != true) return
        if (gridTips(s) == gridTipsNow) {
            if (s.settings.overlayStyle == OverlayStyle.PIP) placeMarks()
            return
        }
        // Do not leave a former hover/turn highlighted while the next search is in flight.
        gridTipsNow = emptyMap()
        hideMarks()
        requestGridScan()
    }

    private val scanLatest = Runnable {
        lastAnalysis?.let { markGrid(it, SystemClock.elapsedRealtime()) }
    }

    private fun requestGridScan() {
        visionHandler?.let {
            it.removeCallbacks(scanLatest)
            it.post(scanLatest)
        }
    }

    /** Vision thread. */
    private fun markGrid(analysis: FrameAnalysisResult, nowMs: Long) {
        lastAnalysis = analysis
        val state = SlengineSessionStore.state.value
        val areas = analysis.areas
        val on = state.settings.markGrid && analysis.isDraftScreen && tracker.suggestionsFit(analysis.isBanPhase) && areas != null && !ownAppInFront && !tracker.isFinished
        if (!on) {
            if (gridArea != null) {
                gridArea = null
                mainHandler.post { gridTipsNow = emptyMap(); resetTracking(); placeMarks() }
            }
            return
        }
        // Keep reading the draft, but don't reject a portrait while our own shade is fading.
        val marks = frameMarks ?: return
        val finder = gridFinder ?: GridFinder(assets.open("grid-ref.json").bufferedReader().use { it.readText() },
            getSharedPreferences("slengine_live", MODE_PRIVATE).getFloat("grid_unit", 0f).toDouble()).also { gridFinder = it }
        gridArea = finder.grid(areas, frameBuffer.width, frameBuffer.height)
        val button = if (state.settings.markDim || state.settings.overlayStyle == OverlayStyle.PIP) finder.dividerButton(frameBuffer, areas) else null
        val tips = if (tipsBelong(state.snapshot, tracker.currentMapInfo?.key, analysis.isBanPhase, analysis.isPickPhase)) gridTips(state) else emptyMap()
        val by = frameScroll - foundScroll
        val dx = frameScrollX - foundScrollX
        foundScroll = frameScroll
        foundScrollX = frameScrollX
        // Find likely next suggestions once per draft change, never draw them before they become tips.
        val next = (state.teamForecast?.result ?: state.evaluation)?.takeIf { it.mapKey == state.snapshot?.mapKey }?.let { e ->
            e.picks.take(AHEAD).map { it.key } + e.bans.take(AHEAD).map { it.key }
        }.orEmpty().map(com.slesdrafts.slengine.model.BrawlerCatalog::canonicalKey).toSet()
        val asked = if (next != gridNext && !pace.hot) tips.keys + next else tips.keys
        gridNext = next
        val covered = if (seesThrough) emptyList() else recentWindows.with(hudNormRects, nowMs)
        val unit = finder.unit
        val found = if (asked.isEmpty()) emptyMap() else
            finder.find(frameBuffer, areas, asked, covered, by, dx, marks).associate { it.key to it.cell }
        if (finder.unit != unit && finder.unit > 0) getSharedPreferences("slengine_live", MODE_PRIVATE).edit().putFloat("grid_unit", finder.unit.toFloat()).apply()
        if (by != 0 || dx != 0 || tips.keys != gridAsked) { gridTries = 0; gridAsked = tips.keys.toSet() }
        // Android sends no picture of a still screen: ask for a few more while the size of the grid is unknown.
        val again = found.keys.none { it in tips } && tips.isNotEmpty() && ++gridTries < 8
        val at = frameScroll
        val atX = frameScrollX
        val epoch = frameEpoch
        mainHandler.post {
            val area = gridArea ?: return@post
            if (scroll.epoch != epoch) { hudView?.invalidate(); return@post }
            val latest = SlengineSessionStore.state.value
            if (!latest.settings.markGrid || gridTips(latest) != tips) return@post
            gridTipsNow = tips
            dividerButton = button
            followed.found(found, asked, at, captureH, area, covered, atX, captureW)
            if (again) hudView?.invalidate()
            placeMarks()
        }
    }

    // ── Covered places ──

    @Volatile private var lastHudMoveMs = 0L
    /** Pictures right after a move are skipped; on a still screen this redraw brings the next one. */
    private val redrawAfterMove = Runnable { hudView?.invalidate() }
    private var lastReconnectMs = 0L
    private val askForPicture = Runnable {
        // If only the game is recorded, redrawing our window brings no picture; connecting the surface again does.
        // Only on a picture that really stands still: doing it again and again would disturb the recorded game.
        val since = SystemClock.elapsedRealtime() - lastReconnectMs
        if (inPicture?.answer != true && inPicture != null) {
            if (since > 2_000L) imageReader?.let { r ->
                lastReconnectMs = SystemClock.elapsedRealtime()
                runCatching { virtualDisplay?.surface = null; virtualDisplay?.surface = r.surface }
            } else askAgain(2_050L - since) // not forgotten, or the last change would never be read
        }
        hudView?.invalidate()
    }
    private fun askAgain(inMs: Long) { mainHandler.postDelayed(askForPicture, inMs) }
    /** One line two seconds after the last move, for error reports and the emulator test. */
    private val logState = Runnable {
        val now = SystemClock.elapsedRealtime()
        android.util.Log.i("SlengineLive", "state: last picture ${now - lastImageMs} ms, last read ${now - lastFrameMs} ms, busy=$isProcessingFrame, " +
            "noDraft=$nonDraftStreak, areas=${draftAreas != null}, window=${hudNormRects.size}, open=${openPlaces.picks}/${openPlaces.bans}, notice=${coveredPlace()?.kind}, " +
            "capture=${captureW}x$captureH, screen=${screenSize().x}x${screenSize().y}, hud=$hudNormRects, $lastReading")
    }
    // Main thread only from here on.
    private var draftAreas: DraftAreas? = null
    private var openPlaces = DraftStateTracker.Open()
    private var unreadablePick = false
    private var moveAnimator: ValueAnimator? = null

    /** Vision thread: hands the places of this draft frame (null: no draft on the screen) to the window. */
    private fun publishAreas(areas: DraftAreas?) {
        val open = tracker.open
        val unreadable = tracker.hasUnreadablePick
        mainHandler.post {
            if (hudView == null) return@post
            draftAreas = areas
            hudView?.setAreas(areas)
            openPlaces = open
            unreadablePick = unreadable
            // Never placed by hand on this screen format: make room without being asked.
            if (coveredPlace() != null && !hudPrefs.contains(posKey("x")) && moveAnimator?.isRunning != true) moveAside(remember = false)
            refreshNotice()
        }
    }

    private fun coveredPlace(): HudNotice? {
        val a = draftAreas ?: return null
        if (seesThrough || hudNormRects.isEmpty()) return null
        return OverlayPlacement.notice(hudNormRects, a, openPlaces)
    }

    /** Also runs while the window is dragged, so the notice reacts at once. */
    private fun refreshNotice() {
        val covered = coveredPlace()
        val snap = SlengineSessionStore.state.value.snapshot
        SlengineSessionStore.setNotice(when {
            covered != null -> covered.copy(blocking = covered.kind == HudNotice.Kind.PICK && snap?.phase == DraftPhase.PICK && !snap.fitsOrder)
            draftAreas != null && unreadablePick -> HudNotice(HudNotice.Kind.UNREADABLE)
            else -> null
        })
    }

    /** Slides the window to the nearest place that hides nothing; it gets smaller only if there is no room otherwise. */
    private fun moveAside(remember: Boolean = true) {
        val v = hudView ?: return
        val p = hudParams ?: return
        val a = draftAreas ?: return
        if (v.isMinimized || v.wholeScreen) return
        val s = screenSize()
        val sw = s.x.toDouble()
        val sh = s.y.toDouble()
        val m = dp(HUD_MARGIN_DP)
        var scale = v.scale
        while (true) {
            val (w, h) = v.desiredSizePx(scale)
            val spot = OverlayPlacement.free(p.x / sw, p.y / sh, w / sw, h / sh, a, m / sw, m / sh)
            if (spot != null) {
                if (scale != v.scale) v.setScale(scale)
                slideTo((spot.first * sw).roundToInt(), (spot.second * sh).roundToInt(), remember)
                return
            }
            if (scale <= FloatingHudView.MIN_SCALE) break
            scale = max(FloatingHudView.MIN_SCALE, scale - 0.07f)
        }
        // No room at all: tuck it away at the edge.
        if (remember) v.setMinimized(true)
    }

    private fun slideTo(x: Int, y: Int, remember: Boolean) {
        val p = hudParams ?: return
        val x0 = p.x
        val y0 = p.y
        moveAnimator?.cancel()
        if (SlengineSessionStore.state.value.settings.reduceMotion) {
            placeOverlay(x, y)
            if (remember) savePosition()
            return
        }
        moveAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 220L
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                val f = it.animatedValue as Float
                placeOverlay((x0 + (x - x0) * f).roundToInt(), (y0 + (y - y0) * f).roundToInt())
            }
            addListener(object : AnimatorListenerAdapter() {
                private var cancelled = false
                override fun onAnimationCancel(animation: Animator) {
                    cancelled = true
                }
                override fun onAnimationEnd(animation: Animator) {
                    if (remember && !cancelled) savePosition()
                }
            })
            start()
        }
    }

    private fun placeOverlay(x: Int, y: Int) {
        val v = hudView ?: return
        val p = hudParams ?: return
        p.x = x
        p.y = y
        applyWindows()
        publishHudRect()
    }

    private val partParams = ArrayList<WindowManager.LayoutParams>()

    /** Brings the real windows to [hudParams]: one for the classic card, several for looks that are no rectangle. */
    private fun applyWindows() {
        val wm = windowManager ?: return
        val v = hudView ?: return
        val p = hudParams ?: return
        if (v.wholeScreen) {
            p.x = 0
            p.y = 0
        }
        val parts = v.parts()
        val views = ArrayList<View>().apply { add(v); v.others?.let(::addAll) }
        // Android 12+ only lets taps through a window that is translucent enough.
        val through = v.locked
        val flags = (p.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()) or (if (through) WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE else 0)
        val alpha = if (through) TapThroughPolicy.opacity(v.state.settings.tapFade, throughAlpha) else 1f
        while (views.size > parts.size) {
            val old = views.removeAt(views.size - 1)
            partParams.removeAt(views.size)
            runCatching { wm.removeView(old) }
        }
        parts.forEachIndexed { i, r ->
            val lp = partParams.getOrNull(i) ?: WindowManager.LayoutParams().also { it.copyFrom(p); partParams.add(it) }
            val fresh = i >= views.size
            val same = !fresh && lp.x == p.x + r.left && lp.y == p.y + r.top && lp.width == r.width() && lp.height == r.height() && lp.flags == flags && lp.alpha == alpha
            lp.x = p.x + r.left
            lp.y = p.y + r.top
            lp.width = r.width()
            lp.height = r.height()
            lp.flags = flags
            lp.alpha = alpha
            if (fresh) {
                val part = HudPart(v, i)
                part.visibility = v.visibility
                views.add(part)
                runCatching { wm.addView(part, lp) }
            } else if (!same) runCatching { wm.updateViewLayout(views[i], lp) }
        }
        v.others = views.drop(1).map { it as HudPart }
        placeLock(through)
        v.invalidate()
    }

    private val throughAlpha by lazy {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
            getSystemService(android.hardware.input.InputManager::class.java)?.maximumObscuringOpacityForTouch?.coerceIn(0f, 1f) ?: 0.8f
        else 0.9f
    }

    private var lock: HudLock? = null
    private var lockParams: WindowManager.LayoutParams? = null

    /** The small lock: a window of its own above the others, only while taps go through. */
    private fun placeLock(show: Boolean) {
        val wm = windowManager ?: return
        val v = hudView
        val p = hudParams
        val spot = v?.lockSpot
        if (!show || v == null || p == null || spot == null || spot.isEmpty) {
            lock?.let { runCatching { wm.removeView(it) } }
            lock = null
            lockParams = null
            return
        }
        val s = screenSize()
        val lp = lockParams ?: WindowManager.LayoutParams().also { it.copyFrom(p); lockParams = it }
        val x = (p.x + spot.left).coerceIn(0, max(0, s.x - spot.width()))
        val y = (p.y + spot.top).coerceIn(0, max(0, s.y - spot.height()))
        val same = lp.x == x && lp.y == y && lp.width == spot.width()
        lp.x = x
        lp.y = y
        lp.width = spot.width()
        lp.height = spot.height()
        val old = lock
        if (old == null) {
            val view = HudLock(v)
            view.contentDescription = tx("Fenster bedienen", "Use the window")
            view.visibility = v.visibility
            lock = view
            runCatching { wm.addView(view, lp) }
        } else if (!same) runCatching { wm.updateViewLayout(old, lp) }
    }

    // The window comes back where the player left it, separately for upright and sideways.
    private val hudPrefs by lazy { getSharedPreferences("slengine_hud", Context.MODE_PRIVATE) }

    private fun posKey(axis: String): String {
        val s = screenSize()
        return HudPosition.key(SlengineSessionStore.state.value.settings.overlayStyle, s.x > s.y, axis)
    }

    private fun savePosition() {
        val p = hudParams ?: return
        if (hudView?.isMinimized != false || hudView?.wholeScreen == true) return
        val s = screenSize()
        val screen = HudPosition.Screen(s.x, s.y)
        // Never save transient portrait coordinates as a landscape preference.
        if (HudPosition.needsReanchor(positionedScreen, screen)) return
        val style = SlengineSessionStore.state.value.settings.overlayStyle
        hudPrefs.edit()
            .putFloat(HudPosition.key(style, screen.wide, "x"), p.x / max(1f, (s.x - p.width).toFloat()))
            .putFloat(HudPosition.key(style, screen.wide, "y"), p.y / max(1f, (s.y - p.height).toFloat()))
            .apply()
    }

    /** Saved place for this orientation, else the top right corner for Frost. */
    private fun startPosition(w: Int, h: Int): Pair<Int, Int> {
        val s = screenSize()
        val screen = HudPosition.Screen(s.x, s.y)
        val style = SlengineSessionStore.state.value.settings.overlayStyle
        val x = HudPosition.key(style, screen.wide, "x")
        val y = HudPosition.key(style, screen.wide, "y")
        positionedScreen = screen
        return HudPosition.start(screen, w, h, dp(HUD_MARGIN_DP), style,
            hudPrefs.getFloat(x, Float.NaN), hudPrefs.getFloat(y, Float.NaN))
    }

    private fun showFloatingOverlayIfPermitted() {
        if (!Settings.canDrawOverlays(this)) return
        if (hudView != null) return

        val view = FloatingHudView(
            context = this,
            onDragBy = { dx, dy -> dragOverlayBy(dx, dy) },
            onSizeChangedNeeded = { w, h -> resizeOverlay(w, h) },
            onToggleP11 = { SlengineSessionStore.updateSettings { it.copy(onlyPower11 = !it.onlyPower11) } },
            onToggleFav = { SlengineSessionStore.updateSettings { it.copy(onlyFavorites = !it.onlyFavorites) } },
            onToggleCompact = { SlengineSessionStore.updateSettings { it.copy(compactOverlay = !it.compactOverlay) } },
            onStopRequested = {
                stopEverything()
                stopSelf()
            },
            onMinimizedChanged = { minimized ->
                if (!automaticMinimize) matchHiding.manualChanged()
                onHudMinimizedChanged(minimized)
            },
            onDragEnded = { totalDx ->
                // Flicking the card into the right edge tucks it away (iPad PiP gesture).
                val p = hudParams
                val v = hudView
                if (p != null && v != null && !v.isMinimized &&
                    p.x >= screenW() - p.width - dp(2) && totalDx > dp(48)
                ) {
                    v.setMinimized(true)
                } else savePosition()
            },
            onMoveAside = { moveAside() },
            onStyleChanged = { changeLook() },
            onToggleTapThrough = { SlengineSessionStore.updateSettings { it.copy(tapThrough = !it.tapThrough) } },
            onTouchModeChanged = { applyWindows() }
        )
        view.pip.onMenuChanged = ::placeMarks
        view.pip.calm = pace.hot
        view.updateState(SlengineSessionStore.state.value)
        val (w, h) = view.desiredSizePx()
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
        val params = WindowManager.LayoutParams(
            w,
            h,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            val (startX, startY) = startPosition(w, h)
            x = startX
            y = startY
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        hudView = view
        view.motion.enter()
        hudParams = params
        val first = WindowManager.LayoutParams().apply { copyFrom(params) }
        partParams.clear()
        partParams.add(first)
        try {
            windowManager?.addView(view, first)
        } catch (e: RuntimeException) {
            // Some phones refuse the window although the permission looks fine. Live goes on, the draft is in the app.
            android.util.Log.w("SlengineLive", "window refused", e)
            windowRefused = " window refused: ${e.javaClass.simpleName},"
            hudView = null
            hudParams = null
            partParams.clear()
            return
        }
        applyWindows()
        publishHudRect()

        stateCollectJob?.cancel()
        stateCollectJob = serviceScope.launch {
            launch {
                appInFront.collect {
                    ownAppInFront = it
                    if (it) matchHiding.interrupt()
                    showWindows()
                }
            }
            launch {
                resetPlacements.collect { style ->
                    if (style == SlengineSessionStore.state.value.settings.overlayStyle) {
                        val view = hudView
                        if (view != null && view.isMinimized) view.setMinimized(false)
                        changeLook()
                    }
                }
            }
            SlengineSessionStore.state.collect { s ->
                hudView?.updateState(s)
                if (!s.settings.hideInMatch) hudView?.let { applyMatchAction(matchHiding.disabled(it.isMinimized)) }
                remark(s)
                updateRecommendationNotification(s)
            }
        }
    }

    @Volatile private var ownAppInFront = false
    private val matchHiding = MatchHiding()
    private var automaticMinimize = false

    /** On completed non-draft frames, keep checking the cheap visual cue until the match is consumed.
     * Positive OCR is performed at most once successfully; no extra OCR is needed at the boundary. */
    private fun countdownVisual(windows: List<NormRect>, blackFrame: Boolean, nowMs: Long): MatchHiding.CountdownVisual {
        val state = SlengineSessionStore.state.value.settings
        val needOutcome = com.slesdrafts.slengine.engine.FrostMatchNotebook.state.value.outcomeHintsEnabled
        val needOcr = matchStartProbe.shouldProbe(tracker.isFinished, state.hideInMatch || needOutcome, nowMs)
        val enabled = state.hideInMatch && matchHiding.waitingForMatch || matchHiding.waitingForCountdownEnd || needOcr
        if (ownAppInFront || !tracker.isFinished || blackFrame || !enabled ||
            frameBuffer.width < 320 || frameBuffer.height < 160 ||
            windows.any { it.x < MatchStartCue.RIGHT && it.x + it.width > MatchStartCue.LEFT &&
                it.y < MatchStartCue.BOTTOM && it.y + it.height > MatchStartCue.TOP }) return MatchHiding.CountdownVisual.UNKNOWN
        return if (MatchStartCue.looksPossible(frameBuffer.pixels, frameBuffer.width, frameBuffer.height))
            MatchHiding.CountdownVisual.VISIBLE else MatchHiding.CountdownVisual.ABSENT
    }

    /** Called exclusively on non-draft capture frames, once the tracker has processed the final pick. */
    private fun readMatchStartCue(nowMs: Long, visual: MatchHiding.CountdownVisual): Boolean {
        val enabled = SlengineSessionStore.state.value.settings.hideInMatch ||
            com.slesdrafts.slengine.engine.FrostMatchNotebook.state.value.outcomeHintsEnabled
        if (visual != MatchHiding.CountdownVisual.VISIBLE ||
            !matchStartProbe.shouldProbe(tracker.isFinished, enabled, nowMs)) return false
        val crop = frameBuffer.cropBitmap(RectF(MatchStartCue.LEFT, MatchStartCue.TOP,
            MatchStartCue.RIGHT, MatchStartCue.BOTTOM)) ?: return false
        val matched = try {
            MatchStartCue.matches(ocrRecognizer.recognizeScreenLabels(crop))
        } finally {
            if (!crop.isRecycled) crop.recycle()
        }
        matchStartProbe.attempted(nowMs, matched)
        return matched
    }

    /** Only on opted-in non-draft frames after a recognized countdown.
     * Two positive title/footer readings are required; screen text and images are never persisted. */
    private fun readMatchOutcome(nowMs: Long, windows: List<NormRect>, run: Long, countdown: Boolean) {
        val notebook = com.slesdrafts.slengine.engine.FrostMatchNotebook
        val enabled = notebook.state.value.outcomeHintsEnabled
        if (!enabled || ownAppInFront || !tracker.isFinished) {
            if (!enabled || !tracker.isFinished) { matchOutcomeReader.reset(); lastResultBoard = null }
            return
        }
        val current = SlengineSessionStore.matchResultAnchor()
        val board = current?.let { fresh ->
            val prior = lastResultBoard?.takeIf { it.runId == fresh.runId && it.signature == fresh.signature }
            fresh.copy(ownKey = prior?.ownKey ?: fresh.ownKey)
        }
        matchOutcomeReader.observe(enabled, draft = false, complete = true, board = board, countdown = countdown, now = nowMs)
        if (!matchOutcomeReader.shouldProbe(nowMs, draft = false, complete = true, enabled = enabled)) return
        val titleRect = RectF(.01f, .0f, .99f, .32f)
        val footerRect = RectF(.01f, .76f, .99f, 1f)
        fun covered(rect: RectF): Boolean = windows.any {
            it.x < rect.right && it.x + it.width > rect.left && it.y < rect.bottom && it.y + it.height > rect.top
        }
        if (covered(titleRect) || covered(footerRect) ||
            !com.slesdrafts.slengine.engine.MatchOutcomeCue.hasHeadlineInk(frameBuffer.pixels, frameBuffer.width, frameBuffer.height)) return
        fun read(rect: RectF): List<String> {
            val crop = frameBuffer.cropBitmap(rect) ?: return emptyList()
            return try { ocrRecognizer.recognizeScreenLabels(crop) }
            finally { if (!crop.isRecycled) crop.recycle() }
        }
        val result = com.slesdrafts.slengine.engine.MatchOutcomeCue.headline(read(titleRect))
        val finalFooter = result != null && com.slesdrafts.slengine.engine.MatchOutcomeCue.isFinalFooter(read(footerRect))
        val hint = matchOutcomeReader.accept(nowMs, result, finalFooter) ?: return
        whileLive {
            if (run != diagnosticRun || !notebook.state.value.outcomeHintsEnabled) return@whileLive
            val exact = SlengineSessionStore.state.value.savedDrafts.firstOrNull {
                it.timeMs == hint.timeMs && it.signature == hint.signature
            } ?: return@whileLive
            // No automatic result recording: only a pending, user-confirmable local hint.
            notebook.offerOutcome(hint, exact)
        }
    }

    /** Consume verified observations on the main thread, where the HUD is actually controlled. */
    private fun updateMatchMinimizer(analysis: FrameAnalysisResult, nowMs: Long, run: Long, matchStartCue: Boolean = false,
        countdownVisual: MatchHiding.CountdownVisual = MatchHiding.CountdownVisual.UNKNOWN) {
        val complete = tracker.isFinished
        val named = tracker.mapNamed
        val draft = analysis.isDraftScreen
        whileLive {
            if (run != diagnosticRun) return@whileLive
            val v = hudView ?: return@whileLive
            if (ownAppInFront) {
                matchHiding.interrupt()
                return@whileLive
            }
            val on = SlengineSessionStore.state.value.settings.hideInMatch
            applyMatchAction(matchHiding.picture(draft, complete, nowMs, on, named, v.isMinimized, matchStartCue, countdownVisual))
        }
    }

    /** The same edge tab used by a manual press; never take the window off the screen. */
    private fun applyMatchAction(action: MatchHiding.Action) {
        if (action == MatchHiding.Action.NONE) return
        val v = hudView ?: return
        automaticMinimize = true
        try {
            v.setMinimized(action == MatchHiding.Action.MINIMIZE)
        } finally {
            automaticMinimize = false
        }
        android.util.Log.i("SlengineLive", "window: ${if (v.isMinimized) "minimized for the match" else "back"}")
        lastNotifText = null
        updateRecommendationNotification(SlengineSessionStore.state.value)
    }

    /** Puts all windows on or off the screen, only off while our own app is in front. */
    private fun showWindows() {
        val v = hudView ?: return
        val views = listOf(v) + v.others.orEmpty() + listOfNotNull(lock)
        val show = !ownAppInFront
        if (!show) clearMarks()
        if (show && v.visibility == View.GONE) v.motion.enter()
        views.forEach { it.visibility = if (show) View.VISIBLE else View.GONE }
        publishHudRect()
        SlengineSessionStore.state.value.let { lastNotifText = null; updateRecommendationNotification(it) }
    }

    /** Another look: to its own place. */
    private fun changeLook() {
        val v = hudView ?: return
        val p = hudParams ?: return
        val (w, h) = v.desiredSizePx()
        moveAnimator?.cancel()
        v.motion.enter()
        val (x, y) = startPosition(w, h)
        p.width = w
        p.height = h
        p.x = x
        p.y = y
        applyWindows()
        publishHudRect()
    }

    private var restoreX = -1

    /** After a rotation: to the place saved for this format (or the right edge when collapsed). */
    private fun reanchorOverlayAfterRotation() {
        val v = hudView ?: return
        val p = hudParams ?: return
        val (w, h) = v.desiredSizePx()
        val dm = screenSize()
        p.width = w
        p.height = h
        moveAnimator?.cancel()
        // Places found in the old format are wrong in the new one, also those of a picture that is still being read.
        followed.clear()
        scroll.reset()
        clearMarks()
        draftAreas = null
        val (startX, startY) = startPosition(w, h)
        p.x = if (v.isMinimized) max(0, dm.x - w) else startX
        p.y = if (v.isMinimized) p.y.coerceIn(0, max(0, dm.y - h)) else startY
        restoreX = -1
        applyWindows()
        publishHudRect()
    }

    /**
     * Real screen size in px, like the capture. `resources.displayMetrics` of the service can be stale or
     * smaller than the screen (seen on a tablet: the collapsed tab stuck in the middle of the screen).
     */
    private fun screenSize(): android.graphics.Point {
        val pt = android.graphics.Point()
        try {
            val dm = DisplayMetrics()
            @Suppress("DEPRECATION")
            windowManager?.defaultDisplay?.getRealMetrics(dm)
            pt.set(dm.widthPixels, dm.heightPixels)
        } catch (_: Exception) {
        }
        if (pt.x <= 0 || pt.y <= 0) pt.set(resources.displayMetrics.widthPixels, resources.displayMetrics.heightPixels)
        return pt
    }

    private fun screenW(): Int = screenSize().x

    /** Where the HUD sits, normalized to the screen = to the capture. Recognition skips that area. */
    @Volatile private var hudNormRects: List<NormRect> = emptyList()
    private val recentWindows = RecentWindows()

    private fun publishHudRect() {
        val p = hudParams
        recentWindows.left(hudNormRects, SystemClock.elapsedRealtime())
        if (p == null || hudView?.visibility != View.VISIBLE) {
            hudNormRects = emptyList()
            return
        }
        val s = screenSize()
        lastHudMoveMs = SystemClock.elapsedRealtime()
        mainHandler.removeCallbacks(redrawAfterMove)
        mainHandler.postDelayed(redrawAfterMove, 320L)
        mainHandler.removeCallbacks(logState)
        mainHandler.postDelayed(logState, 2_000L)
        val next = hudView!!.screenRects(p.x, p.y, s.x, s.y)
        if (next != hudNormRects) clearMarks()
        hudNormRects = next
        refreshNotice()
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).roundToInt()

    /** Pins the collapsed tab to the right edge; expanding returns to where the card was. */
    private fun onHudMinimizedChanged(minimized: Boolean) {
        val v = hudView ?: return
        val p = hudParams ?: return
        val dm = screenSize()
        if (minimized) {
            restoreX = p.x
            p.x = max(0, dm.x - p.width)
        } else {
            val fallback = dm.x - p.width - dp(HUD_MARGIN_DP)
            p.x = (if (restoreX >= 0) restoreX else fallback).coerceIn(0, max(0, dm.x - p.width))
        }
        v.motion.enter()
        p.y = p.y.coerceIn(0, max(0, dm.y - p.height))
        applyWindows()
        publishHudRect()
    }

    private fun dragOverlayBy(dx: Int, dy: Int) {
        val v = hudView ?: return
        val p = hudParams ?: return
        val dm = screenSize()
        moveAnimator?.cancel()
        p.x = if (v.isMinimized) max(0, dm.x - p.width) else (p.x + dx).coerceIn(0, max(0, dm.x - p.width))
        p.y = (p.y + dy).coerceIn(0, max(0, dm.y - p.height))
        applyWindows()
        publishHudRect()
    }

    private fun resizeOverlay(w: Int, h: Int) {
        val v = hudView ?: return
        val p = hudParams ?: return
        val dm = screenSize()
        val style = SlengineSessionStore.state.value.settings.overlayStyle
        if (style != OverlayStyle.KLASSISCH && !v.isMinimized) {
            // The stash has its own restoreX flow. Apart from that manual state, changing
            // Frost's size keeps the position fraction the user saved for this orientation.
            val oldWasStash = p.width == (FloatingHudView.STASH_W_DP * resources.displayMetrics.density).toInt()
            if (style == OverlayStyle.FROST) {
                // restoreX was already applied before restoring a manually stashed Frost window.
                // Do not run the expansion adjustment a second time when leaving the edge tab.
                if (!oldWasStash) {
                    p.x = OverlayPlacement.resizedPosition(p.x, p.width, w, dm.x)
                    p.y = OverlayPlacement.resizedPosition(p.y, p.height, h, dm.y)
                }
            } else {
                // The legacy looks grow away from the edge they stand at.
                if (p.x + p.width / 2 > dm.x / 2) p.x += p.width - w
                if (p.y + p.height / 2 > dm.y / 2) p.y += p.height - h
            }
        }
        p.width = w
        p.height = h
        p.x = if (v.isMinimized) max(0, dm.x - w) else p.x.coerceIn(0, max(0, dm.x - w))
        p.y = p.y.coerceIn(0, max(0, dm.y - h))
        applyWindows()
        publishHudRect()
    }

    private fun releaseProjection() {
        val mp = mediaProjection
        mediaProjection = null
        virtualDisplay?.release()
        virtualDisplay = null
        imageReader?.setOnImageAvailableListener(null, null)
        imageReader?.close()
        imageReader = null
        mp?.stop()
    }

    private fun stopEverything() {
        diagnosticCollectJob?.cancel()
        diagnosticCollectJob = null
        DraftDiagnostics.live.stop(diagnosticRun, SystemClock.elapsedRealtime())
        FrostTechnicalMetrics.onLiveStopped()
        watchHeat(false)
        stateCollectJob?.cancel()
        stateCollectJob = null
        moveAnimator?.cancel()
        mainHandler.removeCallbacks(redrawAfterMove)
        mainHandler.removeCallbacks(askForPicture)
        mainHandler.removeCallbacks(logState)
        draftAreas = null
        gridArea = null
        resetTracking()
        hudView?.let { v ->
            v.others?.forEach { part -> runCatching { windowManager?.removeView(part) } }
            v.others = null
            try {
                windowManager?.removeView(v)
            } catch (_: Exception) {
            }
        }
        placeLock(false)
        clearMarks()
        gridMarks = null
        hudView = null
        hudNormRects = emptyList()
        partParams.clear()
        hudParams = null
        positionedScreen = null

        releaseProjection()

        visionHandler?.post { ocrRecognizer.close() }
        visionThread?.quitSafely()
        visionThread = null
        visionHandler = null
        MirrorRelay.server.isIngestActive = false
        relayThread?.quitSafely()
        relayThread = null
        relayHandler = null

        frameBitmap = null
        frameCopyScratch = IntArray(0)
        tracker.reset()
        player.reset()
        pace.draftGone()
        matchHiding.reset()
        analyzer.resetCache()
        SlengineSessionStore.setLiveActive(false, "")
    }

    /** Android ends the recording by itself, for example when the only recorded app is closed; the window then just vanished. */
    private fun tellEnded() {
        val again = Intent(this, com.slesdrafts.slengine.MainActivity::class.java).setAction(LiveReminderService.ACTION_START_LIVE)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val n = NotificationCompat.Builder(this, CHANNEL_ID).setSmallIcon(com.slesdrafts.slengine.R.drawable.ic_stat_slengine)
            .setContentTitle(tx("Live wurde beendet", "Live has ended"))
            .setContentText(tx("Android hat die Aufnahme beendet. Tippen, um Live neu zu starten.", "Android stopped the recording. Tap to start Live again."))
            .setContentIntent(PendingIntent.getActivity(this, 4, again, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            .setAutoCancel(true).build()
        try {
            getSystemService(NotificationManager::class.java)?.notify(ENDED_NOTIF_ID, n)
        } catch (_: SecurityException) {
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Slengine Frost Live",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = tx("Läuft, solange Live an ist", "Shown while Live is on")
            }
            nm.createNotificationChannel(channel)
        }
    }

    private var lastNotifText: String? = null

    /** iOS `DraftNotificationService.postRecommendationBanner`: the top suggestion in the (silent) service notification. */
    private fun updateRecommendationNotification(s: com.slesdrafts.slengine.model.OverlayHudState) {
        val snap = s.snapshot ?: return
        val eval = s.evaluation ?: return
        if (eval.mapKey != snap.mapKey) return
        val eng = s.settings.english
        val text = when {
            snap.phase == com.slesdrafts.slengine.model.DraftPhase.BAN -> eval.bans.firstOrNull()?.let {
                (if (eng) L("Top ban: ") else "Top-Ban: ") + it.displayName
            }
            snap.phase == com.slesdrafts.slengine.model.DraftPhase.FINISHED ->
                (if (eng) L("Draft done · Blue ") else "Draft fertig · Blau ") + "${eval.bluePercent}%"
            eval.activeTeam != snap.currentTurnTeam -> null
            else -> eval.picks.firstOrNull()?.let { top ->
                val name = if (snap.isDoublePickTurn && top.partnerName != null) "${top.displayName} + ${top.partnerName}" else top.displayName
                val who = if (eval.activeTeam == com.slesdrafts.slengine.model.TeamColor.RED) (if (eng) L("Enemy: ") else "Gegner: ") else "#1 Pick: "
                "$who$name · ${top.winPercent}%"
            }
        } ?: return
        if (text == lastNotifText) return
        lastNotifText = text
        val nm = getSystemService(NotificationManager::class.java) ?: return
        try {
            nm.notify(NOTIF_ID, buildNotification("${com.slesdrafts.slengine.model.MapCatalog.shownName(snap.mapKey, snap.mapName)} · Slengine Frost", text))
        } catch (_: SecurityException) {
        }
    }

    private fun buildNotification(
        title: String = tx("Slengine Frost Live läuft", "Slengine Frost Live is on"),
        text: String = tx("Öffne Brawl Stars und starte einen Draft", "Open Brawl Stars and start a draft")
    ): Notification {
        val openIntent = Intent(this, MainActivity::class.java)
        val openPi = PendingIntent.getActivity(this, 0, openIntent, PendingIntent.FLAG_IMMUTABLE)
        val stopIntent = Intent(this, LiveOverlayService::class.java).apply { action = ACTION_STOP }
        val stopPi = PendingIntent.getService(this, 1, stopIntent, PendingIntent.FLAG_IMMUTABLE)
        val showPi = PendingIntent.getService(this, 2, Intent(this, LiveOverlayService::class.java).apply { action = ACTION_SHOW }, PendingIntent.FLAG_IMMUTABLE)

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_slengine)
            .setContentTitle(title)
            .setContentText(text)
            .setOnlyAlertOnce(true)
            .setContentIntent(openPi)
            .apply { if (hudView?.isMinimized == true) addAction(0, tx("Overlay zeigen", "Show overlay"), showPi) }
            .addAction(0, tx("Live stoppen", "Stop live"), stopPi)
            .setOngoing(true)
            .build()
    }
}
