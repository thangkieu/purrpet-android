package com.thangkieu.purrpet.data

import com.thangkieu.purrpet.core.SavedCovers
import java.io.File

/** What backups need from the covers on this phone. */
interface CoverKeeper {
    /** Your covers and their settings. Covers whose picture has gone are left out. */
    suspend fun saved(): SavedCovers

    /** The picture of a cover, and its video if it has one. */
    fun filesOf(id: String): List<File>

    /** Takes over a cover's files from the folder [from]. */
    fun bringIn(id: String, from: File)

    /** Shows [covers] in place of those there are now, as far as their pictures are on this phone. */
    suspend fun show(covers: SavedCovers)

    companion object {
        private val ID = Regex("[A-Za-z0-9_-]{1,64}")

        /** What a cover's files are called, in a backup and on the phone. None for an id that isn't one. */
        fun namesOf(id: String): List<String> = if (ID.matches(id)) listOf("$id.jpg", "$id.cover.mp4") else emptyList()
    }
}
