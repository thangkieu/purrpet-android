package com.thangkieu.purrpet

import com.thangkieu.purrpet.core.AppState
import com.thangkieu.purrpet.core.Care
import com.thangkieu.purrpet.core.Festival
import com.thangkieu.purrpet.core.Gift
import com.thangkieu.purrpet.core.Gifts
import com.thangkieu.purrpet.core.Hiding
import com.thangkieu.purrpet.core.Mood
import com.thangkieu.purrpet.core.Pet
import com.thangkieu.purrpet.core.PetConfig
import com.thangkieu.purrpet.core.PetId
import com.thangkieu.purrpet.core.PetMove
import com.thangkieu.purrpet.core.PetTalk
import com.thangkieu.purrpet.core.Species
import com.thangkieu.purrpet.core.Stage
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.random.Random

class PetTest {
    private val zone = ZoneId.of("Asia/Singapore")
    private fun at(y: Int, mo: Int, d: Int, h: Int, mi: Int = 0) = LocalDateTime.of(y, mo, d, h, mi).atZone(zone).toInstant().toEpochMilli()
    private val noon = at(2026, 12, 22, 12)
    private val hour = 3_600_000L
    private fun pet(food: Double = 80.0, fn: Double = 80.0, clean: Double = 80.0, savedAt: Long = noon) =
        Pet(Species.Cat, "Miu", food = food, fun_ = fn, clean = clean, savedAt = savedAt)

    @Test fun needsDropByTheHour() {
        val p = pet().at(noon + 5 * hour)
        assertEquals(80 - 4 * 5.0, p.food, 0.001)
        assertEquals(80 - 3 * 5.0, p.fun_, 0.001)
        assertEquals(80 - 2 * 5.0, p.clean, 0.001)
    }

    @Test fun needsStopAtZeroAndCareStopsAtAHundred() {
        val p = pet().at(noon + 100 * hour)
        assertEquals(0.0, p.food, 0.0)
        assertEquals(0.0, p.fun_, 0.0)
        assertEquals(0.0, p.clean, 0.0)
        val fed = pet(food = 90.0).care(Care.Feed, noon, zone)
        assertEquals(100.0, fed.food, 0.0)
        assertEquals(100.0, pet(clean = 5.0).care(Care.Clean, noon, zone).clean, 0.0)
        assertEquals(50 + PetConfig.PLAY, pet(fn = 50.0).care(Care.Play, noon, zone).fun_, 0.001)
    }

    @Test fun aClockThatGoesBackCountsAsNoTime() {
        val p = pet().at(noon - 10 * hour)
        assertEquals(80.0, p.food, 0.0)
        // And time from then on counts from the earlier clock, never more.
        assertEquals(76.0, p.at(noon - 9 * hour).food, 0.001)
    }

    @Test fun pictureFollowsTheFirstRuleThatFits() {
        // Just tapped beats everything, even night.
        val night = at(2026, 12, 22, 23)
        val fedAtNight = pet(food = 10.0).care(Care.Feed, night, zone)
        assertEquals(Mood.Eating, fedAtNight.mood(night + 1000, zone))
        assertEquals(Mood.Sleeping, fedAtNight.mood(night + 4000, zone))
        // After a surprise, so luck can't bring another.
        assertEquals(Mood.Playing, pet().copy(lastMove = PetMove.Flip).care(Care.Play, noon, zone).mood(noon + 2000, zone))
        assertEquals(Mood.Happy, pet(clean = 10.0).care(Care.Clean, noon, zone).mood(noon + 2000, zone))
        // Night from 22:00 until 07:00.
        assertEquals(Mood.Sleeping, pet(food = 10.0, savedAt = at(2026, 12, 22, 6, 59)).mood(at(2026, 12, 22, 6, 59), zone))
        assertEquals(Mood.Hungry, pet(food = 10.0, savedAt = at(2026, 12, 22, 7)).mood(at(2026, 12, 22, 7), zone))
        // Hungry before dirty before sad.
        assertEquals(Mood.Hungry, pet(food = 39.0, fn = 10.0, clean = 10.0).mood(noon, zone))
        assertEquals(Mood.Dirty, pet(food = 40.0, fn = 10.0, clean = 29.0).mood(noon, zone))
        assertEquals(Mood.Sad, pet(food = 40.0, fn = 29.0, clean = 30.0).mood(noon, zone))
        assertEquals(Mood.Happy, pet(food = 70.0, fn = 70.0, clean = 70.0).mood(noon, zone))
        assertEquals(Mood.Neutral, pet(food = 69.0, fn = 70.0, clean = 70.0).mood(noon, zone))
    }

