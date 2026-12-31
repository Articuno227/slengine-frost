package com.slesdrafts.slengine.engine

import com.slesdrafts.slengine.model.L
import com.slesdrafts.slengine.model.SlesLang
import com.slesdrafts.slengine.model.tx
import android.content.Context
import android.graphics.Bitmap
import com.slesdrafts.slengine.model.BrawlerCatalog
import com.slesdrafts.slengine.model.ConnectedAccount
import com.slesdrafts.slengine.model.DraftMapInfo
import com.slesdrafts.slengine.model.DraftPhase
import com.slesdrafts.slengine.model.DraftSnapshot
import com.slesdrafts.slengine.model.MapCatalog
import com.slesdrafts.slengine.model.OverlayHudState
import com.slesdrafts.slengine.model.PickHistoryEntry
import com.slesdrafts.slengine.model.SlengineEvaluation
import com.slesdrafts.slengine.model.SlengineSettings
import com.slesdrafts.slengine.model.TapThroughPolicy
import com.slesdrafts.slengine.model.TeamColor
import com.slesdrafts.slengine.vision.ArgbFrameBuffer
import com.slesdrafts.slengine.vision.DraftFrameAnalyzer
import com.slesdrafts.slengine.vision.DraftStateTracker
import com.slesdrafts.slengine.vision.MapOcrRecognizer
import com.slesdrafts.slengine.vision.ReferenceMatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Central state hub connecting LiveOverlayService (MediaProjection + Floating HUD) and the Jetpack Compose UI.
 */
object SlengineSessionStore {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private lateinit var appContext: Context
    lateinit var accountService: AccountEloService
        private set

    private val _state = MutableStateFlow(OverlayHudState(strictLiveAdvice = true))
    val state: StateFlow<OverlayHudState> = _state.asStateFlow()

    private var evalJob: Job? = null
    private var lastEvalKey: EvaluationKey? = null
    private var draftRun = 0
    private var lastDraftMapKey: String? = null
    @Volatile internal var manualMyBlueSlot: Int? = null
        private set
    private val ownerMove = PendingOwnerMove()

    lateinit var archive: DraftArchive
        private set

    fun toggleComfort(key: String) {
        archive.toggleComfort(key)
        _state.update { it.copy(comfortKeys = archive.comfortKeys) }
    }

    /** History preferences are local; do not reevaluate the current or archived draft. */
    fun chooseHistoryComfort(key: String, choice: ComfortChoice) {
        val current = _state.value
        val before = ComfortLists(archive.comfortKeys, current.settings.lessComfortableKeys.toSet())
        val after = before.choose(key, choice)
        if (after == before) return
        archive.setComfortKeys(after.comfortable)
        val settings = current.settings.copy(lessComfortableKeys = after.lessComfortable.sorted())
        if (settings != current.settings) saveSettings(settings)
        _state.update { it.copy(comfortKeys = after.comfortable, settings = settings) }
    }

    fun deleteSaved(timeMs: Long) {
        archive.delete(timeMs)
        FrostMatchNotebook.archiveDeleted(timeMs)
        _state.update { it.copy(savedDrafts = archive.drafts) }
    }

    private fun edit(transform: (DraftSnapshot) -> DraftSnapshot) {
        val current = state.value.snapshot ?: return
        val next = transform(current)
        if (next != current) applyManualDraft(next)
    }

    fun undo() = edit(DraftEditor::undo)

    fun placeNext(key: String, asBan: Boolean, partner: String? = null) = edit {
        DraftEditor.place(it, key, asBan, partner)
    }

    fun changeSlot(team: TeamColor, index: Int, ban: Boolean, key: String?) = edit {
        DraftEditor.edit(it, team, index, ban, key)
    }

    fun setBanPhase(ban: Boolean) {
        val d = _state.value.snapshot ?: return
        if (d.totalPicks == 0) applyManualDraft(d.copy(phase = if (ban) DraftPhase.BAN else DraftPhase.PICK))
    }

    /** Opens a saved draft again. */
    fun openSaved(draft: SavedDraft) {
        startDraftRun()
        val snap = draft.toSnapshot()
        lastDraftMapKey = snap.mapKey
        archive.markKnown(snap)
        _state.update { it.copy(snapshot = snap, evaluation = null, pickHistory = draft.history) }
        gradeMissingPicks(snap)
        triggerEvaluate(snap, force = true)
    }

    /** Saves a finished draft once all numbers for exactly this draft are there. */
    private fun archiveIfFinished() {
        val s = _state.value
        val d = s.snapshot ?: return
        val e = s.evaluation ?: return
        if (!::archive.isInitialized || d.totalPicks < 6 || s.isEvaluating || e.activeTeam != null || e.mapKey != d.mapKey || s.pickHistory.size < 6) return
        archive.record(d, e.bluePercent, s.pickHistory)
        _state.update { it.copy(savedDrafts = archive.drafts) }
    }

