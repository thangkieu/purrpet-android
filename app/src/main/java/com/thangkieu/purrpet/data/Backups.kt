package com.thangkieu.purrpet.data

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.Settings
import com.thangkieu.purrpet.core.Backup
import com.thangkieu.purrpet.widgets.redrawPets
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONObject
import uk.purrspective.drive.AndroidDriveAccess
import uk.purrspective.drive.DriveAuth
import uk.purrspective.drive.DriveFile
import uk.purrspective.drive.DriveState
import uk.purrspective.drive.FileDriveStore
import uk.purrspective.drive.WorkSchedule
import java.io.File
import java.io.IOException

/** Which part of Settings a note belongs to. */
enum class BackupPlace { Drive, File }

/** A backup that was read, waiting for your yes. [copy] is set when it's the copy from before a restore. [media] has the files of its covers. */
data class Waiting(val backup: Backup, val copy: File? = null, val media: File? = null)

/** What the backup parts of Settings show. */
data class BackupStatus(
    val place: BackupPlace = BackupPlace.File,
    val busy: String? = null,
    val note: String? = null,
    val waiting: Waiting? = null,
    /** The backups in Drive, for you to pick one. */
    val backups: List<DriveFile>? = null,
    /** Google's permission screen, to be opened. */
    val ask: PendingIntent? = null,
)

/** What to do with Drive once Google has said yes. */
enum class DriveStep(val doing: String) {
    Connect("Connecting…"), BackUp("Backing up…"), SyncOn("Turning on sync…"), SyncNow("Syncing…"), Restore("Looking in your Drive…")
}

/** Backup files, Google Drive and restoring. It runs in the background, so closing Settings doesn't stop it. */
object Backups {
    const val RESTORED = "Done. Your pets are here."

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val now = MutableStateFlow(BackupStatus())
    val status: StateFlow<BackupStatus> = now

    @Volatile private var made: PetDrive? = null
    @Volatile private var kept: FileDriveStore? = null
    private var after: DriveStep? = null
    private var token: String? = null

    internal fun goBack(context: Context) = GoBack(File(context.filesDir, "go-back"))

    private fun store(context: Context): FileDriveStore = kept ?: synchronized(this) {
        kept ?: FileDriveStore(File(context.applicationContext.noBackupFilesDir, "google-drive.json")).also { kept = it }
    }

    /** What this phone remembers about Drive, for Settings. */
    fun drive(context: Context): StateFlow<DriveState> = store(context).state

    private fun access(context: Context) = AndroidDriveAccess(context, PetDrive.APP, store(context))

    fun pets(context: Context): PetDrive = made ?: synchronized(this) {
        val app = context.applicationContext
        // Android's own backup leaves this folder out, so a new phone gets a name and a sync file of its own.
        val own = app.noBackupFilesDir
        made ?: PetDrive(
            Store.raw(app), store(app), access(app), goBack(app), Covers.keeper(app), File(own, "drive-sync.json"), File(app.cacheDir, "drive"),
            deviceName = { Settings.Global.getString(app.contentResolver, Settings.Global.DEVICE_NAME)?.trim()?.ifBlank { null } ?: Build.MODEL },
            schedule = WorkSchedule(app, DriveWorker::class.java),
            // What the test builds before the shared library called this phone.
            earlierDevice = { runCatching { JSONObject(File(own, "drive.json").readText()).getString("device") }.getOrNull()?.ifBlank { null } },
            onNews = { redrawPets(app) },
        ).also { made = it }
    }

    // One backup file.

    fun export(context: Context, to: Uri) = run(BackupPlace.File, "Exporting…", "The backup file couldn't be saved. Try another place.") {
        val app = context.applicationContext
        try {
            val out = app.contentResolver.openOutputStream(to, "wt") ?: throw IOException("No file")
            out.use { pets(app).write(Store.get(app), System.currentTimeMillis(), it) }
        } catch (e: Exception) {
            // Don't leave half a backup that looks like a whole one.
            runCatching { DocumentsContract.deleteDocument(app.contentResolver, to) }
            throw e
        }
        note("Exported.")
    }

    /** Reads a backup file, then waits for [restore]. */
    fun open(context: Context, from: Uri) = run(BackupPlace.File, "Reading…", "The backup file couldn't be read. It may be damaged.") {
        val input = context.applicationContext.contentResolver.openInputStream(from) ?: throw IOException("No file")
        val media = emptyFolder(context)
        val backup = input.use { ZipBackup.read(it, media) }
        now.update { it.copy(waiting = Waiting(backup, media = media)) }
    }

    /** Where a backup's covers wait for your yes. Only one backup waits at a time. */
    private fun emptyFolder(context: Context) = File(context.applicationContext.cacheDir, "restore").apply { deleteRecursively() }

    // Restoring, from wherever the backup came.

    fun hasGoBack(context: Context): Boolean = goBack(context).newest() != null

