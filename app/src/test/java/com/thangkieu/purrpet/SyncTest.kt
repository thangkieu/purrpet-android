package com.thangkieu.purrpet

import com.thangkieu.purrpet.core.AppState
import com.thangkieu.purrpet.core.Care
import com.thangkieu.purrpet.core.Gift
import com.thangkieu.purrpet.core.Gifts
import com.thangkieu.purrpet.core.Hiding
import com.thangkieu.purrpet.core.Mark
import com.thangkieu.purrpet.core.Pet
import com.thangkieu.purrpet.core.PetId
import com.thangkieu.purrpet.core.PetMove
import com.thangkieu.purrpet.core.Species
import com.thangkieu.purrpet.core.Stage
import com.thangkieu.purrpet.core.SyncState
import com.thangkieu.purrpet.core.markedSince
import com.thangkieu.purrpet.core.mergedWith
import com.thangkieu.purrpet.core.prepared
import com.thangkieu.purrpet.core.syncState
import com.thangkieu.purrpet.data.SyncFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId
import kotlin.random.Random

/** The rules two phones follow to end up with the same pets. */
class SyncTest {
    private val zone = ZoneId.of("Asia/Singapore")
    private val start = Instant.parse("2026-11-02T02:00:00Z").toEpochMilli()
    private val minute = 60_000L
    private val hour = 60 * minute
    private val cat = Species.Cat.first

    private fun AppState.edit(now: Long, change: (AppState) -> AppState): AppState = prepared(now).let { change(it).markedSince(it, now) }
    private fun AppState.care(what: Care, now: Long, id: PetId = cat) = edit(now) { st -> st.withPet(id) { it.copy(lastMove = PetMove.Flip).care(what, now, zone, Random(1)) } }
    private fun AppState.stroke(now: Long, id: PetId = cat) = edit(now) { st -> st.withPet(id) { it.copy(lastMove = PetMove.Flip).stroke(now, zone, Random(1)) } }
    private infix fun AppState.gets(other: AppState) = mergedWith(listOf(other.syncState()))
    private val AppState.pet get() = pets.getValue(cat)
    private fun Pet.plain() = copy(uid = "", marks = emptyMap())
    private fun withCat(name: String = "Mimi") = AppState().edit(start) { it.withNew(Species.Cat, name, start) }

    @Test fun aPetComesOverWhole() {
        val hiding = Hiding(1, start, setOf(0))
        val full = Pet(
            Species.Cat, "Mimi", food = 41.0, fun_ = 52.5, clean = 63.0, savedAt = start, careDays = 6, day = "2026-11-02", fedOnDay = true, playedOrCleanedOnDay = true, dayCounted = true,
            lastMove = PetMove.Stroke, lastMoveAt = start, lastGift = Gift.Bell, strokedOn = "2026-11-01", asked = "Missed me?", goodDays = listOf("2026-11-01", "2026-11-02"), hiding = hiding,
            gifts = linkedMapOf(Gift.Shell to 2, Gift.Bell to 1), treatYear = mapOf(Gift.National to 2026), seen = setOf(PetMove.Flip, PetMove.Eat), grownTo = Stage.Young,
        )
        val a = AppState(pets = mapOf(cat to full), gifts = mapOf(Gift.Crane to 1), treatYear = mapOf(Gift.Raya to 2026)).prepared(start)
        val b = AppState() gets a
        assertEquals(full, b.pet.plain())
        assertEquals(listOf(Gift.Shell, Gift.Bell), b.pet.gifts.keys.toList())
        assertEquals(a.gifts to a.treatYear, b.gifts to b.treatYear)
        assertEquals(a.syncState(), b.syncState())
        // Nothing about it counts as a change of b's own.
        assertEquals(b, b.markedSince(b, start + hour))
    }

