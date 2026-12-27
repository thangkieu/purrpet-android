package com.thangkieu.purrpet.data

import com.thangkieu.purrpet.core.AppState
import com.thangkieu.purrpet.core.Backup
import com.thangkieu.purrpet.core.SyncState
import com.thangkieu.purrpet.core.mergedWith
import com.thangkieu.purrpet.core.prepared
import com.thangkieu.purrpet.core.restored
import com.thangkieu.purrpet.core.syncState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import uk.purrspective.drive.BackupNote
import uk.purrspective.drive.BackupSource
import uk.purrspective.drive.DriveAccess
import uk.purrspective.drive.DriveApp
import uk.purrspective.drive.DriveFile
import uk.purrspective.drive.DriveStore
import uk.purrspective.drive.Fetched
import uk.purrspective.drive.PurrDrive
import uk.purrspective.drive.SyncRead
import uk.purrspective.drive.SyncSchedule
import uk.purrspective.drive.SyncSource
import java.io.File
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * Purr Pet's side of the Drive library that the Purr apps share: what goes in a backup, what the phones tell each other,
 * and how both come back in. Apart from Android, so several pretend phones can be tested together. The pets on the phone
 * stay the real ones, so all of it works offline too.
 */
class PetDrive(
    private val pets: Kept<AppState>,
    private val store: DriveStore,
    access: DriveAccess,
    private val goBack: GoBack,
    private val covers: CoverKeeper,
    /** Where the library keeps this phone's own name in Drive. Android's backup must leave it out. */
    memory: File,
    /** For a backup on its way to or from Drive. */
    private val temp: File,
    deviceName: () -> String,
    schedule: SyncSchedule? = null,
    earlierDevice: () -> String? = { null },
    /** After another phone or a backup changed the pets. */
    private val onNews: suspend () -> Unit = {},
    private val clock: () -> Long = System::currentTimeMillis,
    open: (URL) -> HttpURLConnection = { it.openConnection() as HttpURLConnection },
) : BackupSource, SyncSource<SyncState> {
    val drive = PurrDrive(
        APP, access, store, memory, temp, deviceName, backups = this, sync = this, schedule = schedule,
        // You look after the pets on the widget and seldom open the app.
        weeklyWhileClosed = true, earlierDevice = earlierDevice, clock = clock, open = open,
    )

    // Backup

    override suspend fun isEmpty() = !Backup.of(pets.get(), 0).hasPets

    override suspend fun write(file: File, automatic: Boolean): BackupNote {
        val state = pets.update { it.prepared(clock()) }
        val now = clock()
        file.outputStream().use { write(state, now, it) }
        // "kind" and the counts are what the test builds before this library put on theirs.
        val labels = mapOf("kind" to "backup", "pets" to "${state.pets.size}", "gifts" to "${Backup.of(state, now).giftCount}")
        return BackupNote(now, ZipBackup.fileName(now), labels = labels)
    }

    /** Writes a whole backup, with the covers. */
    suspend fun write(state: AppState, now: Long, to: OutputStream) {
        val saved = covers.saved()
        ZipBackup.write(state, now, to, saved, saved.covers.flatMap { covers.filesOf(it.id) })
    }

    /** Gets a backup from Drive. The files of its covers go in the folder [media]. A problem is thrown as a [BackupProblem]. */
    suspend fun read(token: String, file: DriveFile, media: File? = null): Backup = withContext(Dispatchers.IO) {
        temp.mkdirs()
        val zip = File.createTempFile("restore", ".zip", temp)
        try {
            when (val got = drive.fetch(token, file.id, zip)) {
                Fetched.Ready -> zip.inputStream().use { ZipBackup.read(it, media) }
                // Purr Pet never locks its backups.
                Fetched.Locked -> throw BackupProblem("That backup is locked, so Purr Pet can't read it.")
                is Fetched.Problem -> throw BackupProblem(got.message)
            }
        } finally {
            zip.delete()
        }
    }

    // Restore

    /** Puts a backup in place of everything, with the covers' files from [media], and keeps what was there to go back to. */
    suspend fun restore(backup: Backup, media: File? = null) = withContext(Dispatchers.IO) {
        // First what can go wrong, such as a full phone, while everything is still as it was.
        if (media != null) backup.homeCovers?.covers?.forEach { covers.bringIn(it.id, media) }
        goBack.add(Backup.of(pets.get(), clock(), covers.saved()))
        put(backup)
    }

    /** Puts back what was there before the last restore. That copy is then used up, so doing it again goes back one more. */
    suspend fun goBack(copy: File) = withContext(Dispatchers.IO) {
        put(goBack.read(copy) ?: throw BackupProblem("The copy from before the restore couldn't be read."))
        copy.delete()
        Unit
    }

    private suspend fun put(backup: Backup) {
        // Not in the middle of a sync, and not with sync turned on or off halfway.
        drive.betweenSyncs {
            val syncing = store.read().syncOn
            pets.update { it.restored(backup, clock(), syncing) }
        }
        backup.homeCovers?.let { covers.show(it) }
        onNews()
        drive.changed()
    }

    // Sync

    override suspend fun write(): String = SyncFormat.write(pets.update { it.prepared(clock()) }.syncState())

    override fun read(text: String): SyncRead<SyncState> = SyncFormat.read(text)

    override suspend fun mergeIn(others: List<SyncState>) {
        val before = pets.get().syncState()
        if (pets.update { it.prepared(clock()).mergedWith(others) }.syncState() != before) onNews()
    }

    companion object {
        /** People's files in Drive are found by these, so never change them. */
        val APP = DriveApp("Purr Pet", "purrpet", isBackup = ZipBackup::isBackup, syncKind = "purrpet-sync")
    }
}