    fun init(context: Context) {
        try {
            val pi = context.packageManager.getPackageInfo(context.packageName, 0)
            val code = if (android.os.Build.VERSION.SDK_INT >= 28) pi.longVersionCode else @Suppress("DEPRECATION") pi.versionCode.toLong()
            SlesdraftsApp.setVersion(pi.versionName, code)
        } catch (_: Exception) {
        }
        if (::appContext.isInitialized) return
        appContext = context.applicationContext
        MapCatalog.init(appContext)
        com.slesdrafts.slengine.model.FigureCatalog.init(appContext)
        BuildAdvice.init(appContext)
        ReferenceMatcher.loadBundledIfNeeded(appContext)
        accountService = AccountEloService(appContext)
        archive = DraftArchive(appContext.getSharedPreferences("slengine_archive", Context.MODE_PRIVATE))
        loadCachedBoost(appContext)

        SlesLang.init(appContext)
        com.slesdrafts.slengine.update.News.init(appContext)
        val settings = loadSettings()
        SlesLang.set(settings.language)
        accountService.syncFallbackRank(settings.rankBlue)
        _state.value = OverlayHudState(
            strictLiveAdvice = true,
            settings = settings,
            account = accountService.activeAccount,
            eloEstimate = accountService.lobbyEloEstimate,
            comfortKeys = archive.comfortKeys,
            savedDrafts = archive.drafts
        )

        // A limit can come from portraits, profile or reference requests, not only from
        // the draft engine. Stop obsolete work and publish a visible warning everywhere.
        scope.launch {
            combine(SlesdraftsApp.dailyLimitUntil, SlesdraftsApp.pauseUntil) { _, _ -> Unit }.collect {
                serverBlockMessage()?.let { message ->
                    evalJob?.cancel()
                    clearForecasts()
                    _state.update { it.copy(evaluation = null, isEvaluating = false, evaluationError = message) }
                }
            }
        }

        // Startup uses bundled/persisted recognition, maps and account data only.
        // No startup server refresh task or polling schedule.
        FrostMatchNotebook.init(appContext) { scores ->
            _state.update { it.copy(localMatchFamiliarity = scores) }
        }
        com.slesdrafts.slengine.service.FrostTechnicalMetrics.init(appContext)
        scope.launch(Dispatchers.IO) {
            RankedTable.init(appContext)
            com.slesdrafts.slengine.service.FrostPortraitFallback.prepare(appContext)
        }
    }

    fun setUpdate(change: (com.slesdrafts.slengine.update.AppUpdate?) -> com.slesdrafts.slengine.update.AppUpdate?) =
        _state.update { it.copy(update = change(it.update)) }

    fun setLiveActive(active: Boolean, statusText: String) {
        com.slesdrafts.slengine.update.AppUpdater.used()
        if (active && !state.value.isLiveActive) {
            // Never show a hand-edited or archived board over the start of a real match.
            startDraftRun()
            manualMyBlueSlot = null
            lastDraftMapKey = null
            if (::accountService.isInitialized) {
                accountService.markDraftStarted()
            }
            _state.update { it.copy(snapshot = null, pickHistory = emptyList(), newDraftBannerMap = null, eloEstimate = null) }
        }
        _state.update {
            it.copy(isLiveActive = active, statusText = statusText, notice = null, readingMap = false, mapUnreadable = false,
                captureProblem = com.slesdrafts.slengine.service.CaptureWatch.Problem.NONE)
        }
        if (_state.value.snapshot == null) dropEvaluation() else if (!active) clearForecasts()
    }

    /** No draft, no answer: one still on its way (or its error message) belongs to the draft before. */
    private fun dropEvaluation() {
        ownerMove.reset()
        clearForecasts()
        evalJob?.cancel()
        lastEvalKey = null
        _state.update { it.copy(evaluation = null, isEvaluating = false, evaluationError = null) }
    }

    fun setNotice(notice: com.slesdrafts.slengine.service.HudNotice?) {
        if (_state.value.notice != notice) _state.update { it.copy(notice = notice) }
    }

    fun updateLiveStatus(statusText: String, diagnostic: String = "", readingMap: Boolean = false, mapUnreadable: Boolean = false) {
        _state.update { it.copy(statusText = statusText, diagnosticText = diagnostic, readingMap = readingMap, mapUnreadable = mapUnreadable) }
    }

    /** The next draft runs and its map cannot be read: neither the old board nor the old map may stand there any longer. */
    fun dropOldDraft() {
        if (_state.value.snapshot == null) return
        newDraftSeenSince = 0L
        lastDraftMapKey = "" // whatever map comes now starts a new draft
        _state.update { it.copy(snapshot = null, pickHistory = emptyList()) }
        dropEvaluation()
    }

    fun setCaptureProblem(problem: com.slesdrafts.slengine.service.CaptureWatch.Problem) {
        if (_state.value.captureProblem != problem) _state.update { it.copy(captureProblem = problem) }
    }

