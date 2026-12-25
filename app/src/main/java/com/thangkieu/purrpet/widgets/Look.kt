package com.thangkieu.purrpet.widgets

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.glance.unit.ColorProvider
import com.thangkieu.purrpet.core.Backdrop
import com.thangkieu.purrpet.core.ThemeMode
import androidx.glance.color.ColorProvider as DayNight

/** How much of the card stays when a widget is set to See-through. */
private const val SEE_THROUGH_ALPHA = 0.72f

/** Frosted: almost solid, a touch lighter in dark mode, like frosted glass. Android can't blur behind a widget. */
private const val FROSTED_ALPHA = 0.88f

private val CARD = Color(0xFFFFFFFF)
private val CARD_DARK = Color(0xFF181F23)
private val FROSTED_DARK = Color(0xFF232E34)

/** The card colour for a background choice. */
private fun cardColor(dark: Boolean, backdrop: Backdrop): Color = when (backdrop) {
    Backdrop.Solid -> if (dark) CARD_DARK else CARD
    Backdrop.Frosted -> (if (dark) FROSTED_DARK else CARD).copy(alpha = FROSTED_ALPHA)
    Backdrop.SeeThrough -> (if (dark) CARD_DARK else CARD).copy(alpha = SEE_THROUGH_ALPHA)
}

/**
 * Widget colours for one theme choice. System follows the phone; Light and Dark stay put.
 * See-through lets the wallpaper show through the card.
 */
class Palette(private val mode: ThemeMode, private val backdrop: Backdrop = Backdrop.Solid) {
    /** A colour, light and dark, that follows this widget's look. */
    fun pair(light: Color, dark: Color): ColorProvider = when (mode) {
        ThemeMode.System -> DayNight(day = light, night = dark)
        ThemeMode.Light -> ColorProvider(light)
        ThemeMode.Dark -> ColorProvider(dark)
    }

    /** The version of a [drawing] that goes with this widget's look. */
    internal fun picture(drawing: Drawing): Int = when (mode) {
        ThemeMode.System -> drawing.phone
        ThemeMode.Light -> drawing.light
        ThemeMode.Dark -> drawing.dark
    }

    val background = pair(cardColor(false, backdrop), cardColor(true, backdrop))
    /** Whether the wallpaper stays hidden, so the widget can draw a room of its own. */
    val solid = backdrop == Backdrop.Solid
}

val LocalPalette = staticCompositionLocalOf { Palette(ThemeMode.System) }