    @Test fun aMoveShowsOnlyForAMomentAfterItsTap() {
        Care.entries.forEach { c ->
            // The surprise never comes twice in a row, so luck can't bring it here.
            val p = pet().copy(lastMove = PetMove.Flip).care(c, noon, zone)
            assertEquals(c, p.justMoved(noon)?.care)
            assertEquals(c, p.justMoved(noon + PetConfig.JUST_TAPPED_MS - 1)?.care)
            assertEquals(null, p.justMoved(noon + PetConfig.JUST_TAPPED_MS))
            assertEquals(null, p.justMoved(noon - 1))
        }
        assertEquals(null, pet().justMoved(noon))
    }

    @Test fun everyMoveOfAButtonTurnsUpAndNeverTwiceInARow() {
        Care.entries.forEach { c ->
            var p = pet()
            val seen = mutableSetOf<PetMove>()
            repeat(60) { i ->
                val before = p.lastMove
                p = p.care(c, noon + i, zone, Random(i))
                assertNotEquals(before, p.lastMove)
                seen += p.lastMove!!
            }
            assertEquals(PetMove.entries.filter { it.care == c }.toSet(), seen - PetMove.Flip)
        }
    }

    @Test fun playSometimesHidesThePetWhereThereIsRoom() {
        fun plays(p: Pet, now: Long, room: Boolean) = (0 until 60).map { p.care(Care.Play, now, zone, Random(it), canHide = room) }
        val some = plays(pet(fn = 20.0), noon, true)
        val hid = some.filter { it.hiding != null }
        assertTrue("${hid.size} of 60", hid.size in 5..30)
        assertEquals(setOf(0, 1, 2), hid.map { it.hiding!!.place }.toSet())
        // Play counts from the first tap, and the pet doesn't move while it hides.
        assertTrue(hid.all { it.fun_ == 20 + PetConfig.PLAY && it.justMoved(noon) == null && it.playedOrCleanedOnDay })
        assertTrue(some.filter { it.hiding == null }.all { it.justMoved(noon)?.care == Care.Play || it.justMoved(noon) == PetMove.Flip })
        // Not on a narrow widget, at night, for the other buttons, or twice in a row.
        assertTrue(plays(pet(), noon, false).all { it.hiding == null })
        val night = at(2026, 12, 22, 23)
        assertTrue(plays(pet(savedAt = night), night, true).all { it.hiding == null })
        assertTrue(plays(hid.first(), noon + 5000, true).all { it.hiding == null })
        assertTrue((0 until 60).all { pet().care(Care.Feed, noon, zone, Random(it), canHide = true).hiding == null })
    }

    @Test fun seekingOpensBoxesUntilThePetPopsOut() {
        val hid = pet(fn = 50.0).copy(hiding = Hiding(place = 1, since = noon))
        val wrong = hid.seek(0, noon + 1000, zone)
        assertEquals(Hiding(1, noon, setOf(0)), wrong.hidingAt(noon + 1000, zone))
        assertEquals(null, wrong.justMoved(noon + 1000))
        val found = wrong.seek(1, noon + 2000, zone)
        assertEquals(PetMove.Box, found.justMoved(noon + 2000))
        assertEquals(true, found.hidingAt(noon + 2000, zone)?.found)
        assertEquals(50 + PetConfig.STROKE, found.fun_, 0.01)
        // A second tap while it pops out changes nothing, and then it's back as usual.
        assertEquals(found, found.seek(2, noon + 2500, zone))
        assertEquals(null, found.hidingAt(noon + 2000 + PetConfig.JUST_TAPPED_MS, zone))
    }

    @Test fun aHidingPetComesOutByItselfOrForAnythingElse() {
        val hid = pet().hide(noon, Random(1))
        assertNotEquals(null, hid.hidingAt(noon + PetConfig.HIDE_MS - 1, zone))
        val later = noon + PetConfig.HIDE_MS
        assertEquals(null, hid.hidingAt(later, zone))
        assertEquals(hid, hid.seek(hid.hiding!!.place, later, zone))
        val bedtime = at(2026, 12, 22, 22)
        assertEquals(null, pet(savedAt = bedtime).hide(bedtime - 60_000).hidingAt(bedtime, zone))
        assertEquals(null, hid.care(Care.Feed, noon + 1000, zone).hiding)
        assertEquals(null, hid.stroke(noon + 1000, zone).hiding)
        assertEquals(null, hid.startOver(noon + 1000).hiding)
    }

