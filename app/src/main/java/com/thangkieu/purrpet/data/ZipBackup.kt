package com.thangkieu.purrpet.data

import com.thangkieu.purrpet.core.AppState
import com.thangkieu.purrpet.core.Backup
import com.thangkieu.purrpet.core.SavedCovers
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.zip.Deflater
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
    private const val COVERS = "covers/"
    private const val MAX = 10 * 1024 * 1024
    /** A cover video is at most 30 seconds at 4 Mbps, about 15 MB. */
    private const val MAX_COVER = 100L * 1024 * 1024
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    /** "purrpet-backup-2026-12-26-0912.zip" */
    fun fileName(at: Long): String =
        BACKUP + LocalDateTime.ofInstant(Instant.ofEpochMilli(at), ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmm")) + ".zip"

    fun isBackup(name: String) = name.startsWith(BACKUP) && name.endsWith(".zip")

    /** Writes the pets, then the covers' [files], which is what an older version leaves unread. */
    fun write(state: AppState, now: Long, to: OutputStream, covers: SavedCovers? = null, files: List<File> = emptyList()) {
        ZipOutputStream(to.buffered()).use { zip ->
            zip.putNextEntry(ZipEntry(OWN))
            zip.write(text(Backup.of(state, now, covers)).encodeToByteArray())
            zip.closeEntry()
            // Photos and videos don't get any smaller, so it doesn't try.
            zip.setLevel(Deflater.NO_COMPRESSION)
            files.forEach { file ->
                zip.putNextEntry(ZipEntry(COVERS + file.name))
                file.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
    }

    /**
     * Reads a backup file from Purr Pet or from Purr Widgets. The files of its covers go in the folder [covers], and any
     * other file in the zip is ignored.
     */
    fun read(from: InputStream, covers: File? = null): Backup {
        var backup: Backup? = null
        ZipInputStream(from.buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (backup == null && (entry.name == OWN || entry.name == PURR_WIDGETS)) {
                    backup = parse(text(zip), if (entry.name == OWN) "Purr Pet" else "Purr Widgets")
                    // Bringing in nothing would only wipe the pets you have now.
                    if (backup.isEmpty) throw BackupProblem("There are no pets in this backup file.")
                } else if (backup != null && covers != null && entry.name.startsWith(COVERS)) {
                    // Only the files of covers it lists, so a strange zip can't put anything anywhere else.
                    val name = entry.name.removePrefix(COVERS)
                    if (backup.homeCovers?.covers.orEmpty().any { name in CoverKeeper.namesOf(it.id) }) save(zip, File(covers, name))
                }
            }
        }
        return backup ?: throw BackupProblem("This isn't a backup file from Purr Pet or Purr Widgets.")
    }

    private fun save(from: InputStream, to: File) {
        to.parentFile?.mkdirs()
        to.outputStream().use { out ->
            val buffer = ByteArray(64 * 1024)
            var size = 0L
            while (true) {
                val n = from.read(buffer)
                if (n < 0) return
                size += n
                if (size > MAX_COVER) throw BackupProblem("This backup file has something too big in it.")
                out.write(buffer, 0, n)
            }
        }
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
