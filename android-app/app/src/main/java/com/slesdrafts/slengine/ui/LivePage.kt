package com.slesdrafts.slengine.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.slesdrafts.slengine.engine.AdviceRole
import com.slesdrafts.slengine.model.BrawlerCatalog
import com.slesdrafts.slengine.model.DraftPhase
import com.slesdrafts.slengine.model.MapCatalog
import com.slesdrafts.slengine.model.OverlayHudState
import com.slesdrafts.slengine.service.CaptureWatch
import com.slesdrafts.slengine.service.teamTip
import com.slesdrafts.slengine.service.strictAdvice
import com.slesdrafts.slengine.model.TeamColor
import com.slesdrafts.slengine.update.AppUpdate

@Composable
internal fun LivePage(
    state: OverlayHudState, hasPermission: Boolean, feedback: String?, actions: MainActions,
    onOverlay: () -> Unit, onBoard: () -> Unit, notificationPermissionPending: Boolean = false
) {
    val settings = state.settings
    val live = state.isLiveActive
    val snap = state.snapshot
    val wide = isWide()
    val space = barSpace()
    val preview = @Composable {
        val start = t("Live starten", "Start live")
        val open = t("Brawl Stars öffnen", "Open Brawl Stars")
        val action = when {
            !hasPermission -> actions.onPermissionsSetup
            live -> actions.onOpenGame
            else -> actions.onStartLive
        }
        // Put the useful action before the demo. This is a control centre, not a landing-page preview.
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(SlesColors.FrostDeep)
            .padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlyphIcon(Glyph.Scan, 20.dp, MaterialTheme.colorScheme.primary)
                Text("Brawl Stars", Modifier.weight(1f), fontSize = 18.sp, fontWeight = FontWeight.Bold)
                if (live || hasPermission) Text(if (live) t("Live", "Live").uppercase() else t("Bereit", "Ready"),
                    color = if (live) SlesColors.Green else MaterialTheme.colorScheme.primary,
                    fontSize = 12.sp, fontWeight = FontWeight.Bold)
                else GlyphIcon(Glyph.Warn, 18.dp, SlesColors.Yellow)
            }
            ActionButton(if (live && hasPermission) open else start, Modifier.fillMaxWidth(), Glyph.Play,
                primary = true, height = 52.dp, onClick = action)
            if (live && hasPermission) {
                ActionButton(t("Overlay zeigen", "Show overlay"), Modifier.fillMaxWidth(),
                    Glyph.Eye, onClick = actions.onShowOverlay)
            }
        }
        if (!hasPermission || notificationPermissionPending) {
            Spacer(Modifier.height(10.dp))
            PermissionSetupEntry(hasPermission, notificationPermissionPending, actions.onPermissionsSetup)
        }
        Spacer(Modifier.height(12.dp))
        Card(padding = 12.dp, gap = 8.dp) {
            LivePreview(state, onOverlay, onBoard)
        }
        val hint = when {
            !hasPermission -> null // Required setup is already visible above.
            state.captureProblem == CaptureWatch.Problem.BLACK -> t("Live neu starten und den ganzen Bildschirm freigeben", "Restart Live and share the whole screen")
            state.captureProblem != CaptureWatch.Problem.NONE -> t("Andere Aufnahme beenden, dann Live neu starten", "Stop other recordings, then restart Live")
            snap == null || state.mapUnreadable -> t("Stell Brawl Stars auf Englisch, sonst erkennt Slengine Frost manche Maps nicht.", "Set Brawl Stars to English, otherwise Slengine Frost misses some maps.")
            else -> null
        }
        if (hint != null) Text(hint, Modifier.padding(top = 10.dp), color = SlesColors.TextSecondary, fontSize = 13.sp, lineHeight = 18.sp)
        if (live) {
            TeamLiveStatus(state)
            Feedback(state, feedback)
        }
        else state.update?.takeUnless { it.popup || it.step == AppUpdate.Step.DONE }?.let { UpdateRow(it, actions) }
    }
    val controls = @Composable {
        // The Live screen is for starting and inspecting the draft. Settings have one dedicated home.
        Card(padding = 14.dp, gap = 10.dp) {
            Text(t("Overlay im Spiel", "In-game overlay"), fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween) {
                Text(t("Stil", "Style"), color = SlesColors.TextSecondary, fontSize = 13.5.sp)
                Text(t(settings.overlayStyle.labelDe, settings.overlayStyle.labelEn), fontSize = 15.sp, fontWeight = FontWeight.Bold)
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(t("Markieren", "Marks"), Modifier.weight(1f), color = SlesColors.TextSecondary, fontSize = 13.5.sp)
                val marks = when {
                    !settings.markGrid -> t("Aus", "Off")
                    settings.markStyle == com.slesdrafts.slengine.model.MarkStyle.RANK -> t("Mit Rang", "With ranks")
                    else -> t("Bester groß", "Best one large")
                }
                Text(marks, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            }
            if (!settings.markGrid) Text(t("Team-Hinweise im Overlay bleiben sichtbar.", "Team tips in the overlay stay visible."),
                color = SlesColors.TextSecondary, fontSize = 13.sp, lineHeight = 18.sp)
            ActionButton(t("Overlay-Einstellungen", "Overlay settings"), Modifier.fillMaxWidth(), Glyph.Layers, onClick = onOverlay)
        }
        if (hasPermission && !notificationPermissionPending) {
            ActionButton(t("Berechtigungen einrichten", "Permissions setup"),
                Modifier.fillMaxWidth().padding(top = 12.dp), Glyph.Lock, onClick = actions.onPermissionsSetup)
        }
        if (!live && snap != null) ActionButton(t("Draft", "Draft") + " · " + MapCatalog.shownName(snap.mapKey, snap.mapName), Modifier.fillMaxWidth().padding(top = 8.dp), Glyph.Swords, onClick = onBoard)
    }
    val scroll = Modifier.verticalScroll(rememberScrollState()).padding(top = 8.dp, bottom = space)
    if (wide) Row(Modifier.fillMaxSize().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(32.dp)) {
        Column(Modifier.weight(1.5f).then(scroll)) { preview() }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(top = 8.dp, bottom = space)) { controls() }
    } else Column(Modifier.fillMaxSize().padding(horizontal = 16.dp).then(scroll)) {
        preview()
        Spacer(Modifier.height(8.dp))
        controls()
    }
}

