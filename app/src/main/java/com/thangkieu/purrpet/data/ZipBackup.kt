package com.thangkieu.purrpet.data

import com.thangkieu.purrpet.core.AppState
import com.thangkieu.purrpet.core.Backup
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** A problem to show as it is. */
class BackupProblem(message: String) : IOException(message)

/** A backup as a zip file. Apart from Android so it can be tested. */
object ZipBackup {
    private const val BACKUP = "purrpet-backup-"
    private const val OWN = "purrpet-backup.json"
    /** The same thing inside a backup file from Purr Widgets, where the pets lived before they had their own app. */
    private const val PURR_WIDGETS = "purrlook-backup.json"
    private const val MAX = 10 * 1024 * 1024
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    /** "purrpet-backup-2026-12-26-0912.zip" */
    fun fileName(at: Long): String =
        BACKUP + LocalDateTime.ofInstant(Instant.ofEpochMilli(at), ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmm")) + ".zip"

    fun isBackup(name: String) = name.startsWith(BACKUP) && name.endsWith(".zip")

    fun write(state: AppState, now: Long, to: OutputStream) {
        ZipOutputStream(to.buffered()).use { zip ->
            zip.putNextEntry(ZipEntry(OWN))
            zip.write(text(Backup.of(state, now)).encodeToByteArray())
            zip.closeEntry()
        }
    }

    /** Reads a backup file from Purr Pet or from Purr Widgets. Any other file in the zip is ignored. */
    fun read(from: InputStream): Backup {
        ZipInputStream(from.buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.name != OWN && entry.name != PURR_WIDGETS) continue
                val backup = parse(text(zip), if (entry.name == OWN) "Purr Pet" else "Purr Widgets")
                // Bringing in nothing would only wipe the pets you have now.
                if (backup.isEmpty) throw BackupProblem("There are no pets in this backup file.")
                return backup
            }
        }
        throw BackupProblem("This isn't a backup file from Purr Pet or Purr Widgets.")
    }

    fun text(backup: Backup): String = json.encodeToString(Backup.serializer(), backup)

    fun parse(text: String, app: String = "Purr Pet"): Backup {
        val backup = try {
            json.decodeFromString(Backup.serializer(), text)
        } catch (e: IllegalArgumentException) {
            // SerializationException is one of these.
            throw BackupProblem("This version of Purr Pet can't read the backup. Update Purr Pet and try again.")
        }
        if (backup.version > Backup.VERSION) throw BackupProblem("The backup was made by a newer version of $app. Update Purr Pet and try again.")
        return backup
    }

    private fun text(from: InputStream): String {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val n = from.read(buffer)
            if (n < 0) return out.toByteArray().decodeToString()
            out.write(buffer, 0, n)
            if (out.size() > MAX) throw BackupProblem("This backup file has something too big in it.")
        }
    }
}
