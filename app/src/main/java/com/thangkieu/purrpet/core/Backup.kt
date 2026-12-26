package com.thangkieu.purrpet.core

import kotlinx.serialization.Serializable

/**
 * What a backup file holds: your pets with their galleries, the shared shelf of older gifts and the theme. Which widget shows which pet is left out,
 * because a new phone numbers its widgets afresh.
 *
 * Purr Widgets, where the pets used to live, writes the same fields in its own backup file among others, so never
 * rename these: they are how a pet moves here.
 */
@Serializable
data class Backup(
    val version: Int = VERSION,
    /** When it was made, in milliseconds since 1970. */
    val madeAt: Long,
    val themeMode: ThemeMode = ThemeMode.System,
    val pets: Map<PetId, Pet> = emptyMap(),
    val gifts: Map<Gift, Int> = emptyMap(),
    val treatYear: Map<Gift, Int> = emptyMap(),
    /** When each gift on the shared shelf last changed, for sync. The pets have their own. */
    val shelf: Map<String, Mark> = emptyMap(),
    /** The covers at the top of the app. Null in a backup from before there were any, which then leaves yours alone. */
    val homeCovers: SavedCovers? = null,
) {
    val hasPets: Boolean get() = pets.isNotEmpty() || gifts.isNotEmpty()
    val isEmpty: Boolean get() = !hasPets && homeCovers?.covers.isNullOrEmpty()

    /** Every gift in it, also those on the shared shelf. */
    val giftCount: Int get() = gifts.values.sum() + pets.values.sumOf { it.gifts.values.sum() }

    /** Puts the backup's pets, shared shelf and theme in place of those in [now]. The widgets on this phone stay. */
    fun over(now: AppState): AppState = now.copy(themeMode = themeMode, pets = pets, gifts = gifts, treatYear = treatYear)

    companion object {
        /**
         * Raise this when an older version of Purr Pet could no longer restore the backup correctly.
         * 2: each pet has a gallery of its own, which version 1 would lose.
         * 3: there can be several pets of a kind.
         */
        const val VERSION = 3

        fun of(s: AppState, now: Long, covers: SavedCovers? = null) =
            Backup(madeAt = now, themeMode = s.themeMode, pets = s.pets, gifts = s.gifts, treatYear = s.treatYear, shelf = s.shelf, homeCovers = covers)
    }
}

/** Your covers and how they look. Their pictures and videos are files beside this one, named by [SavedCover.id]. */
@Serializable
data class SavedCovers(
    val covers: List<SavedCover> = emptyList(),
    val showing: String? = null,
    val change: String? = null,
    val dim: Float = 0f,
    val blur: Float = 0f,
    val matchColours: Boolean = true,
    val tap: String? = null,
)

/** One cover, with which part of it shows and how far it's zoomed in. */
@Serializable
data class SavedCover(val id: String, val x: Float = 0f, val y: Float = 0f, val zoom: Float = 1f)
