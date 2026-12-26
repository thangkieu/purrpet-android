package com.thangkieu.purrpet.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.UUID
import kotlin.math.abs

/**
 * One thing about a pet, such as its name, one need or one gift, as it was last set and when. A blank [value] is one
 * that was taken away. Two phones that share a pet compare these one by one, so stroking it on one phone doesn't undo
 * the meal it had on the other.
 */
@Serializable
data class Mark(val at: Long, val value: String)

/** The later change wins. Set in the same millisecond, any choice will do as long as every phone makes the same one. */
private fun later(a: Mark, b: Mark): Mark = when {
    a.at != b.at -> if (a.at > b.at) a else b
    a.value.length != b.value.length -> if (a.value.length > b.value.length) a else b
    else -> if (a.value >= b.value) a else b
}

private fun <T> join(a: Map<String, T>, b: Map<String, T>, pick: (T, T) -> T): Map<String, T> =
    a + b.mapValues { (k, v) -> a[k]?.let { pick(it, v) } ?: v }

/** The names marks are saved under. Phones read each other's, so never rename one. */
private object Keys {
    const val NAME = "name"
    const val CARE_DAYS = "careDays"
    const val GOOD_DAYS = "goodDays"
    const val FED_ON = "fedOn"
    const val OTHER_ON = "playedOrCleanedOn"
    const val COUNTED_ON = "countedOn"
    const val GROWN_TO = "grownTo"
    const val LAST = "last"
    private const val NEED = "need/"
    const val GIFT = "gift/"
    const val TREAT = "treat/"
    const val SEEN = "seen/"

    fun need(what: Care) = NEED + what.name
    val needs = Care.entries.associateBy(::need)
    val shelf = Gift.entries.flatMap { listOf(GIFT + it.name, TREAT + it.name) }.toSet()
    val pet = setOf(NAME, CARE_DAYS, GOOD_DAYS, FED_ON, OTHER_ON, COUNTED_ON, GROWN_TO, LAST) + needs.keys + shelf + PetMove.entries.map { SEEN + it.name }
}

/** What the last tap did. It goes from phone to phone as one. */
@Serializable
private data class LastTap(
    val move: PetMove? = null, val at: Long = 0, val gift: Gift? = null, val strokedOn: String = "", val asked: String? = null, val hiding: Hiding? = null,
)

private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }

private fun perHour(what: Care) = when (what) {
    Care.Feed -> PetConfig.FOOD_PER_HOUR
    Care.Play -> PetConfig.FUN_PER_HOUR
    Care.Clean -> PetConfig.CLEAN_PER_HOUR
}

/** A need at [now], going down since it was marked. */
private fun Mark.levelAt(what: Care, now: Long): Double =
    (value.toDouble() - perHour(what) * (now - at).coerceAtLeast(0) / 3_600_000.0).coerceIn(PetConfig.MIN, PetConfig.MAX)

private fun counts(gifts: Map<Gift, Int>, treatYear: Map<Gift, Int>): Map<String, String> =
    gifts.filterValues { it > 0 }.entries.associate { Keys.GIFT + it.key.name to it.value.toString() } +
        treatYear.entries.associate { Keys.TREAT + it.key.name to it.value.toString() }

/** The gifts or years under [prefix], the newest last. Those marked together keep the order of [before]. */
private fun Map<String, Mark>.counted(prefix: String, before: Map<Gift, Int>): Map<Gift, Int> {
    val order = before.keys.toList()
    return Gift.entries.mapNotNull { g -> this[prefix + g.name]?.takeIf { it.value.isNotEmpty() }?.let { g to it } }
        .sortedWith(compareBy({ it.second.at }, { order.indexOf(it.first).let { i -> if (i < 0) order.size else i } }))
        .associate { (g, m) -> g to m.value.toInt() }
}