    fun onLiveSnapshot(snapshot: DraftSnapshot, diagnostic: String, resumedAtPicks: Boolean = false,
                       coming: DraftStateTracker.Coming? = null, ownerMoving: Boolean = false) {
        val effectiveSnap = if (manualMyBlueSlot != null) {
            snapshot.copy(myBlueSlot = manualMyBlueSlot)
        } else snapshot

        val isNewMap = lastDraftMapKey != null && lastDraftMapKey != effectiveSnap.mapKey
        val prev = _state.value.snapshot
        // A confirmed return to picks after a match is stronger than the partial-board guard,
        // even if the same map came up twice and the new bans were missed.
        if (resumedAtPicks) newDraftSeenSince = 0L
        // iOS `LiveDraftHold`: after the draft the finished board stays until a really new draft shows up.
        if (!resumedAtPicks && prev != null && (prev.phase == DraftPhase.FINISHED || prev.totalPicks >= 6) && !isSameDraft(prev, effectiveSnap) && !isReopened(prev, effectiveSnap)) {
            // iOS 33e9be4/003f2f4: a complete held draft is replaced only when shouldKeepHeld says so for
            // ≥ 3 s without a gap > 3 s; every "keep" frame starts over. The same draft passes at once.
            val now = System.currentTimeMillis()
            if (shouldKeepHeld(prev, effectiveSnap)) {
                newDraftSeenSince = 0L
                _state.update { it.copy(diagnosticText = diagnostic) }
                return
            }
            if (newDraftSeenSince == 0L || now - lastNewDraftSeenAt > 3_000L) newDraftSeenSince = now
            lastNewDraftSeenAt = now
            // The tracker has already made sure of a ban phase over several pictures.
            if (effectiveSnap.phase != DraftPhase.BAN && now - newDraftSeenSince < 3_000L) {
                _state.update { it.copy(diagnosticText = diagnostic) }
                return
            }
            newDraftSeenSince = 0L
        }
        val isFreshReset = resumedAtPicks || (prev != null && prev.totalPicks > 0 && effectiveSnap.totalPicks == 0)
        if (isNewMap || isFreshReset) {
            lastDraftMapKey = effectiveSnap.mapKey
            startDraftRun()
            accountService.markDraftStarted()
            _state.update {
                it.copy(
                    pickHistory = emptyList(),
                    evaluation = null,
                    newDraftBannerMap = MapCatalog.shownName(effectiveSnap.mapKey, effectiveSnap.mapName),
                    eloEstimate = accountService.lobbyEloEstimate
                )
            }
            scope.launch {
                delay(2600L)
                _state.update { it.copy(newDraftBannerMap = null) }
            }
        } else if (lastDraftMapKey == null) {
            lastDraftMapKey = effectiveSnap.mapKey
        }

        // A candidate row is not a third (generic) request between two known owners.
        // A manual choice has already taken precedence in effectiveSnap.
        val deferred = ownerMove.hold(ownerMoving, effectiveSnap, _state.value)
        val boardChanged = deferred || prev?.changeSignature != effectiveSnap.changeSignature
        val promotion = if (deferred) {
            liveTeams.reset()
            evalJob?.cancel()
            lastEvalKey = null
            null
        } else {
            val restored = ownerMove.resume(effectiveSnap, _state.value)
            if (restored != null && !SlesdraftsApp.isBlocked) LiveTeamFlow.Promotion(ready = restored)
            else if (boardChanged) liveTeams.confirm(effectiveSnap) else null
        }
        val sameHover = prev?.hoveringBlue == effectiveSnap.hoveringBlue && prev?.hoveringRed == effectiveSnap.hoveringRed
        val oldSettings = _state.value.settings
        val draftSettings = TapThroughPolicy.onAcceptedDraft(oldSettings, effectiveSnap.phase,
            prev == null || isNewMap || isFreshReset)
        if (draftSettings != oldSettings) saveSettings(draftSettings)

        _state.update {
            it.copy(
                settings = draftSettings,
                snapshot = effectiveSnap,
                readingMap = false,
                isEvaluating = !deferred && it.isEvaluating,
                evaluation = if (boardChanged) promotion?.ready else it.evaluation,
                quickTeam = if (boardChanged) promotion?.quick else it.quickTeam?.takeIf { q ->
                    sameHover || q.board.changeSignature == effectiveSnap.changeSignature
                },
                teamForecast = it.teamForecast?.takeIf { !boardChanged && sameHover },
                diagnosticText = diagnostic,
                statusText = when (effectiveSnap.phase) {
                    DraftPhase.BAN -> "${MapCatalog.shownName(effectiveSnap.mapKey, effectiveSnap.mapName)} · " + tx("Ban-Phase", "Ban Phase")
                    DraftPhase.FINISHED -> "${MapCatalog.shownName(effectiveSnap.mapKey, effectiveSnap.mapName)} · " + tx("Draft fertig", "Draft done")
                    else -> "${MapCatalog.shownName(effectiveSnap.mapKey, effectiveSnap.mapName)} · Live (${effectiveSnap.totalPicks}/6)"
                }
            )
        }

        if (deferred) return
        // Publish the team pick before historical grading.
        triggerEvaluate(effectiveSnap, force = false, promotion = promotion)
        liveTeams.prepare(coming?.draft?.copy(myBlueSlot = effectiveSnap.myBlueSlot), coming?.sure == true)
        gradeMissingPicks(effectiveSnap)
    }