    @Test fun aStrokeRollsItOverOrGetsAHeart() {
        val seen = (0 until 30).map { pet().copy(lastMove = PetMove.Flip).stroke(noon, zone, Random(it)).lastMove }.toSet()
        assertEquals(setOf(PetMove.Stroke, PetMove.Heart), seen)
    }

    @Test fun aboutOneTapInTwentyBringsTheSurprise() {
        val taps = Care.entries.map<Care, (Pet, Long, Random) -> Pet> { c -> { p, now, r -> p.care(c, now, zone, r, canHide = true) } } +
            { p, now, r -> p.stroke(now, zone, r) }
        val random = Random(1)
        fun flips(p: Pet, now: Long, tap: (Pet, Long, Random) -> Pet) = (0 until 4000).count { tap(p, now, random).lastMove == PetMove.Flip }
        val night = at(2026, 12, 22, 23)
        for (tap in taps) {
            assertTrue(flips(pet(), noon, tap) in 140..260)
            // Not at night, or twice in a row.
            assertEquals(0, flips(pet(savedAt = night), night, tap))
            assertEquals(0, flips(pet().copy(lastMove = PetMove.Flip), noon, tap))
            // The tester can have it on every tap, first thing in the morning and at night too.
            for (now in listOf(at(2026, 12, 22, 8), noon, night)) {
                assertEquals(4000, flips(pet(savedAt = now).copy(lastMove = PetMove.Flip, testSurprise = true), now, tap))
            }
        }
        // It still counts as care, and doesn't bring back an old question.
        val fed = (0 until 400).map { pet(food = 20.0).copy(asked = "How are you?").care(Care.Feed, noon, zone, Random(it)) }.first { it.lastMove == PetMove.Flip }
        assertEquals(20 + PetConfig.FEED, fed.food, 0.01)
        assertTrue(fed.fedOnDay)
        assertEquals(null, fed.asks(noon))
        assertEquals(Mood.Happy, fed.mood(noon + 1000, zone))
    }

    @Test fun aStrokedPetAsksSomethingNewThatFitsTheHour() {
        var p = pet()
        repeat(100) { i ->
            val last = p.asked
            val now = noon + i * 10_000L
            p = p.stroke(now, zone, Random(i))
            assertTrue(p.asked in PetTalk.at(12))
            assertNotEquals(last, p.asked)
            assertEquals(p.asked, p.asks(now))
        }
        assertTrue(pet().stroke(at(2026, 12, 21, 23), zone).asked in PetTalk.at(23))
        assertTrue("How was your day?" in PetTalk.at(20) && "How was your day?" !in PetTalk.at(8))
    }

    @Test fun theQuestionGoesAwayByItselfOrForAnythingElse() {
        val p = pet().stroke(noon, zone)
        assertEquals(null, p.asks(noon + PetConfig.TALK_MS))
        assertEquals(null, p.asks(noon - 1))
        assertEquals(null, p.care(Care.Feed, noon + 1000, zone).asks(noon + 1000))
        assertEquals(null, p.hide(noon + 1000).asks(noon + 1000))
        val st = AppState(pets = mapOf(Species.Cat.first to p.copy(goodDays = listOf("2026-01-01"))))
        assertEquals(null, Gifts.pickUp(st, Species.Cat.first, noon + 1000, zone).pets.getValue(Species.Cat.first).asks(noon + 1000))
    }

    @Test fun strokingItStretchesInTheMorningAndGrumblesAtNight() {
        val eight = at(2026, 12, 22, 8)
        val first = pet(fn = 50.0, savedAt = eight).stroke(eight, zone)
        assertEquals(PetMove.Stretch, first.lastMove)
        assertEquals(50 + PetConfig.STROKE, first.fun_, 0.001)
        // Once a day.
        assertNotEquals(PetMove.Stretch, first.stroke(eight + 5000, zone).lastMove)
        assertEquals(PetMove.Stretch, first.stroke(eight + 24 * hour, zone).lastMove)
        // Not after noon.
        assertNotEquals(PetMove.Stretch, pet().stroke(noon, zone).lastMove)
        // At night it grumbles, gets nothing out of it, and goes back to sleep.
        val night = at(2026, 12, 22, 23)
        val woken = pet(fn = 50.0, savedAt = night).stroke(night, zone)
        assertEquals(PetMove.Grumble, woken.lastMove)
        assertEquals(50.0, woken.fun_, 0.0)
        assertEquals(Mood.Sleeping, woken.mood(night + 1000, zone))
        // Stroking isn't a care day.
        assertEquals(0, first.care(Care.Feed, eight + 9000, zone).careDays)
    }

