package com.thangkieu.purrpet.data

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.Settings
import com.thangkieu.purrpet.core.Backup
import com.thangkieu.purrpet.core.syncState
import com.thangkieu.purrpet.widgets.redrawPets
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException

/** Which part of Settings a note belongs to. */
enum class BackupPlace { Drive, File }

/** A backup that was read, waiting for your yes. [copy] is set when it's the copy from before a restore. */
data class Waiting(val backup: Backup, val copy: File? = null)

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

    @Volatile private var made: DriveEngine? = null
    private var after: DriveStep? = null
    private var token: String? = null

    private fun goBack(context: Context) = GoBack(File(context.filesDir, "go-back"))

    fun engine(context: Context): DriveEngine = made ?: synchronized(this) {
        val app = context.applicationContext
        made ?: DriveEngine(Store.raw(app), DriveStore.kept(app), DriveAccess(app), goBack(app), deviceName = {
            Settings.Global.getString(app.contentResolver, Settings.Global.DEVICE_NAME)?.trim()?.ifBlank { null } ?: Build.MODEL
        }).also { made = it }
    }

    /** Syncs if sync is on, and shows what came in on the widgets. */
    suspend fun sync(context: Context, token: String? = null): String? = redrawing(context) { engine(context).sync(token) }

    private suspend fun <T> redrawing(context: Context, work: suspend () -> T): T {
        val before = Store.get(context).syncState()
        return work().also { if (Store.get(context).syncState() != before) redrawPets(context) }
    }

    // One backup file.

    fun export(context: Context, to: Uri) = run(BackupPlace.File, "Exporting…", "The backup file couldn't be saved. Try another place.") {
        val app = context.applicationContext
        try {
            val out = app.contentResolver.openOutputStream(to, "wt") ?: throw IOException("No file")
            out.use { ZipBackup.write(Store.get(app), System.currentTimeMillis(), it) }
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
        val backup = input.use { ZipBackup.read(it) }
        now.update { it.copy(waiting = Waiting(backup)) }
    }

    // Restoring, from wherever the backup came.

    fun hasGoBack(context: Context): Boolean = goBack(context).newest() != null

    /** Reads what was there before the last restore, then waits for [restore]. */
    fun openGoBack(context: Context) = run(BackupPlace.File, "Reading…", "The copy from before the restore couldn't be read.") {
        val copies = goBack(context)
        val file = copies.newest() ?: throw BackupProblem("There's nothing to go back to.")
        val backup = copies.read(file) ?: throw IOException("Unreadable")
        now.update { it.copy(waiting = Waiting(backup, file)) }
    }

    fun cancel() = now.update { it.copy(waiting = null, backups = null) }

    /** Yes to the backup that's waiting. */
    fun restore(context: Context) {
        val waiting = now.value.waiting ?: return
        run(now.value.place, "Restoring…", "The backup couldn't be restored. Your pets are as they were.") {
            val engine = engine(context)
            redrawing(context) { if (waiting.copy != null) engine.goBack(waiting.copy) else engine.restore(waiting.backup) }
            if (DriveStore.get(context).sync) DriveWorker.soon(context)
            note(RESTORED)
        }
    }

    // Google Drive.

    /** Gets a token first, showing Google's screen when it has to, then does [step]. */
    fun drive(context: Context, step: DriveStep) = run(BackupPlace.Drive, step.doing, DRIVE_FAILED) {
        when (val a = engine(context).authorize(pick = step == DriveStep.Connect)) {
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
            when (val a = DriveAccess(context.applicationContext).answer(data)) {
                is DriveAuth.Token -> go(context, step, a.token)
                is DriveAuth.Failed -> note(a.message)
                is DriveAuth.NeedsYou -> note(DRIVE_FAILED)
            }
        }
    }

    private suspend fun go(context: Context, step: DriveStep, token: String) {
        val engine = engine(context)
        when (step) {
            DriveStep.Connect -> {
                val problem = redrawing(context) { engine.connect(token) }
                if (DriveStore.get(context).connected) DriveWorker.keepGoing(context)
                note(problem ?: "Connected. Your pets are backed up and in sync.")
            }
            DriveStep.BackUp -> note(engine.backUp(token) ?: "Backed up to Drive.")
            DriveStep.SyncOn -> note(redrawing(context) { engine.syncOn(token) } ?: "Sync is on. Connect your other phones too.")
            // Settings shows a problem with sync by itself.
            DriveStep.SyncNow -> note(if (sync(context, token) == null) "Synced." else null)
            DriveStep.Restore -> {
                this.token = token
                val found = engine.backups(token)
                if (found.isEmpty()) note("There are no Purr Pet backups in this Drive yet.") else now.update { it.copy(backups = found) }
            }
        }
    }

    /** Downloads the backup you picked, then waits for [restore]. */
    fun pick(context: Context, file: DriveFile) = run(BackupPlace.Drive, "Downloading…", "That backup couldn't be read. Try another one.") {
        val backup = engine(context).read(token ?: throw BackupProblem(DRIVE_FAILED), file)
        now.update { it.copy(waiting = Waiting(backup)) }
    }

    fun syncOff(context: Context) = run(BackupPlace.Drive, "Turning off sync…", DRIVE_FAILED) { engine(context).syncOff() }

    fun weekly(context: Context, on: Boolean) {
        scope.launch { engine(context).setWeekly(on) }
    }

    fun disconnect(context: Context) = run(BackupPlace.Drive, "Disconnecting…", DRIVE_FAILED) {
        DriveWorker.stop(context)
        engine(context).disconnect()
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
