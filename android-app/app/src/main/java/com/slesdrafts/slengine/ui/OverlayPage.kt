package com.slesdrafts.slengine.ui

import android.animation.ValueAnimator
import android.content.Context
import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.slesdrafts.slengine.model.MarkStyle
import com.slesdrafts.slengine.model.OverlayStyle
import com.slesdrafts.slengine.model.SlengineSettings
import com.slesdrafts.slengine.service.LiveOverlayService
import kotlinx.coroutines.launch

private const val RATIO = PreviewView.W / PreviewView.H

/** Which moment of a draft the large picture shows. */
private val MOMENTS = listOf(PreviewScene.Ban, PreviewScene.Next, PreviewScene.Rated, PreviewScene.Team)

/** One real selected preview, explicit style selection and grouped, always-reachable settings. */
@Composable
fun OverlayPage(settings: SlengineSettings, onUpdate: ((SlengineSettings) -> SlengineSettings) -> Unit) {
    val style = settings.overlayStyle
    val prefs = LocalContext.current.getSharedPreferences("slengine_hud", Context.MODE_PRIVATE)
    var scale by remember(style) { mutableFloatStateOf(prefs.getFloat(style.scaleKey, style.defaultScale)) }
    fun resize(v: Float) { scale = v; prefs.edit().putFloat(style.scaleKey, v).apply() }
    val moves = !settings.reduceMotion && ValueAnimator.areAnimatorsEnabled()
    val scope = rememberCoroutineScope()
    val wide = isWide()
    val columns = if (!wide && LocalConfiguration.current.screenWidthDp >= 600) 3 else 2
    val compact = LocalDensity.current.fontScale > 1.2f || LocalConfiguration.current.screenWidthDp < 360
    val recommended = recommendedStyle()
    val looks = remember(recommended) { listOf(recommended) + OverlayStyle.entries.filter { it != recommended } }
    var storedSection by rememberSaveable { mutableIntStateOf(0) }
    val section = storedSection.coerceIn(0, 2) // An older instance may restore the former Behavior tab.
    // Each section starts at its own top instead of inheriting the previous lazy-list anchor.
    val list = key(section) { rememberLazyListState() }
    var moment by rememberSaveable { mutableIntStateOf(1) }
    var demo by remember { mutableStateOf<PreviewScene?>(null) }
    var covered by remember(style) { mutableIntStateOf(0) }
    val scene = demo ?: MOMENTS.getOrElse(moment) { PreviewScene.Next }
    val shown = if (scene == PreviewScene.Scan) settings.copy(tapThrough = false) else settings
    var large by rememberSaveable { mutableStateOf(false) }
    if (large) FullSize(shown, scale, scene) { large = false }
    fun selectSection(i: Int) {
        if (section == i) return
        storedSection = i
        demo = null
        if (i == 2) moment = MOMENTS.indexOf(PreviewScene.Team)
    }
    val preview = @Composable {
        val full = t("Volle Größe", "Full size")
        val label = t(style.labelDe, style.labelEn)
        val shape = RoundedCornerShape(18.dp)
        Column(Modifier.fillMaxWidth().clip(shape).background(SlesColors.Surface)
            .border(1.dp, SlesColors.Hairline, shape).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(t("Overlay-Vorschau", "Overlay preview"), color = SlesColors.TextSecondary,
                    fontSize = 12.sp, fontWeight = FontWeight.Medium)
                Text(label, Modifier.semantics { heading() }, fontSize = if (compact) 20.sp else 24.sp,
                    fontWeight = FontWeight.Bold, letterSpacing = (-.3).sp)
                if (covered > 0) Text(t("Verdeckt", "Covers") + " $covered %",
                    color = SlesColors.TextSecondary, fontSize = 13.sp)
            }
            val description = t("Overlay-Vorschau", "Overlay preview") + ": " + label
            // Only this one preview runs the real renderer; the style chooser uses static silhouettes.
            // Disabling decorative motion here avoids continuous settings-page redraws.
            OverlayPreview(shown, style, scale, Modifier.fillMaxWidth().aspectRatio(RATIO)
                .clip(RoundedCornerShape(14.dp)).semantics { contentDescription = description }
                .clickable(role = Role.Button, onClickLabel = full) { large = true },
                scene = scene, moving = moves && demo != null && !large, onCovered = { covered = it })
            val phases = if (compact) listOf(t("Ban", "Ban"), t("Picks", "Picks"), t("Note", "Rating"), t("Team", "Team"))
                else listOf(t("Ban-Phase", "Ban phase"), t("Dein Pick", "Your pick"), t("Bewertung", "Rating"), t("Team", "Team"))
            OverlayTabs(phases, if (demo == null) moment else -1, compact) { i -> moment = i; demo = null }
            if (scene == PreviewScene.Team) Text(t("Team-Pick-Beispiel · keine Live-Daten", "Team pick example · not live data"),
                color = SlesColors.TextSecondary, fontSize = 13.sp, lineHeight = 17.sp)
        }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(t("Overlay-Einstellungen", "Overlay settings"), Modifier.weight(1f).semantics { heading() },
                fontSize = if (compact) 20.sp else 25.sp, fontWeight = FontWeight.ExtraBold)
            // The real preview is one tap away even at the bottom of a long settings section.
            SquareButton(Glyph.Grow, t("Volle Größe", "Full size"), size = 48.dp) { large = true }
        }
        // The section selector remains on screen while the settings underneath scroll.
        OverlaySections(listOf(t("Stil", "Style"), t("Anzeige", "Display"), t("Markieren", "Marks")),
            section, compact, ::selectSection)
        Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            if (wide && section <= 1) Column(Modifier.weight(1.15f).fillMaxHeight().verticalScroll(rememberScrollState())
                .padding(top = 12.dp, bottom = barSpace())) { preview() }
            LazyColumn(Modifier.weight(1f).fillMaxHeight(), state = list, contentPadding = PaddingValues(top = 12.dp, bottom = barSpace()),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                when (section) {
                    0 -> {
                        if (!wide) item("preview") { preview() }
                        item("style-intro") {
                            SettingsGroupIntro(t("Fenster wählen", "Choose a window"),
                                t("Tippe auf ein Design. Oben siehst du die echte Vorschau.", "Choose a style to see the real preview. Your selection is saved."))
                        }
                        items(looks.chunked(columns), { it[0].id }) { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                row.forEach { look -> LookCard(look, look == style, Modifier.weight(1f)) {
                                    if (look != style) onUpdate { it.copy(overlayStyle = look) }
                                    if (!wide) scope.launch { list.scrollToItem(0) }
                                } }
                                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                    1 -> {
                        item("background") {
                            Group(t("Durchsichtiger Hintergrund", "See-through background")) {
                                SettingsBox {
                                    FadeRow(settings.glass, t("Hintergrund", "Background"), 0..SlengineSettings.MAX_GLASS) { v ->
                                        onUpdate { it.copy(glass = v) }; demo = null
                                    }
                                }
                            }
                        }
                        item("size") {
                            Group(t("Größe und Position", "Size and position")) {
                                SettingsBox { SizeCard(style, scale, 0, { scale = it }, { resize(it) }) }
                            }
                        }
                        if (!wide) item("preview") { preview() }
                        if (style != OverlayStyle.PIP) item("pictures") {
                            Group(t("Vorschläge", "Suggestions")) {
                                SettingsBox {
                                    Column(Modifier.selectableGroup()) {
                                        for ((label, figures, mix) in listOf(Triple(t("Flach", "Flat"), false, false), Triple("Mix", true, true), Triple("3D", true, false))) {
                                            val on = settings.overlayFigures == figures && (!figures || settings.overlayMix == mix)
                                            val detail = when {
                                                mix -> t("Figur und Symbol zusammen", "Character and portrait together")
                                                figures -> t("Ganzkörperfigur", "Full character figure")
                                                else -> t("Kompakte Brawler-Symbole", "Compact brawler portraits")
                                            }
                                            OverlayChoiceRow(label, detail, on) {
                                                onUpdate { it.copy(overlayFigures = figures, overlayMix = mix) }
                                            }
                                        }
                                    }
                                    Hairline()
                                    SwitchRow(t("Brawler-Farben", "Brawler colors"), t("Jeder Brawler bekommt seine eigene Farbe als Rahmen.", "Every brawler gets a frame in its own color."), settings.overlayColors) { v -> onUpdate { it.copy(overlayColors = v) } }
                                }
                            }
                        }
                        if (style != OverlayStyle.PIP) item("names") {
                            Group(t("Brawler-Namen", "Brawler names")) {
                                SettingsBox {
                                    Column(Modifier.selectableGroup()) {
                                        OverlayChoiceRow(t("Mit Namen", "With names"), "", settings.overlayNames) { onUpdate { it.copy(overlayNames = true) } }
                                        Hairline()
                                        OverlayChoiceRow(t("Ohne Namen", "Without names"), "", !settings.overlayNames) { onUpdate { it.copy(overlayNames = false) } }
                                    }
                                }
                            }
                        }
                        item("build") {
                            Group(t("Build und Ausrüstung", "Build and equipment")) {
                                SettingsBox {
                                    SwitchRow(t("Build anzeigen", "Show the build"),
                                        t("Welches Gadget und welche Star Power du nimmst. Grau heißt, das fehlt dir. Regenbogenrand heißt, du hast den Buffie.",
                                            "Which Gadget and Star Power to take. Grey means you do not own it. A rainbow edge means you have its Buffie."), settings.showBuild) { v ->
                                        onUpdate { it.copy(showBuild = v) }; demo = null; moment = MOMENTS.indexOf(PreviewScene.Next)
                                    }
                                }
                            }
                        }
                    }
                    2 -> {
                        item("marks") { MarkSettings(settings, onUpdate) }
                        item("preview-action") {
                            ActionButton(t("Overlay-Vorschau", "Overlay preview"), Modifier.fillMaxWidth(), Glyph.Grow) { large = true }
                        }
                    }
                }
            }
        }
    }
}