    @Test fun napsAfterLunchUnlessItNeedsSomething() {
        val two = at(2026, 12, 22, 14)
        assertEquals(Mood.Sleeping, pet(savedAt = two).mood(two, zone))
        assertEquals(Mood.Hungry, pet(food = 20.0, savedAt = two).mood(two, zone))
        assertEquals(Mood.Happy, pet(savedAt = two).mood(two - 1, zone))
        assertEquals(Mood.Happy, pet(savedAt = two + hour).mood(two + hour, zone))
    }

    @Test fun aNeedIsLowOnceThePetLooksIt() {
        val p = pet(food = 39.0, fn = 30.0, clean = 29.0)
        assertEquals(listOf(true, false, true), Care.entries.map(p::low))
        assertEquals(listOf(39.0, 30.0, 29.0), Care.entries.map(p::level))
    }

    @Test fun growthStartsAgainAtEachStage() {
        assertEquals(0f, pet().copy(careDays = 0).grown)
        assertEquals(0f, pet().copy(careDays = 3).grown)
        assertEquals(6 / 11f, pet().copy(careDays = 9).grown)
        assertEquals(null, pet().copy(careDays = 14).grown)
    }

    @Test fun theShelfShowsTheNewestGiftsFirst() {
        val gifts = linkedMapOf(Gift.Bell to 1, Gift.Feather to 1, Gift.Shell to 1)
        var st = AppState(pets = mapOf(Species.Cat.first to pet().copy(gifts = gifts), Species.Dog.first to Pet(Species.Dog, "Bo", gifts = mapOf(Gift.Crane to 1))), gifts = mapOf(Gift.Bell to 1, Gift.Button to 1))
        assertEquals(listOf(Gift.Shell, Gift.Feather, Gift.Bell), Gifts.latest(st, Species.Cat.first, 3))
        // The shared shelf fills up what the pet hasn't given yet.
        assertEquals(listOf(Gift.Crane, Gift.Button, Gift.Bell), Gifts.latest(st, Species.Dog.first, 3))
        // Found again, so it goes to the front.
        st = st.withPet(Species.Cat.first) { it.copy(goodDays = listOf("2000-01-01")) }
        val next = Gifts.waiting(st, Species.Cat.first, noon, zone)!!
        st = Gifts.pickUp(st, Species.Cat.first, noon, zone)
        assertEquals(next, Gifts.latest(st, Species.Cat.first, 3).first())
        assertEquals(3, Gifts.latest(st, Species.Cat.first, 3).size)
    }

    @Test fun theGalleryKeepsEachMoveOnceAndSurvivesStartingOver() {
        var st = AppState(pets = mapOf(Species.Cat.first to pet().copy(careDays = 5, gifts = mapOf(Gift.Bell to 2)), Species.Dog.first to Pet(Species.Dog, "Bo")))
        assertEquals(1 + 2, st.pets[Species.Cat.first]!!.found)
        repeat(2) { st = st.withPet(Species.Cat.first) { it.surprise(noon) } }
        assertEquals(setOf(PetMove.Flip), st.pets[Species.Cat.first]!!.seen)
        assertEquals(emptySet<PetMove>(), st.pets[Species.Dog.first]!!.seen)
        st = st.withPet(Species.Cat.first) { it.startOver(noon) }
        val again = st.pets[Species.Cat.first]!!
        assertEquals(Stage.Baby, again.stage)
        assertEquals(listOf(true, true, false), Stage.entries.map(again::reached))
        assertEquals(mapOf(Gift.Bell to 2), again.gifts)
        assertEquals(1 + 2 + 1, again.found)
        // Twice over, it still remembers the oldest it got.
        assertTrue(again.startOver(noon).reached(Stage.Young))
        assertEquals(Pet.GALLERY, again.copy(careDays = 14, seen = PetMove.entries.toSet(), gifts = Gift.entries.associateWith { 1 }).found)
    }