@Composable
private fun LivePreview(state: OverlayHudState, onOverlay: () -> Unit, onBoard: () -> Unit) {
    val settings = state.settings
    val style = settings.overlayStyle
    val live = if (state.isLiveActive) state.copy(diagnosticText = "") else null
    val examples = listOf(PreviewScene.Ban, PreviewScene.Next, PreviewScene.Team)
    var moment by rememberSaveable { mutableIntStateOf(2) }
    var large by rememberSaveable { mutableStateOf(false) }
    val scene = if (live == null) examples.getOrElse(moment) { PreviewScene.Team }
        else if (live.snapshot?.phase == DraftPhase.BAN) PreviewScene.Ban else PreviewScene.Next
    if (large) FullSize(settings, null, scene, live) { large = false }
    val previewLabel = t("Overlay-Vorschau", "Overlay preview")
    val styleName = t(style.labelDe, style.labelEn)
    val compactTitle = LocalDensity.current.fontScale > 1.2f
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onOverlay).padding(bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            if (live == null) Text(previewLabel, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = SlesColors.TextSecondary)
            Text(styleName, fontSize = if (compactTitle) 20.sp else 24.sp, lineHeight = if (compactTitle) 24.sp else 28.sp,
                letterSpacing = (-.4).sp, fontWeight = FontWeight.Bold)
        }
        Text(t("Stil", "Style"), fontSize = 15.sp, fontWeight = FontWeight.Bold)
        GlyphIcon(Glyph.Next)
    }
    val fullSize = t("Volle Größe", "Full size")
    val expand = { large = true }
    Box(Modifier.fillMaxWidth().aspectRatio(PreviewView.W / PreviewView.H).clip(RoundedCornerShape(16.dp))
        .semantics { contentDescription = "$previewLabel: $styleName" }
        .clickable(onClickLabel = fullSize, role = Role.Button, onClick = expand)) {
        OverlayPreview(settings, style, null, Modifier.fillMaxSize(), scene = scene, live = live)
    }
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (live == null) Tabs(listOf(t("Ban-Phase", "Ban phase"), t("Dein Pick", "Your pick"), t("Team-Pick", "Team pick")),
            moment, Modifier.weight(1f), equalWidth = true) { moment = it }
        else if (live.snapshot != null) Row(
            Modifier.weight(1f).clickable(role = Role.Button, onClickLabel = t("Draft", "Draft"), onClick = onBoard).heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(MapCatalog.shownName(live.snapshot.mapKey, live.snapshot.mapName), Modifier.weight(1f, fill = false), fontWeight = FontWeight.Bold, fontSize = 17.sp)
            GlyphIcon(Glyph.Next)
        } else Text(t("Warte auf Brawl Stars …", "Waiting for Brawl Stars …"),
            Modifier.weight(1f), fontWeight = FontWeight.Bold, fontSize = 17.sp)
        Box(Modifier.size(48.dp).clickable(role = Role.Button, onClick = expand).semantics { contentDescription = fullSize },
            contentAlignment = Alignment.Center) { GlyphIcon(Glyph.Grow, 22.dp) }
    }
    if (live == null && scene == PreviewScene.Team) Text(
        t("Team-Pick-Beispiel · keine Live-Daten", "Team pick example · not live data"),
        color = SlesColors.TextSecondary, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
}