/** Behaviour belongs to Settings: the overlay tab stays focused on its appearance and marks. */
@Composable
internal fun OverlayBehaviorPage(
    settings: SlengineSettings, onUpdate: ((SlengineSettings) -> SlengineSettings) -> Unit, onBack: () -> Unit
) {
    val style = settings.overlayStyle
    val context = LocalContext.current
    val prefs = context.getSharedPreferences("slengine_hud", Context.MODE_PRIVATE)
    var scale by remember(style) { mutableFloatStateOf(prefs.getFloat(style.scaleKey, style.defaultScale)) }
    fun resize(v: Float) { scale = v; prefs.edit().putFloat(style.scaleKey, v).apply() }
    var moment by rememberSaveable { mutableIntStateOf(1) }
    var demo by remember { mutableStateOf<PreviewScene?>(null) }
    var large by rememberSaveable { mutableStateOf(false) }
    val scene = demo ?: MOMENTS.getOrElse(moment) { PreviewScene.Next }
    if (large) FullSize(if (scene == PreviewScene.Scan) settings.copy(tapThrough = false) else settings, scale, scene) { large = false }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SquareButton(Glyph.Undo, t("Zurück", "Back"), size = 48.dp, onClick = onBack)
            Text(t("Overlay-Verhalten", "Overlay behavior"), Modifier.weight(1f).semantics { heading() },
                fontSize = 24.sp, fontWeight = FontWeight.Bold)
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(top = 4.dp, bottom = barSpace()),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item("interaction") {
                Group(t("Bedienung im Spiel", "In-game controls")) {
                    SettingsBox {
                        SwitchRow(t("Durchtippen", "Tap through"), t("Tipper gehen durch das Fenster ins Spiel. Zum Bedienen auf das Schloss am Fenster tippen.", "Taps go through the window into the game. To use the window, tap its lock."), settings.tapThrough, Tag.Recommended) { v ->
                            onUpdate { it.copy(tapThrough = v) }; demo = if (v) PreviewScene.Tap else null
                        }
                        Hairline()
                        SwitchRow(t("Durchtippen pro Draft", "Enable tap through before each draft"),
                            t("Aktiviert Durchtippen einmal beim neuen Draft. Deine Wahl im Draft bleibt erhalten.", "Enables tap through once at the start of a new draft. Your manual choice during the draft is kept."),
                            settings.autoTapThrough) { v -> onUpdate { it.copy(autoTapThrough = v) } }
                        if (settings.tapThrough || settings.autoTapThrough) FadeRow(settings.tapFade, t("Transparenz", "Transparency"), SlengineSettings.MIN_FADE..SlengineSettings.MAX_FADE) { v ->
                            onUpdate { it.copy(tapFade = v) }; demo = PreviewScene.Tap
                        }
                    }
                }
            }
            if (Build.VERSION.SDK_INT >= 34) item("capture") {
                Group(t("Bildschirmaufnahme", "Screen capture")) {
                    SettingsBox {
                        SwitchRow(t("Durch das Fenster lesen", "Read through the window"),
                            if (settings.seeThrough) t("Beim nächsten Live-Start in Android „Eine App“ und dann Brawl Stars wählen. So verdeckt das Fenster nichts mehr.", "At the next Live start, choose “A single app” in Android, then Brawl Stars. The window then hides nothing.")
                            else t("Liest den Draft auch unter dem Fenster.", "Also reads the draft underneath the window."),
                            settings.seeThrough, Tag.Trial) { v -> onUpdate { it.copy(seeThrough = v) }; demo = if (v) PreviewScene.Scan else null }
                    }
                }
            }
            item("feedback") {
                Group(t("Feedback und Leistung", "Feedback and performance")) {
                    SettingsBox {
                        SwitchRow(t("Meldung nach jedem Pick", "Message after each pick"), t("Sagt sofort, wie gut der Pick war.", "Says at once how good the pick was."), settings.pickMessage, Tag.Recommended) { v ->
                            onUpdate { it.copy(pickMessage = v) }; demo = null; moment = MOMENTS.indexOf(PreviewScene.Rated)
                        }
                        Hairline()
                        SwitchRow(t("Im Match ausblenden", "Hide during the match"),
                            t("Minimiert das Fenster einmal nach dem Draft. Du kannst es jederzeit wieder öffnen.", "Minimizes the window once after the draft. You can reopen it at any time."),
                            settings.hideInMatch) { v -> onUpdate { it.copy(hideInMatch = v) } }
                        Hairline()
                        SwitchRow(t("Reduzierte Animationen", "Reduced animations"), t("Für langsame Geräte: Das Fenster wechselt sofort, ohne Übergänge.", "For slow devices: the window changes at once, without transitions."), settings.reduceMotion) { v ->
                            onUpdate { it.copy(reduceMotion = v) }
                        }
                    }
                }
            }
            item("preview-action") {
                ActionButton(t("Overlay-Vorschau", "Overlay preview"), Modifier.fillMaxWidth(), Glyph.Grow) { large = true }
            }
            item("reset") {
                Group(t("Standardeinstellungen", "Restore defaults")) {
                    var sure by rememberSaveable { mutableStateOf(false) }
                    Text(t("Setzt die Anzeige und Bedienung zurück. Dein gewählter Fensterstil bleibt erhalten.", "Restores overlay display and behavior. Your chosen style stays selected."),
                        color = SlesColors.TextSecondary, fontSize = 13.5.sp, lineHeight = 19.sp)
                    ActionButton(t("Overlay zurücksetzen", "Reset overlay"), Modifier.fillMaxWidth()) { sure = true }
                    if (sure) Dialog({ sure = false }) {
                        Card(padding = 20.dp, gap = 14.dp) {
                            Text(t("Wirklich zurücksetzen?", "Really reset?"), fontSize = 19.sp, fontWeight = FontWeight.Bold)
                            ActionButton(t("Abbrechen", "Cancel"), Modifier.fillMaxWidth()) { sure = false }
                            ActionButton(t("Zurücksetzen", "Reset"), Modifier.fillMaxWidth(), primary = true) {
                                onUpdate { it.withDefaultOverlay() }; resize(style.defaultScale)
                                LiveOverlayService.resetHudPlacement(context, style); demo = null; sure = false
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Three explicit appearance destinations. Never stack the real preview over marks/behavior controls. */
@Composable
private fun OverlaySections(labels: List<String>, selected: Int, compact: Boolean, onSelect: (Int) -> Unit) {
    val icons = listOf(Glyph.Layers, Glyph.Monitor, Glyph.Star)
    val columns = if (compact) 2 else labels.size
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (row in labels.indices.chunked(columns)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (i in row) {
                    val active = selected == i
                    val ink = if (active) colors.onPrimary else SlesColors.TextSecondary
                    Column(Modifier.weight(1f).heightIn(min = 62.dp).clip(RoundedCornerShape(16.dp))
                        .background(if (active) colors.primary else SlesColors.Surface)
                        .selectable(active, role = Role.Tab) { onSelect(i) }
                        .padding(horizontal = 4.dp, vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterVertically)) {
                        GlyphIcon(icons[i], 21.dp, ink)
                        Text(labels[i], color = ink, fontSize = 13.sp, lineHeight = 16.sp,
                            fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                    }
                }
            }
        }
    }
}

/** Wrap labels in a two-by-two layout when space or font size requires it. No hidden horizontal tabs. */
@Composable
private fun OverlayTabs(labels: List<String>, selected: Int, compact: Boolean, onSelect: (Int) -> Unit) {
    val n = if (compact) 2 else labels.size
    Column(Modifier.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        labels.indices.chunked(n).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                row.forEach { i ->
                    val on = selected == i
                    val shape = RoundedCornerShape(10.dp)
                    Box(Modifier.weight(1f).heightIn(min = 48.dp).clip(shape)
                        .background(if (on) SlesColors.SurfaceElevated else SlesColors.Surface)
                        .then(if (on) Modifier.border(1.dp, MaterialTheme.colorScheme.primary, shape) else Modifier)
                        .selectable(on, role = Role.Tab) { onSelect(i) }.padding(horizontal = 6.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center) {
                        Text(labels[i], color = if (on) MaterialTheme.colorScheme.primary else SlesColors.TextSecondary,
                            fontSize = 14.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                    }
                }
                repeat(n - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun SettingsGroupIntro(title: String, detail: String) = Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
    SectionTitle(title, Modifier.semantics { heading() })
    Text(detail, color = SlesColors.TextSecondary, fontSize = 13.5.sp, lineHeight = 19.sp)
}

@Composable
private fun SettingsBox(content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Column(Modifier.fillMaxWidth().clip(shape).background(SlesColors.Surface)
        .padding(horizontal = 14.dp, vertical = 4.dp), content = content)
}

@Composable
private fun OverlayChoiceRow(label: String, detail: String, selected: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(selected, role = Role.RadioButton, onClick = onClick)
        .padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Chosen(selected)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(label, fontSize = 15.5.sp, fontWeight = FontWeight.Bold)
            if (detail.isNotBlank()) Text(detail, color = SlesColors.TextSecondary, fontSize = 13.sp, lineHeight = 18.sp)
        }
    }
}

@Composable
private fun SizeCard(style: OverlayStyle, scale: Float, covered: Int, onMove: (Float) -> Unit, onSet: (Float) -> Unit) = Section(gap = 6.dp) {
    val label = t("Größe", "Size")
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        if (covered > 0 && !isWide()) Text(t("Verdeckt", "Covers") + " $covered %", color = SlesColors.TextSecondary, fontSize = 13.sp)
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        val view = LocalView.current
        val percent = style.percentOf(scale)
        val span = OverlayStyle.MAX_SCALE - OverlayStyle.MIN_SCALE
        Box(Modifier.weight(1f)) {
            // The mark of 100 %, where the slider holds on.
            Box(Modifier.matchParentSize().padding(horizontal = 1.dp), contentAlignment = BiasAlignment((style.defaultScale - OverlayStyle.MIN_SCALE) / span * 2 - 1, 0f)) {
                Box(Modifier.size(2.dp, 26.dp).background(SlesColors.TextSecondary, CircleShape))
            }
            Slider(
                style.fingerOf(scale), {
                    val size = style.sizeOf(it)
                    if (percent != 100 && style.percentOf(size) == 100) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    onMove(size)
                }, Modifier.semantics { contentDescription = label },
                valueRange = OverlayStyle.MIN_SCALE..OverlayStyle.MAX_SCALE,
                onValueChangeFinished = { onSet(scale) },
                colors = SliderDefaults.colors(thumbColor = MaterialTheme.colorScheme.primary, activeTrackColor = MaterialTheme.colorScheme.primary, inactiveTrackColor = SlesColors.Hairline),
            )
        }
        Text("$percent %", color = if (percent == 100) SlesColors.TextPrimary else SlesColors.TextSecondary, fontSize = 15.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.End, maxLines = 1,
            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(enabled = percent != 100, onClickLabel = "100 %") { onSet(style.defaultScale) }.width(54.dp).padding(vertical = 8.dp))
    }
    Text(
        if (style == OverlayStyle.SPIEL) t("Der runde Knopf öffnet im Spiel das Menü.", "In the game, the round button opens the menu.")
        else t("Im Spiel: mit einem Finger verschieben, mit zwei Fingern Größe ändern, an den rechten Rand wischen zum Weglegen.", "In the game: move it with one finger, resize it with two, swipe it to the right edge to put it aside."),
        color = SlesColors.TextSecondary, fontSize = 13.sp, lineHeight = 18.sp)
}

/** How much of the game shines through the window. */
@Composable
internal fun FadeRow(fade: Int, label: String, range: IntRange, showLabel: Boolean = true, onSet: (Int) -> Unit) = Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
    var at by remember(fade) { mutableIntStateOf(fade) }
    if (showLabel) Text(label, fontSize = 13.5.sp, color = SlesColors.TextSecondary)
    Slider(
        at.toFloat(), { v -> val n = Math.round(v / 5) * 5; if (n != at) { at = n; onSet(n) } }, Modifier.weight(1f).semantics { contentDescription = label },
        valueRange = range.first.toFloat()..range.last.toFloat(),
        colors = SliderDefaults.colors(thumbColor = MaterialTheme.colorScheme.primary, activeTrackColor = MaterialTheme.colorScheme.primary, inactiveTrackColor = SlesColors.Hairline),
    )
    Text("$at %", fontSize = 15.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.End, maxLines = 1, modifier = Modifier.widthIn(min = 46.dp))
}

@Composable
internal fun Tabs(names: List<String>, selected: Int, modifier: Modifier = Modifier.fillMaxWidth().padding(top = 6.dp), filled: Boolean = false, equalWidth: Boolean = false, onSelect: (Int) -> Unit) = Box(modifier) {
    if (!filled) Hairline(Modifier.align(Alignment.BottomCenter))
    val equal = equalWidth || names.size == 2
    val layout = if (equal) Modifier else Modifier.horizontalScroll(rememberScrollState())
    Row(Modifier.fillMaxWidth().then(layout).selectableGroup(),
        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        names.forEachIndexed { i, name ->
            val on = i == selected
            val cell = if (equal) Modifier.weight(1f) else Modifier.width(IntrinsicSize.Max)
            Box(cell.heightIn(min = 48.dp).widthIn(min = 48.dp)
                .then(if (filled && on) Modifier.background(SlesColors.SurfaceElevated, RoundedCornerShape(10.dp)) else Modifier)
                .selectable(on, role = Role.Tab) { onSelect(i) }, contentAlignment = Alignment.Center) {
                Text(name, Modifier.padding(horizontal = 8.dp, vertical = 12.dp), color = if (on) SlesColors.TextPrimary else SlesColors.TextSecondary,
                    fontSize = 15.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = if (equal) 2 else 1)
                if (on && !filled) Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(2.dp).background(SlesColors.TextPrimary))
            }
        }
    }
}

@Composable
private fun Group(title: String, content: @Composable () -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    SectionTitle(title, Modifier.padding(start = 4.dp).semantics { heading() })
    content()
}

internal enum class Tag { Recommended, Trial }

@Composable
private fun TagLabel(tag: Tag) {
    val shape = RoundedCornerShape(7.dp)
    val strong = tag == Tag.Recommended
    Text(
        if (strong) t("Empfohlen", "Recommended") else t("Im Test", "In testing"),
        color = if (strong) MaterialTheme.colorScheme.onPrimary else SlesColors.TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1,
        modifier = Modifier.clip(shape).background(if (strong) MaterialTheme.colorScheme.primary else Color.Transparent)
            .then(if (strong) Modifier else Modifier.border(1.dp, SlesColors.HairlineStrong, shape)).padding(horizontal = 7.dp, vertical = 3.dp),
    )
}

/** The mark of the chosen card; an empty ring on the others. */
@Composable
private fun Chosen(on: Boolean) = Box(
    Modifier.size(20.dp).clip(CircleShape).background(if (on) MaterialTheme.colorScheme.primary else Color.Transparent).border(1.5.dp, if (on) MaterialTheme.colorScheme.primary else SlesColors.HairlineStrong, CircleShape),
    contentAlignment = Alignment.Center,
) { if (on) GlyphIcon(Glyph.Check, 13.dp, MaterialTheme.colorScheme.onPrimary) }

/** Recommend the independent advice/ranking panel on phones; keep Classic on tablets. */
@Composable
private fun recommendedStyle() = OverlayStyle.recommendedFor(LocalConfiguration.current.smallestScreenWidthDp)

/** Approximate footprint only: the selected renderer is shown at full fidelity once above. */
@Composable
private fun LookCard(s: OverlayStyle, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(15.dp)
    val accent = MaterialTheme.colorScheme.primary
    val surface = SlesColors.Surface
    val tile = SlesColors.SurfaceElevated
    val line = SlesColors.HairlineStrong
    Column(modifier.clip(shape).background(if (selected) SlesColors.FrostDeep else surface)
        .then(if (selected) Modifier.border(2.dp, accent, shape) else Modifier)
        .selectable(selected, role = Role.RadioButton, onClick = onClick)
        .padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Canvas(Modifier.fillMaxWidth().height(54.dp)) {
            // A neutral field and a distinct window footprint; no game images, loading or animation.
            val w = size.width
            val h = size.height
            fun block(x: Float, y: Float, ww: Float, hh: Float, color: Color, r: Float = 4f) {
                drawRoundRect(color, Offset(w * x, h * y), Size(w * ww, h * hh), CornerRadius(r, r))
            }
            block(0f, 0f, 1f, 1f, tile, 8f)
            for (i in 0..2) block(.05f, .08f + i * .23f, .13f, .17f, line)
            val ink = if (selected) accent else accent.copy(alpha = .72f)
            when (s) {
                OverlayStyle.KLASSISCH -> block(.38f, .07f, .57f, .77f, ink)
                OverlayStyle.UEBERTRAGUNG -> block(.36f, .65f, .6f, .28f, ink)
                OverlayStyle.KARTEN -> block(.56f, .22f, .39f, .7f, ink)
                OverlayStyle.INSEL -> { block(.45f, .2f, .19f, .38f, ink); block(.65f, .3f, .31f, .18f, ink) }
                OverlayStyle.SOCKEL -> { block(.25f, .52f, .18f, .39f, ink); block(.44f, .72f, .52f, .19f, ink) }
                OverlayStyle.FUGE -> { block(.35f, .08f, .14f, .84f, ink); block(.5f, .18f, .17f, .24f, ink) }
                OverlayStyle.SPIEL -> { block(.2f, .08f, .14f, .16f, ink); block(.2f, .34f, .14f, .16f, ink); block(.75f, .69f, .2f, .16f, ink) }
                OverlayStyle.STRATEGE -> block(.48f, .08f, .47f, .54f, ink)
                OverlayStyle.PIP -> block(.22f, .39f, .18f, .19f, ink)
                OverlayStyle.FROST -> { block(.54f, .08f, .4f, .29f, ink); block(.54f, .42f, .4f, .37f, ink) }
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(t(s.labelDe, s.labelEn), Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Chosen(selected)
        }
        Text(purpose(s), color = SlesColors.TextSecondary, fontSize = 13.sp, lineHeight = 17.sp)
        if (s == recommendedStyle()) TagLabel(Tag.Recommended)
    }
}

/** An option that is on or off; the large picture on top shows what it does. */
@Composable
internal fun SwitchRow(label: String, text: String, on: Boolean, tag: Tag? = null, onChange: (Boolean) -> Unit) =
    Row(Modifier.fillMaxWidth().toggleable(on, role = Role.Switch, onValueChange = onChange).padding(vertical = 17.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.Start, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(label, fontSize = 15.5.sp, fontWeight = FontWeight.Bold)
            if (text.isNotEmpty()) Text(text, color = SlesColors.TextSecondary, fontSize = 13.5.sp, lineHeight = 18.5.sp)
            if (tag != null) Box(Modifier.padding(top = 3.dp)) { TagLabel(tag) }
        }
        Toggle(on)
    }

/** Game marking choices, with explicit tradeoffs and the same one real preview above. */
@Composable
private fun MarkSettings(settings: SlengineSettings, onUpdate: ((SlengineSettings) -> SlengineSettings) -> Unit) {
    val context = LocalContext.current
    val weak = remember { com.slesdrafts.slengine.service.HeatRisk.of(context) }
    var ask by rememberSaveable { mutableStateOf<MarkStyle?>(null) }
    fun choose(style: MarkStyle) = onUpdate { it.copy(markGrid = true, markStyle = style) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SettingsGroupIntro(t("Im Spiel markieren", "Mark in the game"),
            t("Markierungen sind optional. Die Team-Hinweise im Fenster bleiben auch ohne Markierungen sichtbar.",
                "Grid marks are optional. Team advice stays visible in the overlay even without them."))
        SettingsBox {
            Column(Modifier.selectableGroup()) {
                OverlayChoiceRow(t("Aus", "Off"), t("Keine Markierungen auf den Brawlern.", "No marks on the brawler grid."), !settings.markGrid) {
                    onUpdate { it.copy(markGrid = false) }
                }
                Hairline()
                OverlayChoiceRow(t("Mit Rang", "With ranks"), t("Zeigt nummerierte Alternativen.", "Shows numbered alternatives."),
                    settings.markGrid && settings.markStyle == MarkStyle.RANK) {
                    if (weak && !settings.markGrid) ask = MarkStyle.RANK else choose(MarkStyle.RANK)
                }
                Hairline()
                OverlayChoiceRow(t("Bester groß", "Best one large"), t("Hebt die beste Empfehlung hervor.", "Highlights the best suggestion."),
                    settings.markGrid && settings.markStyle == MarkStyle.BANNER) {
                    if (weak && !settings.markGrid) ask = MarkStyle.BANNER else choose(MarkStyle.BANNER)
                }
            }
        }
        if (weak) SettingsBox {
            Text(t("Dein Gerät wird damit wahrscheinlich heiß. Schalte es aus, wenn das Spiel ruckelt.", "This will probably make your device hot. Turn it off if the game stutters."),
                color = SlesColors.TextSecondary, fontSize = 13.5.sp, lineHeight = 18.5.sp,
                modifier = Modifier.padding(vertical = 10.dp))
        }
    }
    ask?.let { style -> Dialog({ ask = null }) { HeatCard({ ask = null; choose(style) }) { ask = null } } }
}

@Composable
internal fun HeatCard(onAccept: () -> Unit, onLeave: () -> Unit) = Card(padding = 20.dp, gap = 14.dp) {
    Text(t("Dein Gerät wird wahrscheinlich heiß", "Your device will probably get hot"), fontSize = 19.sp, lineHeight = 24.sp, fontWeight = FontWeight.ExtraBold)
    Text(t("Es ist nicht besonders stark. Mit den Markierungen kann es überhitzen, und das Spiel kann ruckeln.", "It is not very powerful. With the marks it can overheat, and the game can stutter."), color = SlesColors.TextSecondary, fontSize = 15.sp, lineHeight = 21.sp)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ActionButton(t("Auslassen", "Leave it off"), Modifier.fillMaxWidth(), primary = true, onClick = onLeave)
        ActionButton(t("Trotzdem einschalten", "Turn on anyway"), Modifier.fillMaxWidth(), onClick = onAccept)
    }
}

/** About as large as in the game: on a phone held upright the picture is turned. */
@Composable
internal fun FullSize(settings: SlengineSettings, scale: Float?, scene: PreviewScene, live: com.slesdrafts.slengine.model.OverlayHudState? = null, onClose: () -> Unit) =
    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false)) {
        val close = t("Schließen", "Close")
        BoxWithConstraints(Modifier.fillMaxSize().background(SlesColors.Background).clickable(onClickLabel = close, onClick = onClose), contentAlignment = Alignment.Center) {
            val turned = maxHeight > maxWidth
            val ratio = PreviewView.W / PreviewView.H
            val size = if (turned) minOf(maxWidth, maxHeight / ratio).let { Modifier.size(it, it * ratio) } else minOf(maxHeight, maxWidth / ratio).let { Modifier.size(it * ratio, it) }
            OverlayPreview(settings, settings.overlayStyle, scale, size, turned, scene, moving = true, live = live)
        }
    }

/** In two words, for whom a look is made. */
@Composable
private fun purpose(s: OverlayStyle) = when (s) {
    OverlayStyle.KLASSISCH -> t("Zeigt alles", "Shows everything")
    OverlayStyle.UEBERTRAGUNG -> t("Für Streams", "For streams")
    OverlayStyle.KARTEN -> t("Mit Duellen", "With matchups")
    OverlayStyle.INSEL -> t("Klein und knapp", "Small and brief")
    OverlayStyle.SOCKEL -> t("Ganz flach", "Very flat")
    OverlayStyle.FUGE -> t("Schmal", "Narrow")
    OverlayStyle.SPIEL -> t("Direkt am Pick", "Right at the pick")
    OverlayStyle.STRATEGE -> t("Denkt voraus", "Thinks ahead")
    OverlayStyle.PIP -> t("Zeigt auf den Brawler", "Points to the brawler")
    OverlayStyle.FROST -> t("Team und Rangliste getrennt", "Team advice and rankings together")
}