    @Test fun petsCanBeAddedRenamedAndRemovedWithoutTouchingTheOthers() {
        val dog = Pet(Species.Dog, "Bo", careDays = 4)
        var st = AppState(pets = mapOf(Species.Dog.first to dog), gifts = mapOf(Gift.Bell to 1), widgetPet = mapOf(1 to Species.Dog.first, 2 to Species.Cat.first))
        st = st.withNew(Species.Cat, "  Miu ", noon)
        assertEquals(Pet(Species.Cat, "Miu", savedAt = noon), st.pets[Species.Cat.first]!!.copy(uid = ""))
        st = st.renamed(Species.Dog.first, "Rex")
        assertEquals(dog.copy(name = "Rex"), st.pets[Species.Dog.first])
        assertEquals("Fish", st.withNew(Species.Fish, " ", noon).pets[Species.Fish.first]!!.name)
        st = st.without(Species.Cat.first)
        assertEquals(setOf(Species.Dog.first), st.pets.keys)
        assertEquals(mapOf(1 to Species.Dog.first), st.widgetPet)
        assertEquals(mapOf(Gift.Bell to 1), st.gifts)
    }

    @Test fun twoOfAKindLiveApart() {
        var st = AppState().withNew(Species.Cat, "", noon).withNew(Species.Cat, "", noon).withNew(Species.Cat, "Miu", noon)
        val (one, two, three) = st.pets.keys.toList()
        assertEquals(listOf(PetId("Cat"), PetId("Cat 2"), PetId("Cat 3")), listOf(one, two, three))
        assertEquals(listOf("Cat", "Cat 2", "Miu"), st.pets.values.map { it.name })
        st = st.withPet(two) { it.surprise(noon).copy(goodDays = listOf("2000-01-01")) }
        assertEquals(emptySet<PetMove>(), st.pets.getValue(one).seen)
        val next = Gifts.waiting(st, two, noon, zone)!!
        st = Gifts.pickUp(st, two, noon, zone)
        assertEquals(mapOf(next to 1), st.pets.getValue(two).gifts)
        assertEquals(emptyMap<Gift, Int>(), st.pets.getValue(one).gifts)
        // Removing one leaves the other, and its id is free again.
        st = st.copy(widgetPet = mapOf(1 to one, 2 to two)).without(one)
        assertEquals(setOf(two, three), st.pets.keys)
        assertEquals(mapOf(2 to two), st.widgetPet)
        assertEquals(one, st.newId(Species.Cat))
    }

    /** What a phone has saved from when there was one pet of each kind. */
    @Test fun petsSavedBeforeThereCouldBeTwoOfAKindStillRead() {
        val old = """{"themeMode":"Dark","pets":{"Cat":{"species":"Cat","name":"Miu","careDays":9},"Fish":{"species":"Fish","name":"Nemo"}},"widgetPet":{"7":"Cat"}}"""
        val st = Json.decodeFromString(AppState.serializer(), old)
        assertEquals(Pet(Species.Cat, "Miu", careDays = 9), st.petFor(7))
        assertEquals("Nemo", st.pets.getValue(Species.Fish.first).name)
        val again = st.withNew(Species.Cat, "Momo", noon)
        assertEquals(again, Json.decodeFromString(AppState.serializer(), Json.encodeToString(AppState.serializer(), again)))
    }

    @Test fun aGoodDayLeavesAGiftTheNextMorning() {
        val p = pet().care(Care.Feed, noon, zone).care(Care.Play, noon, zone)
        var st = AppState(pets = mapOf(Species.Cat.first to p))
        fun waiting(t: Long) = Gifts.waiting(st, Species.Cat.first, t, zone)
        assertEquals(null, waiting(noon + hour))
        assertEquals(null, waiting(at(2026, 12, 23, 6, 59)))
        val seven = at(2026, 12, 23, 7)
        val gift = waiting(seven)!!
        assertEquals(null, gift.occasion)
        // Today's care doesn't cost you yesterday's gift, or the other way round.
        st = st.withPet(Species.Cat.first) { it.care(Care.Feed, seven, zone).care(Care.Clean, seven, zone) }
        assertEquals(gift, Gifts.waiting(st.withPet(Species.Cat.first) { it.copy(careDays = 1) }, Species.Cat.first, seven, zone))
        st = Gifts.pickUp(st, Species.Cat.first, seven, zone)
        assertEquals(1, st.pets[Species.Cat.first]!!.gifts.values.sum())
        assertEquals("the shared shelf gets nothing new", emptyMap<Gift, Int>(), st.gifts)
        assertNotEquals(null, st.pets[Species.Cat.first]!!.justFound(seven))
        assertEquals(null, waiting(seven + hour))
        assertEquals(st, Gifts.pickUp(st, Species.Cat.first, seven + hour, zone))
        // 24 December: the gift for the 23rd, and one you don't have yet.
        val next = waiting(at(2026, 12, 24, 9))!!
        assertEquals(0, st.pets[Species.Cat.first]!!.gifts[next] ?: 0)
        // A dog you don't have leaves nothing.
        assertEquals(null, Gifts.waiting(st, Species.Dog.first, at(2026, 12, 24, 9), zone))
    }

