package ie.getmehome.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ie.getmehome.AppState
import ie.getmehome.data.Backup
import ie.getmehome.data.BackupFile
import ie.getmehome.data.Time

/** Backup to iCloud: on or off, when it was last saved, and getting a backup back. */
@Composable
fun BackupCard() {
    val backup = AppState.backup
    val state by backup.state.collectAsState()
    BackupCardContent(state, backup::turnOn, backup::lookForBackup, backup::saveNow, backup::turnOff)
    state.found?.let { FoundBackupDialog(it, backup::restoreFound, backup::replaceFound, backup::leaveFound) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BackupCardContent(
    state: Backup.State,
    onTurnOn: () -> Unit,
    onRestore: () -> Unit,
    onSaveNow: () -> Unit,
    onTurnOff: (deleteBackup: Boolean) -> Unit,
) {
    var turningOff by remember { mutableStateOf(false) }
    val free = !state.busy
    InfoCard("Backup to iCloud") {
        if (state.on) {
            Text(
                if (state.savedAt == 0L) "On. Nothing backed up yet."
                else "On. Last backed up at ${Time.whenText(state.savedAt)}.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                "Your journeys, favourites and home are copied to your iCloud whenever they change.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Text(
                "Keep a copy of your journeys, favourites and home in your own iCloud, and get them back on a new phone.",
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (state.on) {
                OutlinedButton(onClick = onSaveNow, enabled = free) { Text("Back up now") }
                TextButton(onClick = { turningOff = true }, enabled = free) { Text("Turn off") }
            } else {
                Button(onClick = onTurnOn, enabled = free) { Text("Turn on backup") }
                OutlinedButton(onClick = onRestore, enabled = free) { Text("Restore") }
            }
        }
        if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        state.message?.let {
            Text(
                it, style = MaterialTheme.typography.bodySmall,
                color = if (state.isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            )
        }
    }
    if (turningOff) {
        AlertDialog(
            onDismissRequest = { turningOff = false },
            title = { Text("Turn off backup?") },
            text = { Text("Everything stays on this phone. You can keep the copy in iCloud for later, or delete it.") },
            confirmButton = { TextButton(onClick = { turningOff = false; onTurnOff(false) }) { Text("Keep the copy") } },
            dismissButton = {
                TextButton(onClick = { turningOff = false; onTurnOff(true) }) {
                    Text("Delete it", color = MaterialTheme.colorScheme.error)
                }
            },
        )
    }
}

/** A backup this phone didn't make, or that differs from what's on it: nothing is overwritten until the user says so. */
@Composable
fun FoundBackupDialog(found: BackupFile, onRestore: () -> Unit, onReplace: () -> Unit, onLeave: () -> Unit) {
    AlertDialog(
        onDismissRequest = onLeave,
        title = { Text("Restore your backup?") },
        text = {
            Text(
                "Found a backup" + (if (found.deviceName.isBlank()) "" else " from ${found.deviceName}") +
                    ", saved at ${Time.whenText(found.savedAt)}: ${found.items.summary()}.\n\n" +
                    "Restoring adds these to what's on this phone. Anything that's in both goes back to how it was in the backup."
            )
        },
        confirmButton = {
            // One under the other: three choices don't fit side by side.
            Column(Modifier.fillMaxWidth()) {
                Button(onClick = onRestore, Modifier.fillMaxWidth()) { Text("Restore") }
                TextButton(onClick = onReplace, Modifier.fillMaxWidth()) { Text("Replace it with what's on this phone") }
                TextButton(onClick = onLeave, Modifier.fillMaxWidth()) { Text("Not now") }
            }
        },
    )
}
