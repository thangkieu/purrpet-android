package com.thangkieu.purrpet.data

import android.app.PendingIntent
import com.thangkieu.purrpet.core.AppState
import com.thangkieu.purrpet.core.Backup
import com.thangkieu.purrpet.core.SyncIds
import com.thangkieu.purrpet.core.mergedWith
import com.thangkieu.purrpet.core.prepared
import com.thangkieu.purrpet.core.restored
import com.thangkieu.purrpet.core.syncState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.io.File
import java.io.OutputStream
import java.security.MessageDigest

/** What this phone remembers about Drive. */
@Serializable
data class DriveState(
    /** This phone's own name in Drive, on its sync file and its backups. */
    val device: String = "",
    val connected: Boolean = false,
    val email: String? = null,
    val sync: Boolean = false,
    val syncedAt: Long = 0,
    /** Why the last sync didn't go through, to show in Settings. */
    val syncProblem: String? = null,
    val weekly: Boolean = true,
    val backedUpAt: Long = 0,
    /** How many backups from this phone are in Drive. */
    val copies: Int = 0,
    /** Weekly backups that failed in a row. */
    val fails: Int = 0,
    /** The other phones' files this one has read, by id, with what was in them. */
    val seen: Map<String, String> = emptyMap(),
)

/** What came back when Purr Pet asked Google for Drive access. */
sealed interface DriveAuth {
    data class Token(val token: String) : DriveAuth
    /** Google needs to show its permission screen first. */
    data class NeedsYou(val ask: PendingIntent) : DriveAuth
    data class Failed(val message: String) : DriveAuth
}

/** Getting and dropping the token Google gives this phone. */
interface Access {
    /** Comes back without showing anything once you've said yes. [email] is the connected account, or with [pick] you choose one. */
    suspend fun authorize(email: String?, pick: Boolean): DriveAuth
    /** Drops a token Google no longer accepts. */
    suspend fun forget(token: String)
}

/**
 * Backup, restore and sync, apart from Android so several pretend phones can be tested together. Each phone writes only
 * its own sync file and reads the others', so two phones never write over each other. The pets on the phone stay the
 * real ones, so all of it works offline too.
 *
 * What returns a String gives null when it went through, otherwise what to tell you.
 */
