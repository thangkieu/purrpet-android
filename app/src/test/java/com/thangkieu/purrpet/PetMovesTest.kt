package com.thangkieu.purrpet

import com.thangkieu.purrpet.core.Mood
import com.thangkieu.purrpet.core.PetMove
import com.thangkieu.purrpet.core.Species
import com.thangkieu.purrpet.core.Stage
import com.thangkieu.purrpet.widgets.PetArt
import com.thangkieu.purrpet.widgets.PetMoves
import com.thangkieu.purrpet.widgets.PetPictures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PetMovesTest {
    @Test
    fun everyPetHasEveryMoveWithDrawingsOfItsOwn() {
        val seen = mutableSetOf<Int>()
        for (species in Species.entries) for (stage in Stage.entries.filter { PetArt.drawnAs(species, it) == it }) for (move in PetMove.entries - PetMove.Flip) {
            val frames = PetMoves.frames(species, stage, move)
            assertEquals("$species $stage $move", if (move == PetMove.Run) 32 else 16, frames.size)
            assertTrue("$species $stage $move", frames.toSet().size >= 5)
            assertTrue("$species $stage $move shares no drawing", frames.toSet().none { it in seen })
            seen += frames
        }
    }

    @Test
    fun theSurpriseIsPaintedOrMadeFromPicturesThePetHas() {
        for (species in Species.entries) for (stage in Stage.entries) {
            val painted = PetMoves.flipIsPainted(species, stage)
            val frames = PetMoves.frames(species, stage, PetMove.Flip)
            assertEquals("$species $stage", if (painted) 32 else 2, frames.size)
            assertEquals("$species $stage", if (painted) 12 else 2, frames.toSet().size)
            assertEquals("$species $stage", !painted, PetMoves.endsOnMood(species, stage, PetMove.Flip))
        }
        assertTrue(PetMoves.flipIsPainted(Species.Cat, Stage.Baby))
        assertTrue(PetMoves.flipIsPainted(Species.Dog, Stage.Young))
    }

    @Test
    fun everyPetHasAPictureOfItsOwnForEveryMoodAtEveryAgeItIsDrawn() {
        val seen = mutableSetOf<Int>()
        for (species in Species.entries) for (stage in Stage.entries.filter { PetArt.drawnAs(species, it) == it }) for (mood in Mood.entries) {
            assertTrue("$species $stage $mood", seen.add(PetArt.of(species, stage, mood)))
        }
    }

    @Test
    fun aPetKeepsTheDrawingsOfTheAgeBeforeUntilItsOwnAreIn() {
        for (species in Species.entries) {
            var last = Stage.Baby
            for (stage in Stage.entries) {
                if ("${species.name}_${stage.name}".lowercase() in PetPictures.all) last = stage
                assertEquals("$species $stage", last, PetArt.drawnAs(species, stage))
                for (move in PetMove.entries) assertEquals(PetMoves.frames(species, last, move), PetMoves.frames(species, stage, move))
                for (mood in Mood.entries) assertEquals(PetArt.of(species, last, mood), PetArt.of(species, stage, mood))
            }
        }
        for (species in listOf(Species.Cat, Species.Dog)) for (stage in Stage.entries) assertEquals(stage, PetArt.drawnAs(species, stage))
    }

    @Test
    fun everyDrawnPetIsOneYouCanPick() {
        val species = Species.entries.map { it.name.lowercase() }.toSet()
        assertEquals(species, PetPictures.all.keys.map { it.substringBefore('_') }.toSet())
    }
}
