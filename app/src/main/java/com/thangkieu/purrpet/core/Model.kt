package com.thangkieu.purrpet.core

import kotlinx.serialization.Serializable

/** Everything Purr Pet keeps. */
@Serializable
data class AppState(
    /** Light, Dark, or follow the phone (System). Applies to the app and the widgets. */
    val themeMode: ThemeMode = ThemeMode.System,
    /** Your pets, one of each kind at most. They live here, not in a widget, so removing a widget keeps them. */
    val pets: Map<Species, Pet> = emptyMap(),
    /** The album: how many of each gift you've picked up from your pets. */
    val gifts: Map<Gift, Int> = emptyMap(),
    /** The last year you picked up each holiday treat. It comes once a year. */
    val treatYear: Map<Gift, Int> = emptyMap(),
    /** Which pet each widget shows, by widget id. */
    val widgetPet: Map<Int, Species> = emptyMap(),
    /** How each widget looks, by widget id, set on the widget's setup screen. */
    val widgetStyle: Map<Int, WidgetStyle> = emptyMap(),
) {
    fun styleFor(widgetId: Int): WidgetStyle = widgetStyle[widgetId] ?: WidgetStyle()

    /** Light, Dark or the phone's setting for one widget; the app's theme until you pick one for it. */
    fun lookFor(widgetId: Int): ThemeMode = styleFor(widgetId).look ?: themeMode
    fun backdropFor(widgetId: Int): Backdrop = styleFor(widgetId).backdrop

    fun petFor(widgetId: Int): Pet? = widgetPet[widgetId]?.let { pets[it] }
    fun withPet(species: Species, change: (Pet) -> Pet): AppState =
        pets[species]?.let { copy(pets = pets + (species to change(it))) } ?: this

    /** Forgets what was kept for widgets you removed from the home screen. The pets stay. */
    fun withoutWidgets(ids: Collection<Int>): AppState =
        copy(widgetPet = widgetPet - ids.toSet(), widgetStyle = widgetStyle - ids.toSet())
}

/** One widget's own look. A null [look] follows the app's theme. */
@Serializable
data class WidgetStyle(
    val look: ThemeMode? = null,
    /** The card lets the wallpaper show through a little. */
    val seeThrough: Boolean = false,
    /** The card is almost solid, like frosted glass. Ignored when seeThrough is on. */
    val frosted: Boolean = false,
    /** The room is decorated around holidays. */
    val festive: Boolean = true,
)

/** A widget card's background: solid, frosted (almost solid) or see-through. */
enum class Backdrop { Solid, Frosted, SeeThrough }

val WidgetStyle.backdrop: Backdrop
    get() = when {
        seeThrough -> Backdrop.SeeThrough
        frosted -> Backdrop.Frosted
        else -> Backdrop.Solid
    }

fun WidgetStyle.withBackdrop(b: Backdrop) = copy(seeThrough = b == Backdrop.SeeThrough, frosted = b == Backdrop.Frosted)

@Serializable
enum class ThemeMode(val label: String) {
    System("System"),
    Light("Light"),
    Dark("Dark");

    fun isDark(systemDark: Boolean): Boolean = when (this) {
        System -> systemDark
        Light -> false
        Dark -> true
    }
}
