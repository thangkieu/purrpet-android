package com.thangkieu.purrpet.core

import kotlinx.serialization.Serializable

/**
 * What a backup file holds: your pets, their gift album and the theme. Which widget shows which pet is left out,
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
    val pets: Map<Species, Pet> = emptyMap(),
    val gifts: Map<Gift, Int> = emptyMap(),
    val treatYear: Map<Gift, Int> = emptyMap(),
) {
    /** Puts the backup's pets, album and theme in place of those in [now]. The widgets on this phone stay. */
    fun over(now: AppState): AppState = now.copy(themeMode = themeMode, pets = pets, gifts = gifts, treatYear = treatYear)

    companion object {
        /** Raise this when an older version of Purr Pet could no longer restore the backup correctly. */
        const val VERSION = 1

        fun of(s: AppState, now: Long) = Backup(madeAt = now, themeMode = s.themeMode, pets = s.pets, gifts = s.gifts, treatYear = s.treatYear)
    }
}
