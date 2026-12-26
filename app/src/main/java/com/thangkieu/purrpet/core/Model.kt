package com.thangkieu.purrpet.core

import kotlinx.serialization.Serializable

/** Everything Purr Pet keeps. */
@Serializable
data class AppState(
    /** Light, Dark, or follow the phone (System). Applies to the app and the widgets. */
    val themeMode: ThemeMode = ThemeMode.System,
    /** Your pets, in the order you got them. They live here, not in a widget, so removing a widget keeps them. */
    val pets: Map<PetId, Pet> = emptyMap(),
    /**
     * The shared shelf: gifts from when all pets had one album. Nobody knows which pet gave them. New ones go in the
     * pet's own gallery, [Pet.gifts].
     */
    val gifts: Map<Gift, Int> = emptyMap(),
    /** The last year you picked up each holiday treat while the album was shared. */
    val treatYear: Map<Gift, Int> = emptyMap(),
    /** Which pet each widget shows, by widget id. */
    val widgetPet: Map<Int, PetId> = emptyMap(),
    /** How each widget looks, by widget id, set on the widget's setup screen. */
    val widgetStyle: Map<Int, WidgetStyle> = emptyMap(),
    /** When each gift on the shared shelf last changed, for sync. */
    val shelf: Map<String, Mark> = emptyMap(),
    /** When each pet you removed was removed, by its shared id, so another phone doesn't bring it back. */
    val gone: Map<String, Long> = emptyMap(),
) {
    fun styleFor(widgetId: Int): WidgetStyle = widgetStyle[widgetId] ?: WidgetStyle()

    /** Light, Dark or the phone's setting for one widget; the app's theme until you pick one for it. */
    fun lookFor(widgetId: Int): ThemeMode = styleFor(widgetId).look ?: themeMode
    fun backdropFor(widgetId: Int): Backdrop = styleFor(widgetId).backdrop

    fun petFor(widgetId: Int): Pet? = widgetPet[widgetId]?.let { pets[it] }

    /** Changes a pet you have. The move that brings goes in its gallery. */
    fun withPet(id: PetId, change: (Pet) -> Pet): AppState =
        pets[id]?.let { copy(pets = pets + (id to change(it).let { p -> p.lastMove?.let { m -> p.copy(seen = p.seen + m) } ?: p })) } ?: this

    /** The id for one more pet of this kind. */
    fun newId(species: Species): PetId =
        generateSequence(2) { it + 1 }.map { PetId("${species.name} $it") }.let { sequenceOf(species.first) + it }.first { it !in pets }

    /** Takes in a new [species] called [name]. */
    fun withNew(species: Species, name: String, now: Long): AppState {
        val id = newId(species)
        return copy(pets = pets + (id to Pet(species, nameFor(id, species, name), savedAt = now, uid = SyncIds.new())))
    }

    /** Renames a pet you have. */
    fun renamed(id: PetId, name: String): AppState = withPet(id) { it.copy(name = nameFor(id, it.species, name)) }

    /** Without a name a pet is called what it is, with a number if another already has that name. */
    private fun nameFor(id: PetId, species: Species, name: String): String {
        val taken = (pets - id).values.map { it.name }
        return name.trim().ifBlank { (sequenceOf(species.label) + generateSequence(2) { it + 1 }.map { "${species.label} $it" }).first { it !in taken } }
    }

    /** Lets a pet go, with its gallery. Its widgets ask for another. The shared shelf stays. */
    fun without(id: PetId): AppState = copy(pets = pets - id, widgetPet = widgetPet.filterValues { it != id })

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
