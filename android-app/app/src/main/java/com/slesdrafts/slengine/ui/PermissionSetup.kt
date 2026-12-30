package com.slesdrafts.slengine.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/** A deliberate setup screen, not an automated attempt to change Android security settings. */
@Composable
internal fun PermissionSetupDialog(
    state: PermissionSetupState, error: String?, onAppInfo: (Boolean) -> Unit,
    onOverlay: () -> Unit, onNotifications: () -> Unit, onInstallSettings: () -> Unit, onFinish: () -> Unit
) {
    Dialog(onDismissRequest = onFinish, properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false, decorFitsSystemWindows = false)) {
        PermissionSetupContent(state, error, onAppInfo, onOverlay, onNotifications, onInstallSettings, onFinish)
    }
}

@Composable
internal fun PermissionSetupContent(
    state: PermissionSetupState, error: String?, onAppInfo: (Boolean) -> Unit,
    onOverlay: () -> Unit, onNotifications: () -> Unit, onInstallSettings: () -> Unit, onFinish: () -> Unit
) {
    Box(Modifier.fillMaxSize().background(SlesColors.Background).safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 560.dp).fillMaxWidth().fillMaxHeight().padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(t("Berechtigungen einrichten", "Permissions setup"),
                Modifier.semantics { heading() }, fontSize = 24.sp, lineHeight = 28.sp, fontWeight = FontWeight.ExtraBold)
            // The finish/skip button is outside the scrolling content, including on narrow phones and with large fonts.
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                PermissionDetail(t("Erteile nur den Zugriff, den du brauchst. Du kannst dies überspringen und später ändern.",
                    "Set up only the access you need. You can skip and change it later."))
                if (error != null) Text(error, color = SlesColors.Yellow, fontSize = 13.5.sp, lineHeight = 19.sp)
                Card(padding = 14.dp, gap = 10.dp) {
                    PermissionHeading(t("App-Info", "App info"), Glyph.Sliders)
                    if (state.runtimeNotifications) {
                        PermissionDetail(t("Wenn Android eine Berechtigung sperrt, öffne die App-Info, tippe auf die drei Punkte und erlaube eingeschränkte Einstellungen nur, wenn du dieser App vertraust. Fehlt die Option, überspringe diesen Schritt.",
                            "If Android greys out a permission, open App info, tap the three dots and allow restricted settings only if you trust this app. If the option is missing, skip this step."))
                    }
                    if (state.canChainNotification) {
                        PermissionDetail(t("Nach deiner Rückkehr fragt Android einmal, ob Benachrichtigungen erlaubt werden sollen.",
                            "After returning, Android will ask once whether to allow notifications."))
                        ActionButton(t("App-Info öffnen, dann Benachrichtigungen", "Open app info, then notifications"),
                            Modifier.fillMaxWidth(), Glyph.Next, primary = true) { onAppInfo(true) }
                    }
                    ActionButton(t("App-Info öffnen", "Open app info"), Modifier.fillMaxWidth(), Glyph.Sliders,
                        primary = !state.canChainNotification) { onAppInfo(false) }
                }
                Card(padding = 14.dp, gap = 10.dp) {
                    PermissionHeading(t("Über anderen Apps einblenden", "Display over other apps"), Glyph.Layers,
                        if (state.overlayAllowed) t("Erlaubt", "Allowed") else t("Nicht erlaubt", "Not allowed"), state.overlayAllowed)
                    PermissionDetail(t("Nötig, um Empfehlungen über Brawl Stars zu zeigen. Das startet keine Bildschirmaufnahme.",
                        "Required to show recommendations over Brawl Stars. This does not start screen capture."))
                    if (!state.overlayAllowed) ActionButton(t("Overlay erlauben", "Allow overlay"), Modifier.fillMaxWidth(), Glyph.Layers, onClick = onOverlay)
                }
                Card(padding = 14.dp, gap = 10.dp) {
                    PermissionHeading(t("Benachrichtigungen", "Notifications"), Glyph.Bell,
                        if (!state.runtimeNotifications) null else if (state.notificationsAllowed) t("Erlaubt", "Allowed") else t("Nicht erlaubt", "Not allowed"),
                        state.notificationsAllowed)
                    PermissionDetail(t("Optional. Zeigt den Live-Status und die Stopp-Schaltfläche. Live funktioniert auch ohne diese Erlaubnis.",
                        "Optional. Shows Live status and the stop button. Live works without this permission."))
                    if (!state.runtimeNotifications) {
                        PermissionDetail(t("Auf dieser Android-Version ist keine zusätzliche Laufzeitberechtigung nötig.",
                            "No extra runtime permission is needed on this Android version."))
                    } else if (!state.notificationsAllowed) {
                        val label = if (state.notificationSettingsOnly) t("Benachrichtigungseinstellungen öffnen", "Open notification settings")
                        else t("Benachrichtigungen erlauben", "Allow notifications")
                        ActionButton(label, Modifier.fillMaxWidth(), Glyph.Bell, onClick = onNotifications)
                    }
                }
                Card(padding = 14.dp, gap = 10.dp) {
                    PermissionHeading(t("APK-Updates installieren", "Install APK updates"), Glyph.Download,
                        if (state.installAllowed) t("Erlaubt", "Allowed") else t("Nicht erlaubt", "Not allowed"), state.installAllowed)
                    PermissionDetail(t("Optional. Nur für Updates von Slengine Frost aus der App erforderlich. Das Öffnen dieser Einstellungen installiert nichts, und Live funktioniert ohne diese Erlaubnis.",
                        "Optional. Only needed for updating Slengine Frost from the app. Opening these settings installs nothing, and Live works without this permission."))
                    ActionButton(t("Installationseinstellungen öffnen", "Open install permission settings"), Modifier.fillMaxWidth(),
                        Glyph.Sliders, onClick = onInstallSettings)
                }
                PermissionDetail(t("Die Bildschirmaufnahme wird erst angefragt, wenn du Live startest.",
                    "Screen capture is requested only when you start Live."))
            }
            ActionButton(if (state.overlayAllowed) t("Weiter", "Continue") else t("Vorerst überspringen", "Skip for now"),
                Modifier.fillMaxWidth(), primary = true, height = 52.dp, onClick = onFinish)
        }
    }
}