class DriveEngine(
    private val pets: Kept<AppState>,
    private val own: Kept<DriveState>,
    private val access: Access,
    private val goBack: GoBack,
    private val covers: CoverKeeper,
    /** For a backup on its way to or from Drive. */
    private val temp: File,
    private val deviceName: () -> String,
    private val clock: () -> Long = System::currentTimeMillis,
    private val api: (String) -> DriveApi = { DriveApi(it) },
) {
    private val oneSyncAtATime = Mutex()

    suspend fun authorize(pick: Boolean): DriveAuth = access.authorize(own.get().email, pick)

    /** Finishes connecting: remembers the account, saves a first backup, then turns sync on. */
    suspend fun connect(token: String): String? {
        withDrive(token) { drive ->
            drive.folder()
            val email = drive.email()
            own.update { it.copy(connected = true, email = email, fails = 0) }
            null
        }?.let { return it }
        return syncOn(token)
    }

    /** Lets go of Drive on this phone. What's in Drive stays, and so does Google's permission, which your other phones use too. */
    suspend fun disconnect() {
        oneSyncAtATime.withLock { own.update { DriveState(device = it.device) } }
    }

    /**
     * Saves a backup first, so there's a way back if two phones' pets shouldn't have been joined. Then every file is
     * read again: while sync was off you may have restored an old backup that lacks what this phone read before.
     */
    suspend fun syncOn(token: String): String? {
        if (hasPets()) backUp(token)?.let { return it }
        oneSyncAtATime.withLock { own.update { it.copy(sync = true, seen = emptyMap()) } }
        return sync(token)
    }

    suspend fun syncOff() {
        oneSyncAtATime.withLock { own.update { it.copy(sync = false, syncProblem = null) } }
    }

    /** Syncs once, if sync is on. */
    suspend fun sync(token: String? = null): String? = oneSyncAtATime.withLock {
        if (!own.get().sync) return null
        val problem = withDrive(token, ::syncWith)
        own.update { it.copy(syncedAt = if (problem == null) clock() else it.syncedAt, syncProblem = problem) }
        problem
    }

    private suspend fun syncWith(drive: DriveApi): String? {
        val me = me()
        val files = drive.syncFiles()
        val seen = mutableMapOf<String, String>()
        var problem: String? = null
        val news = files.filter { it.device != me.device }.mapNotNull { f ->
            if (f.md5 != null && me.seen[f.id] == f.md5) {
                seen[f.id] = f.md5
                return@mapNotNull null
            }
            // One that can't be read doesn't hold up the others, and isn't remembered, so every sync tries it again.
            when (val read = SyncFormat.read(drive.read(f.id).decodeToString())) {
                is SyncFormat.Read.Good -> read.state.also { if (f.md5 != null) seen[f.id] = f.md5 }
                SyncFormat.Read.Newer -> null.also { problem = NEWER }
                SyncFormat.Read.Damaged -> null.also { problem = damaged(f.name) }
            }
        }
        val state = pets.update { it.prepared(clock()).mergedWith(news) }
        val text = SyncFormat.write(state.syncState())
        val mine = files.firstOrNull { it.device == me.device }
        // Also when the file isn't what this phone sent, so a damaged one is put right.
        if (mine == null || mine.md5 != md5(text)) drive.saveSyncFile(mine?.id, me.device, text)
        own.update { it.copy(seen = seen) }
        return problem
    }

    /** Saves a backup to Drive now. */
    suspend fun backUp(token: String): String? = withDrive(token) { drive ->
        val state = pets.update { it.prepared(clock()) }
        val now = clock()
        val gifts = Backup.of(state, now).giftCount
        val copies = withFile { zip ->
            zip.outputStream().use { write(state, now, it) }
            drive.upload(ZipBackup.fileName(now), zip, state.pets.size, gifts, me().device, deviceName())
        }
        own.update { it.copy(backedUpAt = now, copies = copies, fails = 0) }
        null
    }

    /** Writes a whole backup, with the covers. */
    suspend fun write(state: AppState, now: Long, to: OutputStream) {
        val saved = covers.saved()
        ZipBackup.write(state, now, to, saved, saved.covers.flatMap { covers.filesOf(it.id) })
    }

    /** Saves the weekly backup if a week has passed. It never shows Google's screen, and never saves an app without pets. */
    suspend fun weeklyIfDue() {
        val s = own.get()
        if (!s.connected || !s.weekly || clock() - s.backedUpAt < WEEK_MS || !hasPets()) return
        val token = (authorize(pick = false) as? DriveAuth.Token)?.token
        if (token == null || backUp(token) != null) own.update { it.copy(fails = it.fails + 1) }
    }

    suspend fun setWeekly(on: Boolean) {
        own.update { it.copy(weekly = on, fails = 0) }
    }

    /** The backups in your Drive, newest first. A problem is thrown as a [BackupProblem], here and in [read]. */
    suspend fun backups(token: String): List<DriveFile> = get(token) { it.backups(me().device) }

    /** Reads a backup. The files of its covers go in the folder [media]. */
    suspend fun read(token: String, file: DriveFile, media: File? = null): Backup = withFile { zip ->
        get(token) { it.download(file.id, zip) }
        withContext(Dispatchers.IO) { zip.inputStream().use { ZipBackup.read(it, media) } }
    }

    private suspend fun <T> withFile(work: suspend (File) -> T): T {
        temp.mkdirs()
        val file = File.createTempFile("backup", ".zip", temp)
        try {
            return work(file)
        } finally {
            file.delete()
        }
    }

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
        oneSyncAtATime.withLock {
            val syncing = own.get().sync
            pets.update { it.restored(backup, clock(), syncing) }
        }
        backup.homeCovers?.let { covers.show(it) }
    }

    private suspend fun hasPets() = Backup.of(pets.get(), 0).hasPets

    private suspend fun me(): DriveState = own.update { if (it.device.isEmpty()) it.copy(device = SyncIds.new()) else it }

    private suspend fun <T : Any> get(token: String, work: suspend (DriveApi) -> T): T {
        var got: T? = null
        val problem = withDrive(token) { got = work(it); null }
        return got ?: throw BackupProblem(problem ?: "Google Drive gave no answer. Try again.")
    }

    /** Does [work] with a token. Google can hand out one that has just run out; then it gets another and tries once more. */
    private suspend fun withDrive(token: String?, work: suspend (DriveApi) -> String?): String? = withContext(Dispatchers.IO) {
        try {
            val first = token ?: when (val a = authorize(pick = false)) {
                is DriveAuth.Token -> a.token
                is DriveAuth.NeedsYou -> return@withContext "Google wants you to say yes again. Tap Sync now."
                is DriveAuth.Failed -> return@withContext a.message
            }
            try {
                work(api(first))
            } catch (e: DriveError) {
                if (e.code != 401) throw e
                access.forget(first)
                work(api((authorize(pick = false) as? DriveAuth.Token ?: throw e).token))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            problem(e)
        }
    }

    private fun problem(e: Exception): String = when {
        e is DriveError && (e.code == 401 || e.code == 403) -> "Google Drive turned Purr Pet away (code ${e.code}). Try Disconnect, then connect again."
        e is DriveError -> "Google Drive had a problem (code ${e.code}). Try again in a bit."
        else -> "Purr Pet couldn't reach Google Drive. Check your connection and try again."
    }

    private fun md5(s: String) = MessageDigest.getInstance("MD5").digest(s.encodeToByteArray()).joinToString("") { "%02x".format(it) }

    companion object {
        internal const val WEEK_MS = 7L * 24 * 60 * 60 * 1000
        internal const val NEWER = "One of your phones has a newer Purr Pet. Update Purr Pet on this phone to get its changes."

        private fun damaged(name: String) = "Purr Pet couldn't read $name in your Drive. Open Purr Pet on your other phones to send it again. " +
            "If it's from a phone you no longer use, delete that file."
    }
}
