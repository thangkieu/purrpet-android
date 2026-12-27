package com.thangkieu.purrpet.data

import com.thangkieu.purrpet.core.Backup
import uk.purrspective.drive.SafetyCopies
import java.io.File

/** What you had before each of your last restores. Going back takes the newest. */
class GoBack(folder: File) {
    private val copies = SafetyCopies(folder)

    /** The covers that one of the copies needs, so their files stay. */
    fun covers(): Set<String> = copies.all().mapNotNull { read(it)?.homeCovers }.flatMap { it.covers }.map { it.id }.toSet()

    fun newest(): File? = copies.newest()

    fun read(file: File): Backup? = runCatching { ZipBackup.parse(file.readText()) }.getOrNull()

    fun add(backup: Backup) {
        copies.add(ZipBackup.text(backup), backup.madeAt)
    }
}