/** Explain the actual state without claiming a prediction was available. */
@Composable
private fun TeamLiveStatus(state: OverlayHudState) {
    val snap = state.snapshot
    val tip = teamTip(state)
    val conditional = if (state.strictLiveAdvice && !com.slesdrafts.slengine.engine.SlesdraftsApp.isBlocked)
        strictAdvice(state).conditionalNext else null
    val detail = when {
        state.captureProblem != CaptureWatch.Problem.NONE -> t("Keine Aufnahme-Daten", "No screen capture data")
        state.readingMap || state.mapUnreadable -> t("Warte auf den Kartennamen", "Waiting for the map name")
        state.notice?.blocking == true -> t("Draft verdeckt", "Draft is obstructed")
        snap == null -> t("Warte auf einen Draft", "Waiting for a draft")
        snap.phase != DraftPhase.PICK -> t("Warte auf die Pick-Phase", "Waiting for the pick phase")
        !snap.fitsOrder -> t("Warte auf erkannte Picks", "Waiting for confirmed picks")
        tip != null -> "${tip.label}: ${tip.names}"
        conditional != null && conditional.slots.isNotEmpty() -> {
            val own = conditional.slots.filter { it.role == AdviceRole.OWN }
            val mates = conditional.slots.filter { it.role == AdviceRole.TEAMMATE }
            val parts = listOfNotNull(
                own.takeIf { it.isNotEmpty() }?.let {
                    t("Dein nächster Pick", "Your next pick") + ": " + it.joinToString(" + ") { slot -> BrawlerCatalog.displayName(slot.key) }
                },
                mates.takeIf { it.isNotEmpty() }?.let {
                    t("Nächster Team-Pick", "Next teammate pick") + ": " + it.joinToString(" + ") { slot -> BrawlerCatalog.displayName(slot.key) }
                }
            )
            t("FALLS FREI · LOKAL", "IF FREE · LOCAL") + " · " + parts.joinToString(" · ")
        }
        conditional?.unavailable != null -> t(conditional.unavailable.de, conditional.unavailable.en)
        snap.currentTurnTeam == TeamColor.RED -> t("Noch kein Team-Vorschlag", "No team preview yet")
        snap.isMyOwnPickTurn && !snap.isDoublePickTurn -> t("Dein eigener Pick", "Your own pick")
        state.isEvaluating -> t("Warte auf die Auswertung", "Waiting for evaluation")
        state.evaluationError != null -> state.evaluationError!!
        else -> t("Kein Team-Vorschlag verfügbar", "No team suggestion available")
    }
    Column(Modifier.fillMaxWidth().padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(t("Team-Pick live", "Team pick live"), fontSize = 14.sp, fontWeight = FontWeight.Bold)
        Text(detail, color = if ((tip != null || conditional?.slots?.isNotEmpty() == true) && state.captureProblem == CaptureWatch.Problem.NONE) MaterialTheme.colorScheme.primary else SlesColors.TextSecondary,
            fontSize = 13.sp, lineHeight = 18.sp)
    }
}