/** Everything about this pet that other phones should know. */
private fun Pet.values(): Map<String, String> {
    // A mark holds the last day it happened. That day may be before the one this pet's flags are for.
    fun lastDay(key: String, today: Boolean): String {
        val last = marks[key]?.value.orEmpty()
        return if (today) day else if (day.isEmpty() || last == day) "" else last
    }
    return mapOf(
        Keys.NAME to name,
        Keys.CARE_DAYS to careDays.toString(),
        Keys.GOOD_DAYS to goodDays.joinToString(","),
        Keys.FED_ON to lastDay(Keys.FED_ON, fedOnDay),
        Keys.OTHER_ON to lastDay(Keys.OTHER_ON, playedOrCleanedOnDay),
        Keys.COUNTED_ON to lastDay(Keys.COUNTED_ON, dayCounted),
        Keys.GROWN_TO to grownTo.name,
        Keys.LAST to json.encodeToString(LastTap.serializer(), LastTap(lastMove, lastMoveAt, lastGift, strokedOn, asked, hiding)),
    ) + Keys.needs.mapValues { level(it.value).toString() } + counts(gifts, treatYear) + seen.associate { Keys.SEEN + it.name to "1" }
}

/** Marks what changed since the last time. A need only counts as changed when a tap raised it, not when it dropped with time. */
internal fun Pet.marked(now: Long): Pet {
    val values = values()
    val changed = (values.keys + marks.keys).mapNotNull { key ->
        val value = values[key].orEmpty()
        val old = marks[key]
        val need = Keys.needs[key]
        when {
            old == null -> if (value.isEmpty()) null else key to Mark(if (need != null) savedAt else now, value)
            need != null -> if (abs(old.levelAt(need, savedAt) - level(need)) < 1e-6) null else key to Mark(maxOf(savedAt, old.at + 1), value)
            else -> if (old.value == value) null else key to Mark(maxOf(now, old.at + 1), value)
        }
    }
    return if (changed.isEmpty()) this else copy(marks = marks + changed)
}

/** Marks a pet that never was. It counts as last changed at its last tap, so the phone you used last has the say. */
private fun Pet.firstMarked(id: PetId, now: Long): Pet {
    val p = if (savedAt <= 0) copy(savedAt = now) else this
    // A millisecond apart, so other phones know which gift is the newest.
    val gifts = p.gifts.keys.reversed().withIndex().associate { (i, g) -> Keys.GIFT + g.name to i }
    return p.copy(uid = uid.ifEmpty { SyncIds.old(id, this) }, marks = p.values().filterValues { it.isNotEmpty() }.mapValues { (k, v) -> Mark(p.savedAt - (gifts[k] ?: 0), v) })
}

/** Marks all of it as set at [now], so it wins over what other phones have. [known] are marks it has to beat. */
private fun Pet.allMarkedAgain(now: Long, known: Map<String, Mark>, gone: Long?): Pet {
    val p = at(now)
    val values = p.values()
    val at = maxOf(now, (known.values + marks.values).maxOfOrNull { it.at + 1 } ?: 0, (gone ?: 0) + 1)
    val keys = p.gifts.keys.map { Keys.GIFT + it.name }
    // The last of these is the newest gift.
    return p.copy(marks = (values.keys + marks.keys + known.keys).associateWith { Mark(at + (keys.indexOf(it) + 1), values[it].orEmpty()) })
}

