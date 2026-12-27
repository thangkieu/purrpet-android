package com.thangkieu.purrpet.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.thangkieu.purrpet.data.BackupPlace
import com.thangkieu.purrpet.data.BackupStatus
import com.thangkieu.purrpet.data.Backups
import com.thangkieu.purrpet.data.DriveStep
import com.thangkieu.purrpet.data.PetDrive
import com.thangkieu.purrpet.data.Waiting
import uk.purrspective.drive.DriveFile
import uk.purrspective.drive.DriveState
import uk.purrspective.drive.PurrDrive
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Google Drive in Settings: connect, or the account and what you can do with it. */
@Composable
internal fun DriveSettings(drive: DriveState, status: BackupStatus) {
    val context = LocalContext.current
    val free = status.busy == null
    val google = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { Backups.answered(context, it.data) }
    LaunchedEffect(status.ask, free) {
        // The answer needs the way clear, so not while it's still finishing.
        val ask = status.ask?.takeIf { free } ?: return@LaunchedEffect
        Backups.asked()
        runCatching { google.launch(IntentSenderRequest.Builder(ask.intentSender).build()) }.onFailure { Backups.couldNotAsk() }
    }
    fun start(step: DriveStep) = Backups.drive(context, step)

    if (!drive.connected) {
        Hint(
            "Keeps your pets the same on every phone you connect to the same Google account, and saves a backup each week, with your covers. " +
                "It all stays in a folder called ${PetDrive.APP.folder} in your own Drive. Purr Pet can only see the files it made there.",
        )
        Progress(status, BackupPlace.Drive)
        Button(enabled = free, onClick = { start(DriveStep.Connect) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Connect Google Drive") }
        return
    }
    Hint("Connected" + drive.email?.let { " · $it" }.orEmpty())
    Progress(status, BackupPlace.Drive)
    SwitchRow(
        "Sync your phones",
        if (!drive.sync) "Joins your pets here with those on your other phones."
        else "What you do with a pet shows on your other phones too, also when you remove one. Theme, covers and widgets stay separate.",
        drive.sync, free,
    ) { if (it) start(DriveStep.SyncOn) else Backups.syncOff(context) }
    if (drive.sync) {
        drive.problem?.let { Note(it) }
        ActionRow("Sync now", if (drive.syncedAt > 0) "Last synced: ${whenText(drive.syncedAt)}" else "Not synced yet", free) { start(DriveStep.SyncNow) }
    }
    SwitchRow("Back up every week", "Keeps the last ${PurrDrive.KEEP} backups from this phone.", drive.weekly, free) { Backups.weekly(context, it) }
    if (drive.misses >= 2) Note("The weekly backup didn't go through. Purr Pet keeps trying, or tap Back up now.")
    ActionRow(
        "Back up now",
        if (drive.savedAt > 0) "Last: ${whenText(drive.savedAt)} · ${plural(drive.copies, "copy", "copies")} from this phone" else "No backup from this phone yet",
        free,
    ) { start(DriveStep.BackUp) }
    ActionRow("Restore from Drive", "Pick a backup. You see what's in it before anything changes.", free) { start(DriveStep.Restore) }
    OutlinedButton(enabled = free, onClick = { Backups.disconnect(context) }) { Text("Disconnect") }
}

/** What's going on, or how the last thing went, in the part of Settings it belongs to. */
@Composable
internal fun Progress(status: BackupStatus, place: BackupPlace) {
    if (status.place != place) return
    status.note?.let { Note(it) }
    status.busy?.let {
        Hint(it)
        LinearProgressIndicator(Modifier.fillMaxWidth())
    }
}

/** The dialogs of a restore: which backup in Drive, then whether you're sure. */
@Composable
internal fun RestoreDialogs(status: BackupStatus, syncing: Boolean) {
    val context = LocalContext.current
    if (status.busy != null) return
    val waiting = status.waiting
    val backups = status.backups
    if (waiting != null) RestoreDialog(waiting, syncing, onClose = Backups::cancel) { Backups.restore(context) }
    else if (backups != null) PickBackupDialog(backups, onClose = Backups::cancel) { Backups.pick(context, it) }
}

@Composable
internal fun PickBackupDialog(backups: List<DriveFile>, onClose: () -> Unit, onPick: (DriveFile) -> Unit) = AlertDialog(
    onDismissRequest = onClose,
    title = { Text("Restore from Drive") },
    text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            backups.forEach { f ->
                val inside = listOfNotNull(f.count("pets")?.let { plural(it, "pet") }, f.count("gifts")?.let { plural(it, "gift") }).joinToString(" · ")
                val from = if (f.here) "This phone" else f.device ?: "Another phone"
                ActionRow(whenText(f.createdAt), listOf(from, inside).filter { it.isNotEmpty() }.joinToString("\n"), true) { onPick(f) }
            }
        }
    },
    confirmButton = {},
    dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } },
)

@Composable
internal fun RestoreDialog(waiting: Waiting, syncing: Boolean, onClose: () -> Unit, onRestore: () -> Unit) {
    val b = waiting.backup
    val names = b.pets.values.map { it.name }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(if (waiting.copy != null) "Go back?" else "Restore this backup?") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("From ${whenText(b.madeAt)}: ${plural(names.size, "pet")} and ${plural(b.giftCount, "gift")}.")
                if (names.isNotEmpty()) Text(names.joinToString())
                val covers = b.homeCovers?.covers?.size ?: 0
                if (covers > 0) Text("With ${plural(covers, "cover")} for the top of the app.")
                Text("It replaces the pets, their galleries${if (b.homeCovers != null) ", your covers" else ""} and the theme in Purr Pet." + if (syncing) " Sync is on, so your other phones change too." else "")
                if (waiting.copy == null) Text("What you have now is kept, so you can go back.")
            }
        },
        confirmButton = { TextButton(onClick = onRestore) { Text(if (waiting.copy != null) "Go back" else "Restore") } },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } },
    )
}

@Composable
private fun SwitchRow(title: String, about: String, on: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().toggleable(on, enabled = enabled, role = Role.Switch, onValueChange = onChange).padding(vertical = 4.dp),
    horizontalArrangement = Arrangement.spacedBy(12.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f)) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        Hint(about)
    }
    Switch(checked = on, onCheckedChange = null, enabled = enabled)
}

@Composable
internal fun ActionRow(title: String, about: String, enabled: Boolean, onClick: () -> Unit) =
    Column(Modifier.fillMaxWidth().clickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(vertical = 8.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        Hint(about)
    }

private fun plural(n: Int, one: String, many: String = "${one}s") = "$n ${if (n == 1) one else many}"

private fun DriveFile.count(label: String) = labels[label]?.toIntOrNull()

private fun whenText(at: Long): String = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("EEE d MMM yyyy, h:mm a"))