@Composable
private fun PermissionHeading(title: String, glyph: Glyph, status: String? = null, allowed: Boolean = false) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
        GlyphIcon(glyph, 22.dp, if (allowed) SlesColors.Green else SlesColors.TextSecondary)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, Modifier.semantics { heading() }, fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold)
            if (status != null) Text(status, color = if (allowed) SlesColors.Green else SlesColors.TextSecondary,
                fontSize = 13.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun PermissionDetail(text: String) =
    Text(text, color = SlesColors.TextSecondary, fontSize = 14.sp, lineHeight = 20.sp)

/** Permanent entry point. The card reflects actual Android grants, never an onboarding-completed preference. */
@Composable
internal fun PermissionSetupEntry(overlayAllowed: Boolean, notificationPermissionPending: Boolean, onSetup: () -> Unit) {
    Card(padding = 14.dp, gap = 9.dp) {
        PermissionHeading(t("Über anderen Apps einblenden", "Display over other apps"), Glyph.Lock,
            if (overlayAllowed) t("Erlaubt", "Allowed") else t("Nicht erlaubt", "Not allowed"), overlayAllowed)
        if (notificationPermissionPending) PermissionDetail(t("Benachrichtigungen", "Notifications") + " · " +
            t("Nicht erlaubt", "Not allowed"))
        ActionButton(t("Berechtigungen einrichten", "Permissions setup"), Modifier.fillMaxWidth(), Glyph.Sliders,
            primary = !overlayAllowed, onClick = onSetup)
    }
}
