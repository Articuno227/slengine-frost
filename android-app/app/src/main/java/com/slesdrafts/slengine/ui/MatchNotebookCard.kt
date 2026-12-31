package com.slesdrafts.slengine.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.slesdrafts.slengine.engine.FrostMatchNotebook
import com.slesdrafts.slengine.engine.PersonalMatchNotebook
import com.slesdrafts.slengine.engine.MatchOutcomeReader
import com.slesdrafts.slengine.engine.SavedDraft
import com.slesdrafts.slengine.model.BrawlerCatalog
import kotlinx.coroutines.launch

@Composable
internal fun MatchNotebookCard(state: FrostMatchNotebook.ViewState) {
    val scope = rememberCoroutineScope()
    var confirm by remember { mutableStateOf(false) }
    var confirmDetection by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    fun change(on: Boolean) {
        busy = true
        scope.launch { try { FrostMatchNotebook.setEnabled(on) } finally { busy = false } }
    }
    fun changeDetection(on: Boolean) {
        busy = true
        scope.launch { try { FrostMatchNotebook.setOutcomeHintsEnabled(on) } finally { busy = false } }
    }
    if (confirmDetection) AlertDialog(
        onDismissRequest = { confirmDetection = false },
        title = { Text(t("Matchergebnis erkennen", "Detect match results")) },
        text = { Text(t(
            "Mit deiner Einwilligung liest Frost das Endergebnis nach einem erkannten Matchstart nur auf deinem Gerät. Die erkannte Empfehlung wird erst nach deiner Bestätigung gespeichert und kann deine persönlichen Pick-Tipps beeinflussen. Keine Bilder, Spielernamen, Cloud-Übertragung oder automatische Aufzeichnung.",
            "With your consent, Frost reads the final result after a recognized match start only on your device. The detected result is saved only after you confirm it and may influence your personal pick advice. No images, player names, cloud transfers or automatic recording."
        )) },
        confirmButton = { TextButton(onClick = { confirmDetection = false; changeDetection(true) }) { Text(t("Ergebnis-Erkennung erlauben", "Allow result detection")) } },
        dismissButton = { TextButton(onClick = { confirmDetection = false }) { Text(t("Abbrechen", "Cancel")) } }
    )
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text(t("Lokales Match-Tagebuch", "Local match notebook")) },
        text = { Text(t(
            "Trage nach dem Match deinen eigenen Brawler und das Ergebnis freiwillig ein. Bis zu 120 Einträge bleiben standardmäßig auf diesem Gerät. Keine automatische Cloud-Sicherung oder Übertragung; manuelle Sicherung ist optional. Sie sind ein schwaches Signal für deine lokalen Pick-Empfehlungen. Keine automatische Match-Erfassung. Du kannst alles löschen.",
            "Voluntarily enter your own brawler and result after the match. Up to 120 entries stay on this device by default. No automatic cloud backup or transfer; manual backup is optional. They are a weak signal for your personal pick recommendations. No automatic match recording. You can erase everything."
        )) },
        confirmButton = { TextButton(onClick = { confirm = false; change(true) }) { Text(t("Einwilligen", "Allow local notebook")) } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text(t("Abbrechen", "Cancel")) } }
    )
    Card(padding = 12.dp, gap = 6.dp) {
        Text(t("Lokales Match-Tagebuch", "Local match notebook"), fontSize = 17.sp, fontWeight = FontWeight.Bold)
        Text(t("Nur freiwillige eigene Ergebnisse nach dem Match. Keine Übertragung.", "Optional personal results after the match. No transfers."),
            color = SlesColors.TextSecondary, fontSize = 13.sp, lineHeight = 18.sp)
        if (!state.enabled) {
            TextButton(enabled = state.ready && !busy, onClick = { confirm = true }) { Text(t("Aktivieren", "Enable")) }
            if (state.failed) TextButton(enabled = !busy, onClick = { change(false) }) { Text(t("Löschen erneut versuchen", "Try erasing again")) }
        } else {
            Text(t("Matchergebnis erkennen", "Detect match results"), fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Text(t("Vorschlag nach dem Match, erst mit Bestätigung im Verlauf speichern.",
                "Suggest the result after a match; save it only when confirmed in History."),
                color = SlesColors.TextSecondary, fontSize = 13.sp)
            TextButton(enabled = !busy, onClick = {
                if (state.outcomeHintsEnabled) changeDetection(false) else confirmDetection = true
            }) { Text(if (state.outcomeHintsEnabled) t("Ergebnis-Erkennung deaktivieren", "Disable result detection")
                else t("Ergebnis-Erkennung aktivieren", "Enable result detection")) }
            val stats = state.stats
            val count = stats.values.sumOf { it.samples }
            Text(t("$count eigene Ergebnisse", "$count personal results"), color = SlesColors.TextPrimary, fontSize = 14.sp)
            for ((key, s) in stats.entries.sortedByDescending { it.value.samples }.take(5)) {
                Text("${BrawlerCatalog.displayName(key)} · ${s.wins} W / ${s.losses} L / ${s.draws} D",
                    color = SlesColors.TextSecondary, fontSize = 13.sp)
            }
            Text(t("Vertrautheit erst ab 8 eingetragenen Spielen; kein persönlicher Win-Rate-Nachweis.",
                "Familiarity from at least 8 entered results; not a verified personal win rate."),
                fontSize = 12.sp, color = SlesColors.TextSecondary)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(enabled = !busy, onClick = {
                    busy = true
                    scope.launch { try { FrostMatchNotebook.clear() } finally { busy = false } }
                }) { Text(t("Daten löschen", "Clear data")) }
                TextButton(enabled = !busy, onClick = { change(false) }) { Text(t("Deaktivieren", "Disable and erase")) }
            }
        }
        if (state.failed) Text(t("Speichern oder Löschen fehlgeschlagen.", "Saving or deleting failed."), color = SlesColors.Yellow, fontSize = 13.sp)
    }
}

