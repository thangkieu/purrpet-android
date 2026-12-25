package com.thangkieu.purrpet.core

/**
 * A date in the lunar calendar. [year] uses the Gregorian number of the year it mostly overlaps
 * (lunar 2026 = Bính Ngọ). [month] is 1 to 12; a leap month repeats the number of the month before it.
 */
data class LunarDate(val year: Int, val month: Int, val day: Int, val leap: Boolean)
