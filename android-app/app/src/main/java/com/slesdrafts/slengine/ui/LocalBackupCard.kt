package com.slesdrafts.slengine.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.slesdrafts.slengine.engine.FrostMatchNotebook
import com.slesdrafts.slengine.engine.LocalBackup
import com.slesdrafts.slengine.engine.SlengineSessionStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Manual SAF export/import. Never uploads files or requests broad storage permissions. */
@Composable
internal fun LocalBackupCard(live: Boolean) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val notes by FrostMatchNotebook.state.collectAsState()
    var includeNotes by rememberSaveable { mutableStateOf(false) }
    var restoreNotes by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<LocalBackup.Data?>(null) }
    var message by remember { mutableStateOf<Int?>(null) } // 1 saved, 2 restored, 3 failed, 4 active live
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri: Uri? ->
        if (uri != null) {
            busy = true
            scope.launch {
                try {
                    if (SlengineSessionStore.state.value.isLiveActive) {
                        message = 4
                    } else {
                        val data = SlengineSessionStore.exportLocalBackup(includeNotes && notes.enabled)
                        val bytes = withContext(Dispatchers.IO) {
                            LocalBackup.encode(data).also { LocalBackup.decode(it) }
                        }
                        withContext(Dispatchers.IO) {
                            val stream = context.contentResolver.openOutputStream(uri, "wt") ?: error("Cannot open backup")
                            stream.use { it.write(bytes); it.flush() }
                        }
                        message = 1
                    }
                } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                catch (_: Exception) { message = 3 }
                finally { busy = false }
            }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            busy = true
            scope.launch {
                try {
                    restoreNotes = false
                    pending = withContext(Dispatchers.IO) {
                        val stream = context.contentResolver.openInputStream(uri) ?: error("Cannot read backup")
                        stream.use(LocalBackup::read)
                    }
                    message = null
                } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                catch (_: Exception) { message = 3; pending = null }
                finally { busy = false }
            }
        }
    }
    pending?.let { data ->
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text(t("Sicherung wiederherstellen", "Restore backup")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(t("Einstellungen, Overlay-Positionen, Komfortlisten und Draft-Verlauf werden ersetzt. Konto, Berechtigungen und Serverlimits bleiben unverändert.",
                        "Settings, overlay positions, comfort lists and draft history will be replaced. Account, permissions and server limits remain unchanged."))
                    Text(t("Gespeicherte Drafts", "Saved drafts") + ": " + data.drafts.size)
                    if (data.notebook != null) {
                        Text(t("Nur bei Auswahl werden vorhandene Match-Notizen ersetzt und das lokale Tagebuch aktiviert.",
                            "Only if selected, existing match notes are replaced and the local notebook is enabled."))
                        BackupChoice(restoreNotes, enabled = notes.ready) { restoreNotes = it }
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = !busy && !live, onClick = {
                    val withNotes = restoreNotes && data.notebook != null
                    pending = null
                    busy = true
                    scope.launch {
                        try {
                            message = if (SlengineSessionStore.state.value.isLiveActive) 4
                            else if (SlengineSessionStore.restoreLocalBackup(data, withNotes)) 2 else 3
                        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                        catch (_: Exception) { message = 3 }
                        finally { busy = false }
                    }
                }) { Text(t("Ersetzen und wiederherstellen", "Replace and restore")) }
            },
            dismissButton = { TextButton(onClick = { pending = null }) { Text(t("Abbrechen", "Cancel")) } }
        )
    }

    Text(t("Sicherung und Wiederherstellung", "Backup and restore"), Modifier.padding(start = 8.dp, top = 5.dp, bottom = 8.dp),
        color = MaterialTheme.colorScheme.primary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
    Card(padding = 12.dp, gap = 8.dp) {
        Text(t("Manuelle JSON-Datei", "Manual JSON file"), fontSize = 17.sp, fontWeight = FontWeight.Bold)
        Text(t("Sichert Einstellungen, Overlay-Größe und -Positionen, Komfortlisten und Draft-Verlauf. Keine Kontodaten, Bilder, Serverlimits oder Leistungsdaten.",
            "Saves settings, overlay size and positions, comfort lists and draft history. No account data, images, server limits or performance metrics."),
            fontSize = 13.sp, color = SlesColors.TextSecondary, lineHeight = 18.sp)
        Text(t("Die Datei ist nicht verschlüsselt. Wähle einen lokalen Ordner für eine rein lokale Sicherung.",
            "The file is not encrypted. Choose a local folder for a strictly local backup."),
            fontSize = 13.sp, color = SlesColors.TextSecondary, lineHeight = 18.sp)
        if (notes.enabled) BackupChoice(includeNotes, !busy && !live) { includeNotes = it }
        ActionButton(t("Sicherung erstellen", "Create backup"), Modifier.fillMaxWidth(), Glyph.Download,
            enabled = !busy && !live) { message = null; export.launch("SlengineFrost-backup.json") }
        ActionButton(t("Sicherung wiederherstellen", "Restore backup"), Modifier.fillMaxWidth(), Glyph.Reload,
            enabled = !busy && !live) { message = null; importLauncher.launch(arrayOf("*/*")) }
        if (live || message == 4) Text(t("Live zuerst stoppen.", "Stop Live first."), color = SlesColors.TextSecondary, fontSize = 13.sp)
        when (message) {
            1 -> Text(t("Sicherung gespeichert.", "Backup saved."), color = SlesColors.Green, fontSize = 13.sp)
            2 -> Text(t("Sicherung wiederhergestellt.", "Backup restored."), color = SlesColors.Green, fontSize = 13.sp)
            3 -> Text(t("Sicherung ungültig oder Datei konnte nicht verarbeitet werden.", "Invalid backup or file could not be processed."),
                color = SlesColors.Yellow, fontSize = 13.sp)
            else -> Unit
        }
    }
}

@Composable
private fun BackupChoice(checked: Boolean, enabled: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().toggleable(value = checked, enabled = enabled, role = Role.Checkbox, onValueChange = change),
        verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked, onCheckedChange = null, enabled = enabled)
        Spacer(Modifier.width(8.dp))
        Text(t("Freiwillige Match-Notizen einschließen", "Include optional match notes"), fontSize = 13.sp)
    }
}