    @Test fun aStrokeOnAPhoneThatIsBehindUndoesNothing() {
        val a0 = withCat().edit(start) { st -> st.withPet(cat) { it.copy(food = 20.0, clean = 10.0, goodDays = listOf("2026-11-01")) } }
        val b0 = AppState() gets a0
        val a = a0.care(Care.Feed, start + minute).edit(start + 2 * minute) { Gifts.pickUp(it, cat, start + 2 * minute, zone) }.care(Care.Clean, start + 3 * minute)
        val b = b0.stroke(start + 10 * minute)
        val both = a gets b
        assertEquals(both.syncState(), (b gets a).syncState())
        val p = both.pet
        assertEquals(a.pet.at(p.savedAt).food, p.food, 1e-6)
        assertEquals(a.pet.at(p.savedAt).clean, p.clean, 1e-6)
        assertEquals(b.pet.fun_, p.fun_, 1e-6)
        assertEquals(1, p.careDays)
        assertEquals(1, p.gifts.values.sum())
        assertEquals(listOf("2026-11-02"), p.goodDays)
        assertEquals("2026-11-02", p.strokedOn)
        assertTrue(p.dayCounted)
    }

    @Test fun mealOnOnePhoneAndPlayOnTheOtherMakeACareDay() {
        val a = withCat()
        val b = AppState() gets a
        val both = a.care(Care.Feed, start + minute) gets b.care(Care.Play, start + 2 * minute)
        assertTrue(both.pet.fedOnDay && both.pet.playedOrCleanedOnDay)
        assertEquals(0, both.pet.careDays)
        assertEquals(1, both.care(Care.Clean, start + 3 * minute).pet.careDays)
    }

    @Test fun needsGoOnDroppingTheSameOnBothPhones() {
        val a = withCat().care(Care.Feed, start + hour).care(Care.Play, start + 3 * hour)
        val b = AppState() gets a
        val later = start + 9 * hour
        Care.entries.forEach { assertEquals(a.pet.at(later).level(it), b.pet.at(later).level(it), 1e-6) }
    }

    @Test fun differentPetsOfAKindAreBothKept() {
        val a = withCat("Mimi").edit(start) { it.copy(widgetPet = mapOf(1 to cat)) }
        val b = withCat("Momo").edit(start) { it.copy(widgetPet = mapOf(2 to cat)) }
        val onA = a gets b
        val onB = b gets a
        assertEquals(listOf("Mimi", "Momo"), onA.pets.values.map { it.name })
        assertEquals(listOf("Momo", "Mimi"), onB.pets.values.map { it.name })
        assertEquals("Mimi" to "Momo", onA.petFor(1)?.name to onB.petFor(2)?.name)
        assertEquals(onA.syncState(), onB.syncState())
    }

    @Test fun removingAPetRemovesItEverywhereUnlessItWasCaredForAfter() {
        val a0 = withCat()
        val b0 = (AppState() gets a0).copy(widgetPet = mapOf(3 to cat))
        val a = a0.edit(start + hour) { it.without(cat) }
        val b = b0 gets a
        assertEquals(emptyMap<PetId, Pet>(), b.pets)
        assertEquals(emptyMap<Int, PetId>(), b.widgetPet)
        // What b had before doesn't bring it back.
        assertEquals(emptyMap<PetId, Pet>(), (a gets b0).pets)
        val cared = b0.care(Care.Feed, start + 2 * hour)
        assertEquals("Mimi", (a gets cared).pet.name)
        assertEquals("Mimi", (cared gets a).pet.name)
    }

    @Test fun startingOverReachesTheOtherPhoneAndTheDayCountsAgain() {
        val a0 = withCat().edit(start) { st -> st.withPet(cat) { it.copy(careDays = 5) } }.care(Care.Feed, start + minute).care(Care.Play, start + 2 * minute)
        val a = a0.edit(start + 3 * minute) { st -> st.withPet(cat) { it.startOver(start + 3 * minute) } }
        val b = (AppState() gets a0) gets a
        assertEquals(a.pet.plain(), b.pet.plain())
        assertEquals(Stage.Baby, b.pet.stage)
        assertTrue(b.pet.reached(Stage.Young))
        assertEquals(1, b.care(Care.Feed, start + 4 * minute).care(Care.Clean, start + 5 * minute).pet.careDays)
    }

    @Test fun petsFromTheSameOldBackupAreNotDoubled() {
        val old = AppState(pets = mapOf(cat to Pet(Species.Cat, "Mimi", savedAt = start, careDays = 4)), gifts = mapOf(Gift.Bell to 2))
        val a = old.care(Care.Feed, start + hour)
        val b = old.stroke(start + 2 * hour)
        assertEquals(1, (a gets b).pets.size)
        assertEquals(mapOf(Gift.Bell to 2), (a gets b).gifts)
        // Two cats just called "Cat" may well be different ones.
        val unnamed = AppState(pets = mapOf(cat to Pet(Species.Cat, "Cat", savedAt = start)))
        assertEquals(2, (unnamed.prepared(start) gets unnamed.prepared(start)).pets.size)
    }

