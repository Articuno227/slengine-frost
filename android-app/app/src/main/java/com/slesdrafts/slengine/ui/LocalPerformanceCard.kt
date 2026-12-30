package com.slesdrafts.slengine.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.slesdrafts.slengine.service.FrostTechnicalMetrics
import com.slesdrafts.slengine.service.LocalTechnicalMetrics
import kotlinx.coroutines.launch

/** Separate, explicit consent; the normal session diagnostic is not persistent. */
@Composable
internal fun LocalPerformanceCard(live: Boolean) {
    val context = LocalContext.current
    val state by FrostTechnicalMetrics.state.collectAsState()
    val scope = rememberCoroutineScope()
    var confirm by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { FrostTechnicalMetrics.init(context) }
    fun change(enable: Boolean) {
        if (busy || (live && enable)) return
        busy = true
        scope.launch { try { FrostTechnicalMetrics.setEnabled(enable) } finally { busy = false } }
    }

    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text(t("Lokale Leistungsmessung", "Local performance measurements")) },
        text = { Text(t(
            "Nur gemessene Laufzeiten werden als lokale Statistik gespeichert. Keine Spieler, Kennungen, Matchdaten, Bilder, Cloud-Backups oder Netzwerkübertragung. Du kannst jederzeit abschalten und alles löschen.",
            "Only measured durations are stored as local statistics. No players, identifiers, match data, images, cloud backups or network transfers. You can disable and erase them anytime."
        )) },
        confirmButton = { TextButton(onClick = { confirm = false; change(true) }) { Text(t("Einwilligen", "Allow local measurements")) } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text(t("Abbrechen", "Cancel")) } }
    )

    Text(t("Datenschutz und Leistung", "Privacy and performance"), Modifier.padding(start = 8.dp, top = 5.dp, bottom = 8.dp),
        color = MaterialTheme.colorScheme.primary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
    Card(padding = 12.dp, gap = 8.dp) {
        Row(Modifier.fillMaxWidth().toggleable(state.enabled, enabled = state.ready && !busy && (!live || state.enabled), role = Role.Switch) {
            if (it) confirm = true else change(false)
        }.padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(t("Lokale Leistungsmessung", "Local performance measurements"), fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Text(t("Freiwillig. Nur auf diesem Gerät, standardmäßig aus.", "Optional. Only on this device, off by default."),
                    color = SlesColors.TextSecondary, fontSize = 13.sp, lineHeight = 18.sp)
            }
            Toggle(state.enabled)
        }
        if (state.enabled) {
            fun format(r: LocalTechnicalMetrics.Range?): String = r?.let {
                when (val upper = it.upperMs) {
                    null -> "≥${it.lowerMs} ms"
                    it.lowerMs -> "${it.lowerMs} ms"
                    else -> "${it.lowerMs}–$upper ms"
                }
            } ?: "–"
            @Composable fun Line(label: String, summary: LocalTechnicalMetrics.Summary?) {
                Text(label, color = SlesColors.TextPrimary, fontSize = 14.sp)
                Text("p50: ${format(summary?.p50)}  ·  p95: ${format(summary?.p95)}  ·  n=${summary?.samples ?: 0}",
                    color = SlesColors.TextSecondary, fontSize = 12.sp)
            }
            Line(t("Bild bis Analyse", "Frame to analysis"), state.analysis)
            Line(t("Akzeptierter Pick bis Antwort", "Accepted pick to answer"), state.answer)
            Text(t("p95 ab 20 Messungen. Kein direkter Messwert für die Anzeige im Spiel.", "p95 after 20 samples. Not a direct in-game display latency measurement."),
                color = SlesColors.TextSecondary, fontSize = 12.sp, lineHeight = 16.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(enabled = !busy && !live, onClick = {
                    busy = true
                    scope.launch { try { FrostTechnicalMetrics.refresh() } finally { busy = false } }
                }) { Text(t("Aktualisieren", "Refresh")) }
                TextButton(enabled = !busy && !live, onClick = {
                    busy = true
                    scope.launch { try { FrostTechnicalMetrics.clear() } finally { busy = false } }
                }) { Text(t("Messwerte löschen", "Clear measurements")) }
            }
        }
        if (live && !state.enabled) Text(t("Live zuerst stoppen.", "Stop Live first."), color = SlesColors.TextSecondary, fontSize = 12.sp)
        if (state.failed) {
            Text(t("Speichern oder Löschen fehlgeschlagen.", "Saving or deleting measurements failed."),
                color = SlesColors.Yellow, fontSize = 13.sp)
            if (!state.enabled) TextButton(enabled = !busy, onClick = { change(false) }) {
                Text(t("Löschen erneut versuchen", "Try erasing again"))
            }
        }
    }
}
