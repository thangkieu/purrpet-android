package com.thangkieu.purrpet.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.updateAll
import com.thangkieu.purrpet.core.ThemeMode
import com.thangkieu.purrpet.data.BackupPlace
import com.thangkieu.purrpet.data.BackupStatus
import com.thangkieu.purrpet.data.Backups
import com.thangkieu.purrpet.data.DriveState
import com.thangkieu.purrpet.data.DriveStore
import com.thangkieu.purrpet.data.Store
import com.thangkieu.purrpet.data.ZipBackup
import com.thangkieu.purrpet.widgets.PetWidget
import kotlinx.coroutines.launch

/** Settings, on the page's ground so each section's card stands out. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(mode: ThemeMode, onCovers: () -> Unit, onClose: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onClose, containerColor = MaterialTheme.colorScheme.background) { SettingsContent(mode, onCovers) }
}

@Composable
internal fun SettingsContent(mode: ThemeMode, onCovers: () -> Unit) {
    val context = LocalContext.current
    val status by Backups.status.collectAsState()
    val drive by remember { DriveStore.data(context) }.collectAsState(initial = DriveState())
    RestoreDialogs(status, drive.sync)
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Settings", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(start = 4.dp))
        ThemeSection(mode)
        Section("Cover") { ActionRow("Your covers", "Photos and videos for the top of the app, and how they look.", true, onCovers) }
        Section("Google Drive") { DriveSettings(drive, status) }
        Section("Backup file") { BackupFileSettings(status) }
        Section("About") {
            val version = remember {
                runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: ""
            }
            Hint("Purr Pet $version. Your pets and covers stay on this phone unless you connect Google Drive. Purr Pet uses the internet only for that.")
        }
        Credit(Modifier.fillMaxWidth().padding(top = 8.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ThemeSection(mode: ThemeMode) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    Section("Theme") {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            ThemeMode.entries.forEachIndexed { i, m ->
                SegmentedButton(
                    selected = m == mode,
                    onClick = {
                        scope.launch {
                            Store.update(context) { it.copy(themeMode = m) }
                            runCatching { PetWidget().updateAll(context) }
                        }
                    },
                    shape = SegmentedButtonDefaults.itemShape(i, ThemeMode.entries.size),
                    colors = SegmentedButtonDefaults.colors(inactiveContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
                ) { Text(m.label) }
            }
        }
        Hint("System follows your phone's dark mode. A widget uses the same choice until you pick another in its own settings.")
    }
}

/** Your pets as one zip file: export it anywhere, import it on any phone. It also reads Purr Widgets' backup file. */
@Composable
private fun BackupFileSettings(status: BackupStatus) {
    val context = LocalContext.current
    val free = status.busy == null
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        uri?.let { Backups.export(context, it) }
    }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { Backups.open(context, it) } }
    Hint("Your pets with their galleries, your covers and the theme, in one zip file. Import also reads a backup file from Purr Widgets, to bring your pets over from there.")
    Progress(status, BackupPlace.File)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        // A phone without a file picker has nothing to open.
        Button(enabled = free, onClick = { runCatching { export.launch(ZipBackup.fileName(System.currentTimeMillis())) } }) { Text("Export") }
        OutlinedButton(enabled = free, onClick = {
            // Some file apps label a zip differently. Purr Pet checks what's inside.
            runCatching { import.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")) }
        }) { Text("Import") }
    }
    val canGoBack = remember(status) { Backups.hasGoBack(context) }
    if (canGoBack) ActionRow("Go back to before the restore", "Brings back the pets and covers you had before your last import or restore.", free) { Backups.openGoBack(context) }
}

/** The sign-off: "Made with ❤️ by thangkieu in Singapore" and the copyright line. */
@Composable
private fun Credit(modifier: Modifier = Modifier) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val credit = buildAnnotatedString {
        append("Made with ❤️ by ")
        withLink(
            LinkAnnotation.Url(
                "https://me.purrspective.uk",
                TextLinkStyles(SpanStyle(fontWeight = FontWeight.Bold, textDecoration = TextDecoration.Underline)),
            ),
        ) { append("thangkieu") }
        append(" in Singapore")
    }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(credit, style = MaterialTheme.typography.labelMedium, color = muted, textAlign = TextAlign.Center)
        Text(
            "© 2026 thangkieu. All rights reserved.",
            style = MaterialTheme.typography.labelSmall,
            color = muted,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}