    /** Season boosts use only a previously saved copy; no background network refresh. */
    private fun loadCachedBoost(ctx: Context) {
        val prefs = ctx.getSharedPreferences("slengine_boost", Context.MODE_PRIVATE)
        prefs.getString("boost_v1", null)?.let { com.slesdrafts.slengine.model.BoostCatalog.load(it) }
    }

    private var newDraftSeenSince = 0L
    private var lastNewDraftSeenAt = 0L

    private fun heldKeys(d: DraftSnapshot) = (d.bluePicks + d.redPicks + d.bans + d.blueBans + d.redBans)
        .map { BrawlerCatalog.canonicalKey(it) }.toSet()

    /** iOS 003f2f4 `LiveDraftHold.isSameDraft`: same map, same pick count, content a non-empty subset. */
    internal fun isSameDraft(held: DraftSnapshot, incoming: DraftSnapshot): Boolean {
        val inKeys = heldKeys(incoming)
        return inKeys.isNotEmpty() && heldKeys(held).containsAll(inKeys) &&
            incoming.totalPicks == held.totalPicks && incoming.mapKey == held.mapKey
    }

    /**
     * The last pick was taken back: same map and bans, five of the six picks. Only the tracker itself reopens a finished
     * draft, and only while the game still lets choose.
     */
    internal fun isReopened(held: DraftSnapshot, incoming: DraftSnapshot): Boolean =
        held.totalPicks == 6 && incoming.totalPicks == 5 && incoming.phase == DraftPhase.PICK && incoming.mapKey == held.mapKey &&
            incoming.bans.isNotEmpty() && incoming.bans.toSet() == held.bans.toSet() &&
            held.bluePicks.containsAll(incoming.bluePicks) && held.redPicks.containsAll(incoming.redPicks)

    /**
     * iOS 003f2f4 `LiveDraftHold.shouldKeepHeld` (website `lvSperren`, live-ui.js Build 336): a complete draft
     * is released only by a ban phase, or, if that was missed, by another map with brawlers the held draft
     * doesn't have. The map name is read only every second or so, so a frame without it says nothing: asking for it in
     * every frame held the old result for good.
     */
    internal fun shouldKeepHeld(held: DraftSnapshot, incoming: DraftSnapshot): Boolean {
        if (held.totalPicks == 0) return false
        if (incoming.mapKey.isEmpty()) return true
        if (incoming.phase == DraftPhase.BAN) return false
        val inKeys = heldKeys(incoming)
        if (held.mapKey.isNotEmpty() && held.mapKey != incoming.mapKey && inKeys.isNotEmpty() &&
            !heldKeys(held).containsAll(inKeys)) return false
        return true
    }

    fun applyManualDraft(snapshot: DraftSnapshot) {
        ownerMove.reset()
        clearForecasts()
        val prev = _state.value.snapshot
        if (prev != null && prev.mapKey != snapshot.mapKey) {
            startDraftRun()
            _state.update { it.copy(pickHistory = emptyList()) }
        }
        lastDraftMapKey = snapshot.mapKey
        val present = (snapshot.bluePicks.map { gradeId(it, TeamColor.BLUE) } + snapshot.redPicks.map { gradeId(it, TeamColor.RED) }).toSet()
        _state.update { s ->
            s.copy(snapshot = snapshot, evaluation = s.evaluation.takeIf { prev?.changeSignature == snapshot.changeSignature },
                pickHistory = s.pickHistory.filter { gradeId(it.brawlerKey, it.team) in present })
        }
        gradeMissingPicks(snapshot)
        triggerEvaluate(snapshot, force = state.value.evaluation == null && !state.value.isEvaluating)
    }

    fun selectMap(map: DraftMapInfo, phase: DraftPhase = DraftPhase.PICK) {
        val cur = _state.value.snapshot
        val next = DraftSnapshot(
            mapKey = map.key,
            mapName = map.name,
            modeKey = map.modeKey,
            phase = phase,
            firstPick = cur?.firstPick ?: TeamColor.BLUE,
            bluePicks = emptyList(),
            redPicks = emptyList(),
            bans = emptyList(),
            myBlueSlot = manualMyBlueSlot
        )
        startDraftRun()
        lastDraftMapKey = map.key
        accountService.markDraftStarted()
        _state.update { it.copy(snapshot = next, evaluation = null, pickHistory = emptyList(), eloEstimate = accountService.lobbyEloEstimate) }
        triggerEvaluate(next, force = true)
    }

    fun toggleFirstPick() {
        val cur = _state.value.snapshot ?: return
        applyManualDraft(cur.copy(firstPick = cur.firstPick.opponent))
    }

    fun resetDraft(phase: DraftPhase = DraftPhase.PICK) {
        if (_state.value.isLiveActive) {
            startDraftRun()
            lastDraftMapKey = null
            _state.update { it.copy(snapshot = null, evaluation = null, pickHistory = emptyList()) }
            dropEvaluation()
            return
        }
        val cur = _state.value.snapshot
        val map = cur?.let { MapCatalog.mapForKey(it.mapKey) } ?: MapCatalog.maps.firstOrNull() ?: MapCatalog.defaultMaps.first()
        selectMap(map, phase)
    }