private fun petFrom(uid: String, from: SyncPet, here: Pet?): Pet {
    val m = from.marks
    val savedAt = Keys.needs.keys.maxOf { m.getValue(it).at }
    fun need(what: Care) = m.getValue(Keys.need(what)).levelAt(what, savedAt)
    fun text(key: String) = m[key]?.value.orEmpty()
    val day = maxOf(text(Keys.FED_ON), text(Keys.OTHER_ON), text(Keys.COUNTED_ON))
    val last = json.decodeFromString(LastTap.serializer(), m.getValue(Keys.LAST).value)
    return Pet(
        species = Species.valueOf(from.species), name = text(Keys.NAME),
        food = need(Care.Feed), fun_ = need(Care.Play), clean = need(Care.Clean), savedAt = savedAt,
        careDays = text(Keys.CARE_DAYS).toInt(), day = day,
        fedOnDay = day.isNotEmpty() && text(Keys.FED_ON) == day,
        playedOrCleanedOnDay = day.isNotEmpty() && text(Keys.OTHER_ON) == day,
        dayCounted = day.isNotEmpty() && text(Keys.COUNTED_ON) == day,
        lastMove = last.move, lastMoveAt = last.at, lastGift = last.gift, strokedOn = last.strokedOn, asked = last.asked, hiding = last.hiding,
        goodDays = text(Keys.GOOD_DAYS).split(",").filter { it.isNotEmpty() },
        gifts = m.counted(Keys.GIFT, here?.gifts.orEmpty()), treatYear = m.counted(Keys.TREAT, here?.treatYear.orEmpty()),
        seen = PetMove.entries.filter { text(Keys.SEEN + it.name).isNotEmpty() }.toSet(),
        grownTo = Stage.valueOf(text(Keys.GROWN_TO)),
        // The tester's switches stay on the phone they were set on.
        testRoom = here?.testRoom, testSurprise = here?.testSurprise ?: false,
        uid = uid, marks = m,
    )
}

/** The shared ids that tie the same pet together on different phones. Its [PetId] differs from phone to phone. */
object SyncIds {
    fun new(): String = UUID.randomUUID().toString()

    /**
     * For a pet from before sync. Phones that got it from the same backup file work out the same id, so it isn't
     * doubled. Without a name of its own there's no telling two pets apart, and then keeping both is safer.
     */
    fun old(id: PetId, pet: Pet): String {
        val name = pet.name.trim().lowercase()
        val unnamed = Regex(Regex.escape(pet.species.label.lowercase()) + "( \\d+)?").matches(name)
        return if (unnamed) new() else "pet-${id.text}-$name"
    }
}

/** A pet as every phone sees it. */
@Serializable
data class SyncPet(val species: String, val marks: Map<String, Mark>) {
    val changedAt: Long get() = marks.values.maxOf { it.at }
}

/**
 * Everything one phone knows: its pets by their shared id, the shared shelf, and when each removed pet was removed.
 * Merging is the same in any order and any number of times, so phones that have seen each other's files always agree.
 */
@Serializable
data class SyncState(
    val pets: Map<String, SyncPet> = emptyMap(),
    val shelf: Map<String, Mark> = emptyMap(),
    val gone: Map<String, Long> = emptyMap(),
) {
    /** The later change to each thing wins. Do [withoutGone] once everything is merged, not in between. */
    operator fun plus(other: SyncState) = SyncState(
        pets = join(pets, other.pets) { a, b -> a.copy(marks = join(a.marks, b.marks, ::later)) },
        shelf = join(shelf, other.shelf, ::later),
        gone = join(gone, other.gone, ::maxOf),
    )

    /** Removing a pet wins over any change made to it before. */
    fun withoutGone(): SyncState = copy(pets = pets.filter { (uid, p) -> gone[uid].let { it == null || p.changedAt > it } })

    /** Whether this has a kind of pet, gift or move in it that this version of Purr Pet doesn't know yet. */
    internal fun hasNewThings(): Boolean =
        pets.values.any { p -> Species.entries.none { it.name == p.species } || !Keys.pet.containsAll(p.marks.keys) } || !Keys.shelf.containsAll(shelf.keys)

    /** Throws when a pet lacks something or has nonsense in it. */
    internal fun check() {
        pets.forEach { (uid, p) -> require(uid.isNotBlank() && petFrom(uid, p, null).name.isNotBlank()) }
        shelf.counted(Keys.GIFT, emptyMap())
        shelf.counted(Keys.TREAT, emptyMap())
    }
}

/** Gives pets and gifts from before sync their shared ids and marks. */
fun AppState.prepared(now: Long): AppState {
    val ready = if (pets.values.all { it.uid.isNotEmpty() && it.marks.isNotEmpty() }) pets
    else pets.mapValues { (id, p) -> if (p.uid.isNotEmpty() && p.marks.isNotEmpty()) p else p.firstMarked(id, now) }
    // Nobody knows when these were picked up, so any later change wins.
    val shelf = shelf.ifEmpty { counts(gifts, treatYear).mapValues { Mark(1, it.value) } }
    return copy(pets = ready, shelf = shelf)
}

