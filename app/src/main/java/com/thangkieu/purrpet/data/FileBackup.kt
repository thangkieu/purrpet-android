package com.thangkieu.purrpet.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.glance.appwidget.updateAll
import com.thangkieu.purrpet.widgets.PetClock
import com.thangkieu.purrpet.widgets.PetWidget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.IOException

/** What the backup file part of Settings shows. */
data class FileStatus(val busy: String? = null, val note: String? = null)

/** Export to and import from a zip file you pick. It runs in the background, so closing Settings doesn't stop it. */
object FileBackup {
    const val IMPORTED = "Imported. Your pets are here."

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val now = MutableStateFlow(FileStatus())
    val status: StateFlow<FileStatus> = now

    fun export(context: Context, to: Uri) = run("Exporting…", "The backup file couldn't be saved. Try another place.") {
        val app = context.applicationContext
        try {
            val out = app.contentResolver.openOutputStream(to, "wt") ?: throw IOException("No file")
            out.use { ZipBackup.write(Store.get(app), System.currentTimeMillis(), it) }
        } catch (e: Exception) {
            // Don't leave half a backup that looks like a whole one.
            runCatching { DocumentsContract.deleteDocument(app.contentResolver, to) }
            throw e
        }
        "Exported."
    }

    fun import(context: Context, from: Uri) = run("Importing…", "The backup file couldn't be read. It may be damaged.") {
        val app = context.applicationContext
        val input = app.contentResolver.openInputStream(from) ?: throw IOException("No file")
        val backup = input.use { ZipBackup.read(it) }
        Store.update(app) { backup.over(it) }
        PetClock.touch()
        runCatching { PetWidget().updateAll(app) }
        IMPORTED
    }

    private fun run(doing: String, failed: String, work: suspend () -> String) {
        if (now.value.busy != null) return
        now.value = FileStatus(busy = doing)
        scope.launch {
            val note = try {
                work()
            } catch (e: BackupProblem) {
                e.message
            } catch (e: Exception) {
                failed
            }
            now.value = FileStatus(note = note)
        }
    }
}