    fun toggleManualMyBlueSlot(slot: Int) {
        manualMyBlueSlot = if (manualMyBlueSlot == slot) null else slot
        val cur = _state.value.snapshot ?: return
        applyManualDraft(cur.copy(myBlueSlot = manualMyBlueSlot))
    }

    fun updateSettings(transform: (SlengineSettings) -> SlengineSettings) {
        val previous = state.value.settings
        val updated = transform(previous).withoutRetiredOverlayOptions()
        if (updated == previous) return
        saveSettings(updated)
        SlesLang.set(updated.language)
        accountService.syncFallbackRank(updated.rankBlue)
        _state.update { it.copy(settings = updated, eloEstimate = accountService.lobbyEloEstimate) }
        _state.value.snapshot?.let { triggerEvaluate(it, force = false) }
    }

    suspend fun connectAccount(rawTag: String): Result<ConnectedAccount> {
        val res = accountService.connect(rawTag)
        res.onSuccess { acc ->
            _state.update { it.copy(account = acc, eloEstimate = accountService.lobbyEloEstimate) }
            _state.value.snapshot?.let { triggerEvaluate(it, force = true) }
        }
        return res
    }

    /** User-triggered refresh of the connected profile; the app does not schedule it. */
    suspend fun refreshAccount(onlyIfOld: Boolean): Boolean {
        val acc = accountService.activeAccount ?: return false
        if (onlyIfOld && System.currentTimeMillis() - acc.loadedAtMs < REFRESH_ACCOUNT_MS) return false
        val new = accountService.connect(acc.tag, refresh = true).getOrNull() ?: return false
        _state.update { if (it.account?.tag == new.tag) it.copy(account = new, eloEstimate = accountService.lobbyEloEstimate) else it }
        _state.value.snapshot?.let { triggerEvaluate(it, force = false) }
        return true
    }

    private const val REFRESH_ACCOUNT_MS = 6 * 3_600_000L

    /** Explicit maintenance action only; never refresh references during an active capture. */
    suspend fun refreshDraftData(source: DraftDataSource): Boolean {
        if (!::appContext.isInitialized || state.value.isLiveActive) return false
        return ManualDraftData.refresh(appContext, source)
    }

    fun disconnectAccount() {
        accountService.disconnect()
        _state.update { it.copy(account = null, eloEstimate = accountService.lobbyEloEstimate) }
        _state.value.snapshot?.let { triggerEvaluate(it, force = true) }
    }

    /** Instant single-shot screenshot analyzer (pick any screenshot from Gallery!). */
    suspend fun analyzeScreenshot(bitmap: Bitmap, onRead: () -> Unit = {}): String = withContext(Dispatchers.Default) {
        ReferenceMatcher.loadBundledIfNeeded(appContext)
        val buf = ArgbFrameBuffer()
        if (!buf.loadFromBitmap(bitmap, 960)) return@withContext tx("Bild zu klein.", "Image too small.")
        val analyzer = DraftFrameAnalyzer()
        val analysis = analyzer.analyze(buf)
        if (!analysis.isDraftScreen) {
            return@withContext tx("Kein Draft im Bild gefunden. Nimm einen Screenshot, auf dem der ganze Draft zu sehen ist.", "No draft found. Use a screenshot that shows the whole draft.")
        }

        val ocr = MapOcrRecognizer()
        val byName = runCatching {
            com.slesdrafts.slengine.vision.MapNameMatcher(com.slesdrafts.slengine.vision.GameFontRenderer(appContext))
                .match(analysis.mapNameText, analysis.modeColorHint)
        }.getOrNull()
        var mapRes = byName?.takeIf { it.sure }?.let {
            com.slesdrafts.slengine.vision.MapRecognitionResult(it.map, it.score, it.map.name)
        } ?: analysis.mapHeaderNormalizedRect?.let { rect ->
            buf.cropBitmap(rect)?.let { crop ->
                try {
                    ocr.recognizeMap(crop, analysis.modeColorHint)
                } finally {
                    if (!crop.isRecycled) crop.recycle()
                }
            }
        }
        if (mapRes == null && byName != null) {
            mapRes = com.slesdrafts.slengine.vision.MapRecognitionResult(byName.map, byName.score, byName.map.name)
        }
        if (mapRes == null && analysis.mapTextVectors.isNotEmpty()) {
            ReferenceMatcher.matchMap(analysis.mapTextVectors, analysis.modeColorHint)?.let { m ->
                MapCatalog.mapForKey(m.key)?.let { info ->
                    mapRes = com.slesdrafts.slengine.vision.MapRecognitionResult(info, m.score.toDouble(), info.name)
                }
            }
        }

        val fallbackMap = mapRes?.map
            ?: _state.value.snapshot?.let { MapCatalog.mapForKey(it.mapKey) }
            ?: MapCatalog.maps.firstOrNull() ?: MapCatalog.defaultMaps.first()
        val tracker = DraftStateTracker()
        var snap = tracker.update(
            analysis,
            mapRes ?: com.slesdrafts.slengine.vision.MapRecognitionResult(fallbackMap, 0.7, fallbackMap.name),
            immediate = true
        ) ?: return@withContext tx("Draft konnte nicht ausgewertet werden.", "The draft could not be read.")

        // Also detect connected player's Blue slot (`DU`) in screenshot!
        val playerName = accountService.activeAccount?.name
        if (!playerName.isNullOrBlank() && analysis.blueNameNormalizedRects.size == 3) {
            val strips = analysis.blueNameNormalizedRects.mapNotNull { buf.cropBitmap(it) }
            try {
                if (strips.size == 3) {
                    ocr.recognizePlayerSlot(strips, playerName)?.let { slot ->
                        snap = snap.copy(myBlueSlot = slot)
                    }
                }
            } finally {
                strips.forEach { if (!it.isRecycled) it.recycle() }
            }
        }

        ocr.close()
        withContext(Dispatchers.Main) publish@{
            if (state.value.isLiveActive) return@publish
            applyManualDraft(snap)
            onRead()
            _state.update { it.copy(diagnosticText = analysis.diagnosticSummary) }
        }
        if (mapRes == null) tx("Map nicht erkannt. Tippe oben auf die Map und wähle sie aus.", "Map not recognized. Tap the map above to choose it.") else ""
    }