    @Test fun theGalleryFillsBeforeAnythingComesTwiceAndGiftsPileUpToThree() {
        var st = AppState(pets = mapOf(Species.Cat.first to pet(savedAt = at(2027, 4, 1, 9))))
        repeat(6) { i ->
            st = st.withPet(Species.Cat.first) { it.care(Care.Feed, at(2027, 4, 1 + i, 9), zone).care(Care.Play, at(2027, 4, 1 + i, 9), zone) }
            st = Gifts.pickUp(st, Species.Cat.first, at(2027, 4, 2 + i, 8), zone)
        }
        assertEquals(6, st.pets[Species.Cat.first]!!.gifts.size)
        assertEquals(setOf(1), st.pets[Species.Cat.first]!!.gifts.values.toSet())
        repeat(5) { i -> st = st.withPet(Species.Cat.first) { it.care(Care.Feed, at(2027, 5, 1 + i, 9), zone).care(Care.Play, at(2027, 5, 1 + i, 9), zone) } }
        assertEquals(3, st.pets[Species.Cat.first]!!.goodDays.size)
    }

    @Test fun holidayTreatsComeOnSingaporesDatesOnceAYear() {
        fun on(y: Int, m: Int, d: Int) = Gifts.holiday(LocalDate.of(y, m, d))
        assertEquals(Gift.NewYear, on(2027, 2, 6))
        assertEquals(Gift.Raya, on(2027, 3, 10))
        assertEquals(Gift.National, on(2027, 8, 9))
        assertEquals(Gift.MidAutumn, on(2027, 9, 15))
        assertEquals(Gift.Deepavali, on(2027, 10, 28))
        assertEquals(null, on(2026, 12, 24))
        assertEquals(Gift.Christmas, on(2026, 12, 25))
        assertEquals(Gift.Christmas, on(2026, 12, 27))
        assertEquals(null, on(2026, 12, 28))

        var st = AppState(pets = mapOf(Species.Cat.first to pet(), Species.Dog.first to Pet(Species.Dog, "Bo")))
        // One you picked up while the album was shared doesn't come again that year.
        assertEquals(null, Gifts.waiting(st.copy(treatYear = mapOf(Gift.Christmas to 2026)), Species.Cat.first, at(2026, 12, 25, 9), zone))
        st = Gifts.pickUp(st, Species.Cat.first, at(2026, 12, 25, 9), zone)
        assertEquals(mapOf(Gift.Christmas to 1), st.pets[Species.Cat.first]!!.gifts)
        // Each pet brings its own.
        assertEquals(Gift.Christmas, Gifts.waiting(st, Species.Dog.first, at(2026, 12, 26, 9), zone))
        assertEquals(null, Gifts.waiting(st, Species.Cat.first, at(2026, 12, 26, 9), zone))
        assertEquals(Gift.Christmas, Gifts.waiting(st, Species.Cat.first, at(2027, 12, 25, 9), zone))
    }

    @Test fun theRoomIsDecoratedFromAWeekBeforeEachHoliday() {
        fun on(y: Int, m: Int, d: Int) = Festival.on(LocalDate.of(y, m, d))
        assertEquals(null, on(2026, 12, 17))
        assertEquals(Festival.Christmas, on(2026, 12, 18))
        assertEquals(Festival.Christmas, on(2026, 12, 25))
        assertEquals(Festival.Christmas, on(2027, 1, 1))
        assertEquals(null, on(2027, 1, 2))
        assertEquals(null, on(2027, 1, 29))
        assertEquals(Festival.NewYear, on(2027, 1, 30))
        assertEquals("the fifteenth day", Festival.NewYear, on(2027, 2, 20))
        assertEquals(null, on(2027, 2, 21))
        assertEquals(Festival.Raya, on(2027, 3, 3))
        assertEquals(null, on(2027, 3, 13))
        assertEquals(Festival.National, on(2027, 8, 11))
        assertEquals(Festival.MidAutumn, on(2027, 9, 15))
        assertEquals(Festival.Deepavali, on(2027, 10, 28))
        // The treat keeps its own, shorter days.
        assertEquals(null, Gifts.holiday(LocalDate.of(2026, 12, 18)))
    }