    @Test fun aPhoneWhoseClockIsBehindCanStillChangeThings() {
        val a = withCat().edit(start + hour) { it.renamed(cat, "Miu") }
        val b = (AppState() gets a).edit(start) { it.renamed(cat, "Mia") }
        assertEquals("Mia", (a gets b).pet.name)
    }

    @Test fun testerSwitchesStayOnTheirPhone() {
        val a = withCat()
        val b = (AppState() gets a).edit(start) { st -> st.withPet(cat) { it.copy(testSurprise = true) } }
        val fed = a.care(Care.Feed, start + minute)
        assertTrue((b gets fed).pet.testSurprise)
        assertTrue(!(fed gets b).pet.testSurprise)
    }

    /** Three phones, taps at random, files read in any order: once each has seen the others twice, all agree. */
    @Test fun anyOrderEndsTheSame() {
        repeat(200) { seed ->
            val random = Random(seed)
            var now = start
            val phones = MutableList(3) { AppState().prepared(start) }
            repeat(40) {
                now += random.nextLong(1, 5 * hour)
                val i = random.nextInt(3)
                val ids = phones[i].pets.keys.toList()
                val id = ids.randomOrNull(random)
                phones[i] = when (random.nextInt(8)) {
                    0 -> phones[i].edit(now) { it.withNew(Species.entries.random(random), "P$it".take(6), now) }
                    1 -> if (id == null) phones[i] else phones[i].edit(now) { it.without(id) }
                    2 -> if (id == null) phones[i] else phones[i].edit(now) { st -> st.withPet(id) { it.startOver(now) } }
                    3 -> if (id == null) phones[i] else phones[i].edit(now) { Gifts.pickUp(it, id, now, zone) }
                    4 -> phones[i] gets phones[random.nextInt(3)]
                    5 -> if (id == null) phones[i] else phones[i].stroke(now, id)
                    else -> if (id == null) phones[i] else phones[i].care(Care.entries.random(random), now, id)
                }
            }
            repeat(2) { phones.indices.shuffled(random).forEach { i -> phones[i] = phones[i].mergedWith(phones.shuffled(random).map { it.syncState() }) } }
            assertEquals("seed $seed", 1, phones.map { it.syncState() }.toSet().size)
            phones.forEach { p ->
                assertEquals("seed $seed", p, p.markedSince(p, now + hour))
                assertEquals(SyncFormat.Read.Good(p.syncState()), SyncFormat.read(SyncFormat.write(p.syncState())))
            }
        }
    }

    @Test fun aFileThatCantBeReadSaysWhy() {
        val good = SyncFormat.write(withCat().syncState())
        assertEquals(SyncFormat.Read.Damaged, SyncFormat.read(good.dropLast(20)))
        assertEquals(SyncFormat.Read.Damaged, SyncFormat.read(""))
        assertEquals(SyncFormat.Read.Damaged, SyncFormat.read("""{"app":"purrdo","format":1}"""))
        assertEquals(SyncFormat.Read.Damaged, SyncFormat.read(good.replace("need/Feed", "seen/Eat")))
        assertEquals(SyncFormat.Read.Newer, SyncFormat.read(good.replace("\"format\":1", "\"format\":2")))
        assertEquals(SyncFormat.Read.Newer, SyncFormat.read(good.replace("\"species\":\"Cat\"", "\"species\":\"Crab\"")))
        val state = withCat().syncState()
        assertEquals(SyncFormat.Read.Newer, SyncFormat.read(SyncFormat.write(state.copy(shelf = mapOf("gift/Pearl" to Mark(1, "1"))))))
    }

    @Test fun mergingTwiceChangesNothing() {
        val a = withCat().care(Care.Feed, start + minute)
        val b = withCat("Momo")
        val both = a.syncState() + b.syncState()
        assertEquals(both, both + a.syncState())
        assertEquals(both, b.syncState() + a.syncState())
        assertNotEquals(SyncState(), both)
    }
}