    /** A corrected board may need a new rating before the old request finishes. */
    private val gradesInFlight = HashSet<Pair<String, String>>()
    private val gradesFailed = HashSet<Pair<String, String>>()

    /**
     * What each rating was calculated from. Live, a ban or the First Pick is sometimes read a moment later than
     * the picks; the rating is then calculated once more instead of keeping the first number.
     */
    private val gradeBasis = HashMap<String, String>()

    private fun basis(before: DraftSnapshot) =
        "${before.mapKey}|${before.firstPick}|${before.bluePicks}|${before.redPicks}|${before.bans.sorted()}"

    private fun gradeId(key: String, team: TeamColor) = team.name + BrawlerCatalog.canonicalKey(key)

    /**
     * Every pick of both teams gets one attempt, including double picks and a start in the
     * middle. A corrected basis can be graded, but unchanged failures are never polled in a loop.
     */
    private fun gradeMissingPicks(draft: DraftSnapshot) {
        if (SlesdraftsApp.isBlocked) return
        class Job(val id: String, val key: String, val team: TeamColor, val before: DraftSnapshot, val after: DraftSnapshot)
        val rated = _state.value.pickHistory.map { gradeId(it.brawlerKey, it.team) }.toSet()
        val missing = (draft.bluePicks.map { it to TeamColor.BLUE } + draft.redPicks.map { it to TeamColor.RED }).mapNotNull { (key, team) ->
            val id = gradeId(key, team)
            draft.stateAround(key, team)?.let { (before, after) -> Job(id, key, team, before, after) }
                ?.takeUnless {
                    val input = basis(it.before)
                    (id to input) in gradesInFlight || (id to input) in gradesFailed || id in rated && (gradeBasis[id] ?: input) == input
                }
        }
        if (missing.isEmpty()) return
        val ids = missing.map { it.id to basis(it.before) }
        gradesInFlight += ids
        val run = draftRun
        val settings = _state.value.settings
        scope.launch {
            try {
                for (job in missing) {
                    if (run != draftRun || SlesdraftsApp.isBlocked) return@launch
                    val entry = SlengineApiClient.gradePick(job.before, job.after, job.key, job.team, job.after.totalPicks, settings, _state.value.comfortKeys)
                    if (run != draftRun) return@launch
                    if (entry == null) {
                        gradesFailed += job.id to basis(job.before)
                        if (SlesdraftsApp.isBlocked) return@launch
                        continue
                    }
                    if (SlesdraftsApp.isBlocked) return@launch
                    val current = state.value.snapshot?.stateAround(job.key, job.team)?.first ?: continue
                    if (basis(current) != basis(job.before)) continue
                    gradeBasis[job.id] = basis(job.before)
                    _state.update { cur -> cur.copy(pickHistory = withGrade(cur.pickHistory, entry, cur.snapshot)) }
                    archiveIfFinished()
                }
            } finally {
                if (run == draftRun) gradesInFlight -= ids.toSet()
            }
        }
    }

    /**
     * Adds a rating. If a pick was first read wrongly, the rating of the wrong brawler goes at the same moment:
     * not earlier, because a pick can disappear from the reading for a second.
     */
    internal fun withGrade(history: List<PickHistoryEntry>, entry: PickHistoryEntry, now: DraftSnapshot?): List<PickHistoryEntry> {
        val id = gradeId(entry.brawlerKey, entry.team)
        val there = now?.let { d -> (d.bluePicks.map { gradeId(it, TeamColor.BLUE) } + d.redPicks.map { gradeId(it, TeamColor.RED) }).toSet() }
        return (history.filterNot { h ->
            val old = gradeId(h.brawlerKey, h.team)
            old == id || (there != null && id in there && h.team == entry.team && old !in there)
        } + entry).sortedBy { it.pickNumber }
    }

    /** A new draft: ratings still being loaded for the old one are dropped. */
    private fun startDraftRun() {
        ownerMove.reset()
        clearForecasts()
        draftRun++
        gradesInFlight.clear()
        gradesFailed.clear()
        gradeBasis.clear()
    }