    /** Reads what was there before the last restore, then waits for [restore]. */
    fun openGoBack(context: Context) = run(BackupPlace.File, "Reading…", "The copy from before the restore couldn't be read.") {
        val copies = goBack(context)
        val file = copies.newest() ?: throw BackupProblem("There's nothing to go back to.")
        val backup = copies.read(file) ?: throw IOException("Unreadable")
        now.update { it.copy(waiting = Waiting(backup, file)) }
    }

    fun cancel() {
        now.value.waiting?.media?.deleteRecursively()
        now.update { it.copy(waiting = null, backups = null) }
    }

    /** Yes to the backup that's waiting. */
    fun restore(context: Context) {
        val waiting = now.value.waiting ?: return
        run(now.value.place, "Restoring…", "The backup couldn't be restored. Your pets are as they were.") {
            if (waiting.copy != null) pets(context).goBack(waiting.copy) else pets(context).restore(waiting.backup, waiting.media)
            waiting.media?.deleteRecursively()
            note(RESTORED)
        }
    }

    // Google Drive.

    /** Gets a token first, showing Google's screen when it has to, then does [step]. */
    fun drive(context: Context, step: DriveStep) = run(BackupPlace.Drive, step.doing, DRIVE_FAILED) {
        when (val a = pets(context).drive.authorize(pick = step == DriveStep.Connect)) {
            is DriveAuth.Token -> go(context, step, a.token)
            is DriveAuth.NeedsYou -> {
                after = step
                now.update { it.copy(ask = a.ask) }
            }
            is DriveAuth.Failed -> note(a.message)
        }
    }

    /** Google's screen is on its way, so it isn't opened twice. */
    fun asked() = now.update { it.copy(ask = null) }

    fun couldNotAsk() = now.update { it.copy(note = "Purr Pet couldn't open Google's sign-in screen.") }

    /** The answer from Google's screen. */
    fun answered(context: Context, data: Intent?) {
        val step = after ?: DriveStep.Connect
        after = null
        run(BackupPlace.Drive, step.doing, DRIVE_FAILED) {
            when (val a = access(context).afterConsent(data)) {
                is DriveAuth.Token -> go(context, step, a.token)
                is DriveAuth.Failed -> note(a.message)
                is DriveAuth.NeedsYou -> note(DRIVE_FAILED)
            }
        }
    }

    private suspend fun go(context: Context, step: DriveStep, token: String) {
        val drive = pets(context).drive
        when (step) {
            DriveStep.Connect -> note(drive.connect(token) ?: "Connected. Your pets are backed up and in sync.")
            DriveStep.BackUp -> note(drive.backUp(token, automatic = false) ?: "Backed up to Drive.")
            DriveStep.SyncOn -> note(drive.turnSyncOn(token) ?: "Sync is on. Connect your other phones too.")
            // Settings shows a problem with sync by itself.
            DriveStep.SyncNow -> note(if (drive.syncNow(token) == null) "Synced." else null)
            DriveStep.Restore -> {
                this.token = token
                val found = drive.list(token).getOrElse { throw BackupProblem(it.message ?: DRIVE_FAILED) }
                if (found.isEmpty()) note("There are no Purr Pet backups in this Drive yet.") else now.update { it.copy(backups = found) }
            }
        }
    }

    /** Downloads the backup you picked, then waits for [restore]. */
    fun pick(context: Context, file: DriveFile) = run(BackupPlace.Drive, "Downloading…", "That backup couldn't be read. Try another one.") {
        val media = emptyFolder(context)
        val backup = pets(context).read(token ?: throw BackupProblem(DRIVE_FAILED), file, media)
        now.update { it.copy(waiting = Waiting(backup, media = media)) }
    }

    fun syncOff(context: Context) = run(BackupPlace.Drive, "Turning off sync…", DRIVE_FAILED) { pets(context).drive.turnSyncOff() }

    fun weekly(context: Context, on: Boolean) {
        scope.launch { pets(context).drive.setWeekly(on) }
    }

    fun disconnect(context: Context) = run(BackupPlace.Drive, "Disconnecting…", DRIVE_FAILED) {
        pets(context).drive.disconnect()
        note("Disconnected on this phone. Your backups stay in your Drive.")
    }

    private const val DRIVE_FAILED = "Google Drive didn't answer as expected. Try again."

    private fun note(text: String?) = now.update { it.copy(note = text) }

    private fun run(place: BackupPlace, doing: String, failed: String, work: suspend () -> Unit) {
        // One thing at a time. Whichever comes second is left out.
        val before = now.value
        if (before.busy != null || !now.compareAndSet(before, BackupStatus(place, busy = doing))) return
        scope.launch {
            try {
                work()
            } catch (e: BackupProblem) {
                note(e.message)
            } catch (e: Exception) {
                note(failed)
            } finally {
                now.update { it.copy(busy = null) }
            }
        }
    }
}