    @Test fun aCareDayNeedsAFeedAndAPlayOrCleanOnTheSameDay() {
        var p = pet()
        p = p.care(Care.Feed, at(2026, 12, 22, 23, 50), zone)
        // Past midnight: a new day, so yesterday's feed doesn't count with today's play.
        p = p.care(Care.Play, at(2026, 12, 23, 0, 10), zone)
        assertEquals(0, p.careDays)
        p = p.care(Care.Feed, at(2026, 12, 23, 8), zone)
        assertEquals(1, p.careDays)
        // More care the same day doesn't count twice.
        p = p.care(Care.Clean, at(2026, 12, 23, 9), zone).care(Care.Feed, at(2026, 12, 23, 10), zone)
        assertEquals(1, p.careDays)
        // Play and clean alone don't make a care day.
        p = p.care(Care.Play, at(2026, 12, 24, 9), zone).care(Care.Clean, at(2026, 12, 24, 10), zone)
        assertEquals(1, p.careDays)
    }

    @Test fun growsUpAtExactlyThreeAndFourteenCareDaysAndNeverBack() {
        var p = pet()
        var day = at(2026, 12, 1, 9)
        fun careDay() {
            p = p.care(Care.Feed, day, zone).care(Care.Play, day + hour, zone)
            day += 24 * hour
        }
        repeat(2) { careDay() }
        assertEquals(Stage.Baby, p.stage)
        careDay()
        assertEquals(3, p.careDays)
        assertEquals(Stage.Young, p.stage)
        // Missed days don't undo anything.
        day += 10 * 24 * hour
        assertEquals(Stage.Young, p.at(day).stage)
        repeat(10) { careDay() }
        assertEquals(13, p.careDays)
        assertEquals(Stage.Young, p.stage)
        careDay()
        assertEquals(Stage.Adult, p.stage)
        assertEquals(null, p.toNextStage)
    }

    @Test fun startingOverMakesItABabyAgainAndKeepsItsName() {
        val old = pet(food = 20.0).copy(careDays = 20, goodDays = listOf("2026-12-20", "2026-12-21"), lastMove = PetMove.Box, lastMoveAt = noon)
        assertEquals(Stage.Adult, old.stage)
        val new = old.startOver(noon + hour)
        assertEquals(Pet(old.species, old.name, savedAt = noon + hour, grownTo = Stage.Adult), new)
        assertEquals(Stage.Baby, new.stage)
        assertEquals(null, new.justMoved(noon + hour))
    }

    /** Add new ones here if you like, but never change or take one out: a phone that has it saved couldn't read any of its settings. */
    @Test fun savedNamesNeverChange() {
        fun kept(names: List<String>, vararg saved: String) = assertEquals(emptyList<String>(), saved.toList() - names.toSet())
        kept(Species.entries.map { it.name }, "Cat", "Dog", "Marimo", "Fish")
        kept(PetMove.entries.map { it.name }, "Eat", "Snack", "Run", "Yarn", "Box", "Shake", "Bath", "Stroke", "Heart", "Stretch", "Grumble", "Flip")
        kept(
            Gift.entries.map { it.name }, "Feather", "Shell", "Frangipani", "Button", "Bell", "Crane",
            "NewYear", "Raya", "Deepavali", "MidAutumn", "Christmas", "National",
        )
    }

    @Test fun theSmallWidgetsButtonIsForTheLowestNeed() {
        assertEquals(Care.Play, pet(food = 50.0, fn = 20.0, clean = 30.0).mostNeeded(noon))
        assertEquals(Care.Feed, pet(food = 30.0, fn = 30.0, clean = 30.0).mostNeeded(noon))
        assertEquals(Care.Clean, pet(food = 90.0, fn = 90.0, clean = 10.0).mostNeeded(noon))
    }
}