    private fun serverBlockMessage(): String? = when {
        SlesdraftsApp.isRateLimited -> tx("429 · Tageslimit erreicht. Frost-Entwickler kontaktieren.", SlesdraftsApp.DAILY_LIMIT_MESSAGE)
        SlesdraftsApp.isPaused -> tx("503 · Slesdrafts pausiert. Nach 5 Min. erneut versuchen.", SlesdraftsApp.PAUSE_MESSAGE)
        else -> null
    }

    fun retryEvaluation() {
        val s = state.value
        if (!s.isEvaluating && s.evaluationError != null && !SlesdraftsApp.isBlocked) {
            s.snapshot?.let { triggerEvaluate(it, force = true) }
        }
    }

    private val liveTeams = LiveTeamFlow(_state, scope, { SlesdraftsApp.isBlocked })

    private fun clearForecasts() {
        liveTeams.reset()
        if (_state.value.teamForecast != null || _state.value.quickTeam != null)
            _state.update { it.copy(teamForecast = null, quickTeam = null) }
    }

    private fun triggerEvaluate(snapshot: DraftSnapshot, force: Boolean,
                                promotion: LiveTeamFlow.Promotion? = null) {
        if (snapshot.unresolvedLockedPick) {
            // The game has advanced, but an identity is missing. Cancel obsolete advice;
            // this frame must never trigger a GET against a fictitious partial board.
            promotion?.request?.cancel()
            if (lastEvalKey != null || _state.value.isEvaluating || _state.value.evaluation != null) {
                lastEvalKey = null
                evalJob?.cancel()
                clearForecasts()
                _state.update { it.copy(evaluation = null, isEvaluating = false, evaluationError = null) }
            }
            return
        }
        if (ownerMove.pending == snapshot) return
        val s = _state.value
        val curSettings = s.settings
        val inputs = AdviceRequestKeys(s).inputsFor(snapshot)
        val ready = inputs.ready
        val favKeys = inputs.favorites
        val key = EvaluationKey.of(snapshot, curSettings, ready, favKeys)
        serverBlockMessage()?.let { message ->
            // Keep the current input as already handled; expiration is not permission to
            // reissue the same request from a frame-by-frame retry loop.
            lastEvalKey = key
            promotion?.request?.cancel()
            if (_state.value.evaluationError != message || _state.value.isEvaluating) {
                evalJob?.cancel()
                _state.update { it.copy(evaluation = null, isEvaluating = false, evaluationError = message) }
            }
            return
        }
        // Same draft: don't repeatedly retry on unchanged captured frames.
        if (!force && key == lastEvalKey) return
        val changed = key != lastEvalKey
        lastEvalKey = key

        evalJob?.cancel()
        // A retry for the same key must not erase the next hover or the current local tip.
        if (changed && promotion == null) clearForecasts()
        val prepared = promotion?.ready
        if (prepared != null) {
            _state.update { it.copy(evaluation = prepared, isEvaluating = false, evaluationError = null) }
            return
        }
        evalJob = scope.launch {
            _state.update { it.copy(isEvaluating = true, evaluation = if (changed) null else it.evaluation, evaluationError = null) }
            try {
                val eval = (promotion ?: LiveTeamFlow.Promotion()).resolve {
                    SlengineApiClient.evaluate(snapshot, curSettings, ready, favKeys)
                }
                if (lastEvalKey != key || SlesdraftsApp.isBlocked) return@launch
                _state.update { it.copy(evaluation = eval, isEvaluating = false, evaluationError = null) }
                archiveIfFinished()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                if (lastEvalKey != key) return@launch
                val msg = e.message.orEmpty()
                val text = serverBlockMessage() ?: when {
                    "403" in msg -> tx("Slesdrafts lehnt gerade ab (403)", "Slesdrafts refused the request (403)")
                    else -> tx("Keine Verbindung zu Slesdrafts", "No connection to Slesdrafts")
                }
                _state.update { it.copy(isEvaluating = false, evaluationError = text) }
            }
        }
    }

    private fun saveSettings(s: SlengineSettings) {
        val prefs = appContext.getSharedPreferences("slengine_settings", Context.MODE_PRIVATE)
        val obj = JSONObject().apply {
            put("english", s.english)
            put("lang", s.lang)
            put("onlyPower11", s.onlyPower11)
            put("minBuffies", s.minBuffies)
            put("needGadget", s.needGadget)
            put("needStarPower", s.needStarPower)
            put("needHypercharge", s.needHypercharge)
            put("showBuild", s.showBuild)
            put("onlyFavorites", s.onlyFavorites)
            put("favorites", JSONArray(s.favoriteBrawlerKeys))
            put("lessComfortable", JSONArray(s.lessComfortableKeys))
            put("useAccountFamiliarity", s.useAccountFamiliarity)
            put("compactOverlay", s.compactOverlay)
            put("overlayFigures", s.overlayFigures)
            put("overlayMix", s.overlayMix)
            put("overlayColors", s.overlayColors)
            put("overlayNames", s.overlayNames)
            put("pickMessage", s.pickMessage)
            put("tapThrough", s.tapThrough)
            put("autoTapThrough", s.autoTapThrough)
            put("hideInMatch", s.hideInMatch)
            put("tapFade", s.tapFade)
            put("glass", s.glass)
            put("seeThrough", s.seeThrough)
            put("markGrid", s.markGrid)
            put("markStyle", s.markStyle.id)
            put("liveReminder", s.liveReminder)
            put("reduceMotion", s.reduceMotion)
            put("autoUpdate", s.autoUpdate)
            put("overlayStyle", s.overlayStyle.id)
        }
        prefs.edit().putString("json", obj.toString()).apply()
    }

