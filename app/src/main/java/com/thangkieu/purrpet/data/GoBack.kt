package com.thangkieu.purrpet.data

import com.thangkieu.purrpet.core.Backup
import java.io.File
import java.io.IOException

/**
 * What you had before each of your last restores. Going back takes the newest, so restoring twice in a row still leads
 * back to where you began.
 */
class GoBack(private val folder: File) {
    private fun all(): List<Pair<Long, File>> = folder.listFiles().orEmpty()
        .mapNotNull { f -> NAME.matchEntire(f.name)?.let { it.groupValues[1].toLong() to f } }.sortedBy { it.first }

    /** The covers that one of the copies needs, so their files stay. */
    fun covers(): Set<String> = all().mapNotNull { read(it.second)?.homeCovers }.flatMap { it.covers }.map { it.id }.toSet()

    fun newest(): File? = all().lastOrNull()?.second

    fun read(file: File): Backup? = runCatching { ZipBackup.parse(file.readText()) }.getOrNull()

    fun add(backup: Backup) {
        folder.mkdirs()
        val file = File(folder, "before-restore-${maxOf(backup.madeAt, (all().lastOrNull()?.first ?: 0) + 1)}.json")
        val part = File(file.path + ".part")
        part.writeText(ZipBackup.text(backup))
        if (!part.renameTo(file)) throw IOException("Couldn't keep ${file.name}")
        all().dropLast(KEEP).forEach { it.second.delete() }
    }

    companion object {
        const val KEEP = 5
        private val NAME = Regex("before-restore-(\\d{1,18})\\.json")
    }
}