@Composable
internal fun MatchNotebookResult(draft: SavedDraft, revision: Int, hint: MatchOutcomeReader.Hint? = null) {
    val existing = remember(draft.timeMs, revision) { FrostMatchNotebook.note(draft.timeMs) }
    var dialog by remember(draft.timeMs) { mutableStateOf(false) }
    var selected by remember(draft.timeMs, revision) { mutableStateOf(existing?.brawler ?: hint?.ownKey) }
    val scope = rememberCoroutineScope()
    val titles = mapOf(
        PersonalMatchNotebook.Outcome.WIN to t("Sieg", "Win"),
        PersonalMatchNotebook.Outcome.LOSS to t("Niederlage", "Loss"),
        PersonalMatchNotebook.Outcome.DRAW to t("Unentschieden", "Draw")
    )
    if (hint != null && existing == null) {
        val own = hint.ownKey?.takeIf { it in draft.blue }
        Text(t("Erkanntes Ergebnis", "Detected result") + ": " + titles.getValue(hint.outcome),
            color = SlesColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(onClick = {
                if (own != null) scope.launch { FrostMatchNotebook.record(draft, own, hint.outcome) }
                else dialog = true
            }) {
                Text(if (own != null) t("Bestätigen", "Confirm") + " · " + BrawlerCatalog.displayName(own)
                    else t("Brawler auswählen", "Choose brawler"))
            }
            TextButton(onClick = { scope.launch { FrostMatchNotebook.dismissOutcome(draft.timeMs) } }) {
                Text(t("Verwerfen", "Dismiss"))
            }
        }
    }
    TextButton(onClick = { dialog = true }) {
        Text(existing?.let { "${BrawlerCatalog.displayName(it.brawler)} · ${titles.getValue(it.outcome)}" }
            ?: t("Eigenes Ergebnis eintragen", "Record my result"))
    }
    if (dialog) AlertDialog(
        onDismissRequest = { dialog = false },
        title = { Text(t("Dein Brawler und Ergebnis", "Your brawler and result")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(t("Mit wem hast du gespielt?", "Who did you play?"))
                for (key in draft.blue.map(BrawlerCatalog::canonicalKey).distinct().filter { BrawlerCatalog.info(it) != null }) {
                    TextButton(onClick = { selected = key }) {
                        Text((if (selected == key) "✓ " else "") + BrawlerCatalog.displayName(key))
                    }
                }
                for (outcome in PersonalMatchNotebook.Outcome.entries) {
                    TextButton(enabled = selected != null, onClick = {
                        val key = selected ?: return@TextButton
                        dialog = false
                        scope.launch { FrostMatchNotebook.record(draft, key, outcome) }
                    }) { Text(titles.getValue(outcome)) }
                }
                if (existing != null) TextButton(onClick = {
                    dialog = false
                    scope.launch { FrostMatchNotebook.remove(draft.timeMs) }
                }) { Text(t("Ergebnis löschen", "Remove result")) }
            }
        },
        confirmButton = { TextButton(onClick = { dialog = false }) { Text(t("Schließen", "Close")) } }
    )
}