/** Marks what changed since [before], which has to be [prepared]. Every change you make goes through here. */
fun AppState.markedSince(before: AppState, now: Long): AppState {
    val after = prepared(now)
    val pets = after.pets.mapValues { it.value.marked(now) }
    val removed = before.pets.values.filter { b -> pets.values.none { it.uid == b.uid } }
    val counts = counts(gifts, treatYear)
    val shelf = after.shelf + (counts.keys + after.shelf.keys).filter { counts[it].orEmpty() != after.shelf[it]?.value.orEmpty() }
        .associateWith { Mark(maxOf(now, (after.shelf[it]?.at ?: 0) + 1), counts[it].orEmpty()) }
    return after.copy(pets = pets, shelf = shelf, gone = after.gone + removed.associate { it.uid to goneAt(it, now) })
}

private fun goneAt(pet: Pet, now: Long) = maxOf(now, pet.marks.values.maxOf { it.at })

/** Everything this phone knows, in the form it sends to your other phones. It has to be [prepared]. */
fun AppState.syncState() = SyncState(pets.values.associate { it.uid to SyncPet(it.species.name, it.marks) }, shelf, gone)

/** Takes in what your other phones know. Widgets here keep showing the pet they show, unless it was removed. */
fun AppState.mergedWith(others: List<SyncState>): AppState {
    val mine = syncState()
    val merged = others.fold(mine, SyncState::plus).withoutGone()
    if (merged == mine) return this
    val ids = pets.entries.associate { (id, p) -> p.uid to id }
    var next = this
    (ids.keys - merged.pets.keys).forEach { next = next.without(ids.getValue(it)) }
    // New ones in the same order on every phone.
    merged.pets.entries.sortedWith(compareBy({ ids[it.key] == null }, { it.key })).forEach { (uid, p) ->
        if (p == mine.pets[uid]) return@forEach
        val id = ids[uid] ?: next.newId(Species.valueOf(p.species))
        next = next.copy(pets = next.pets + (id to petFrom(uid, p, pets[id].takeIf { uid in ids })))
    }
    return next.copy(gifts = merged.shelf.counted(Keys.GIFT, gifts), treatYear = merged.shelf.counted(Keys.TREAT, treatYear), shelf = merged.shelf, gone = merged.gone)
}

/**
 * Puts a backup in place of everything. While [syncing] it counts as a change made now, so your other phones follow.
 * Otherwise the backup keeps its own times, so an old one can't undo newer care once this phone syncs again.
 */
fun AppState.restored(backup: Backup, now: Long, syncing: Boolean): AppState {
    val here = prepared(now)
    val back = backup.over(here).copy(shelf = backup.shelf).prepared(now)
    val uids = back.pets.entries.associate { (id, p) -> p.uid to id }
    // A widget follows its pet, which may have another id in a backup from another phone.
    val widgets = here.widgetPet.mapValues { (_, id) -> here.pets[id]?.let { uids[it.uid] } ?: id }
    val placed = back.copy(widgetPet = widgets)
    if (!syncing) return placed.copy(gone = here.gone - uids.keys)
    val was = here.pets.values.associateBy { it.uid }
    val counts = counts(back.gifts, back.treatYear)
    val shelfAt = maxOf(now, (here.shelf.values + back.shelf.values).maxOfOrNull { it.at + 1 } ?: 0)
    return placed.copy(
        pets = back.pets.mapValues { (_, p) -> p.allMarkedAgain(now, was[p.uid]?.marks.orEmpty(), here.gone[p.uid]) },
        shelf = (counts.keys + here.shelf.keys).associateWith { Mark(shelfAt, counts[it].orEmpty()) },
        gone = here.gone + (was - uids.keys).mapValues { goneAt(it.value, now) },
    )
}