    private fun loadSettings(): SlengineSettings {
        val prefs = appContext.getSharedPreferences("slengine_settings", Context.MODE_PRIVATE)
        val raw = prefs.getString("json", null) ?: return SlengineSettings(
            overlayStyle = com.slesdrafts.slengine.model.OverlayStyle.recommendedFor(appContext.resources.configuration.smallestScreenWidthDp)
        ).withLanguage(SlesLang.deviceLanguage())
        return try {
            val o = JSONObject(raw)
            val favs = mutableListOf<String>()
            o.optJSONArray("favorites")?.let { arr ->
                for (i in 0 until arr.length()) favs.add(arr.optString(i))
            }
            val lessComfortable = mutableListOf<String>()
            o.optJSONArray("lessComfortable")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val k = BrawlerCatalog.canonicalKey(arr.optString(i))
                    if (k.isNotBlank()) lessComfortable.add(k)
                }
            }
            SlengineSettings(
                // Game data, factors and ranks could be set until 1.1.152. Old values are not read: nobody could change them back.
                english = o.optBoolean("english", false),
                lang = o.optString("lang", ""),
                onlyPower11 = o.optBoolean("onlyPower11", false),
                // Until 1.1.160 the Buffies only counted together with "Only Power 11".
                minBuffies = if (o.has("needGadget") || o.optBoolean("onlyPower11", false)) o.optInt("minBuffies", 0).coerceIn(0, 3) else 0,
                needGadget = o.optBoolean("needGadget", false),
                needStarPower = o.optBoolean("needStarPower", false),
                needHypercharge = o.optBoolean("needHypercharge", false),
                showBuild = o.optBoolean("showBuild", true),
                onlyFavorites = o.optBoolean("onlyFavorites", false),
                favoriteBrawlerKeys = favs,
                lessComfortableKeys = lessComfortable.distinct(),
                useAccountFamiliarity = o.optBoolean("useAccountFamiliarity", true),
                compactOverlay = o.optBoolean("compactOverlay", false),
                overlayFigures = o.optBoolean("overlayFigures", false),
                overlayMix = o.optBoolean("overlayMix", false),
                overlayColors = o.optBoolean("overlayColors", false),
                overlayNames = o.optBoolean("overlayNames", true),
                pickMessage = o.optBoolean("pickMessage", true),
                tapThrough = o.optBoolean("tapThrough", true),
                autoTapThrough = o.optBoolean("autoTapThrough", true),
                hideInMatch = o.optBoolean("hideInMatch", false),
                tapFade = o.optInt("tapFade", SlengineSettings.DEFAULT_FADE).coerceIn(SlengineSettings.MIN_FADE, SlengineSettings.MAX_FADE),
                glass = o.optInt("glass", SlengineSettings.MAX_GLASS).coerceIn(0, SlengineSettings.MAX_GLASS),
                seeThrough = o.optBoolean("seeThrough", true),
                markGrid = o.optBoolean("markGrid", true),
                markStyle = com.slesdrafts.slengine.model.MarkStyle.of(o.optString("markStyle", "")),
                liveReminder = o.optBoolean("liveReminder", false),
                reduceMotion = o.optBoolean("reduceMotion", false),
                autoUpdate = o.optBoolean("autoUpdate", true),
                overlayStyle = com.slesdrafts.slengine.model.OverlayStyle.of(o.optString("overlayStyle", ""))
            )
        } catch (_: Exception) {
            SlengineSettings()
        }
    }
}

/** A single in-memory result can survive a cancelled move, only for its exact original request. */
internal class PendingOwnerMove {
    var pending: DraftSnapshot? = null
        private set
    private var previous: SlengineEvaluation? = null

    fun hold(moving: Boolean, board: DraftSnapshot, state: OverlayHudState): Boolean {
        if (!moving || board.myBlueSlot != null || board.phase == DraftPhase.FINISHED) return false
        if (pending == null) {
            val old = state.snapshot ?: return false
            if (old.myBlueSlot == null || old.mapKey != board.mapKey) return false
            previous = state.evaluation?.takeIf { it.requestKey == adviceRequestKey(state, old) }
        }
        pending = board
        return true
    }

    fun resume(board: DraftSnapshot, state: OverlayHudState): SlengineEvaluation? {
        if (pending == null) return null
        val saved = previous
        reset()
        return saved?.takeIf { it.requestKey == adviceRequestKey(state, board) }
    }

    fun reset() {
        pending = null
        previous = null
    }
}
