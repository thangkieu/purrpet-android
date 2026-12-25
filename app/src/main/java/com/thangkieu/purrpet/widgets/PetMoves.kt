package com.thangkieu.purrpet.widgets

import com.thangkieu.purrpet.R
import com.thangkieu.purrpet.core.PetMove
import com.thangkieu.purrpet.core.Species
import com.thangkieu.purrpet.core.Stage

/**
 * The drawn moves just after a tap: six drawings each, and the order they show in.
 */
object PetMoves {
    /** The order of the drawings, 1 to 6: 16 frames, or 32 for the run. The speed is set in the layout and anim files. */
    private val ORDER = mapOf(
        PetMove.Eat to listOf(1, 2, 3, 3, 4, 5, 4, 5, 2, 3, 3, 4, 5, 2, 3, 4),
        PetMove.Snack to listOf(1, 1, 2, 2, 2, 3, 3, 4, 4, 5, 6, 5, 6, 5, 6, 6),
        PetMove.Run to List(32) { it % 6 + 1 },
        PetMove.Yarn to listOf(1, 1, 2, 1, 2, 2, 3, 3, 4, 5, 4, 5, 4, 5, 6, 6),
        PetMove.Box to listOf(1, 1, 2, 2, 1, 2, 3, 3, 3, 4, 4, 5, 5, 4, 6, 6),
        PetMove.Shake to listOf(1, 1, 2, 4, 3, 5, 2, 4, 3, 5, 2, 4, 3, 5, 6, 6),
        PetMove.Bath to listOf(1, 1, 2, 2, 3, 4, 3, 4, 3, 4, 5, 5, 5, 6, 6, 6),
        PetMove.Stroke to listOf(1, 2, 3, 2, 3, 2, 3, 4, 4, 5, 6, 5, 6, 5, 6, 6),
        PetMove.Heart to listOf(1, 1, 2, 2, 3, 4, 5, 5, 6, 6, 5, 5, 6, 6, 5, 5),
        PetMove.Stretch to listOf(1, 1, 2, 2, 3, 3, 3, 3, 4, 4, 4, 5, 5, 5, 6, 6),
        PetMove.Grumble to listOf(1, 2, 2, 3, 3, 4, 3, 4, 3, 5, 5, 5, 6, 6, 6, 6),
    )

    val FRAME_VIEWS = intArrayOf(
        R.id.pet_f0, R.id.pet_f1, R.id.pet_f2, R.id.pet_f3, R.id.pet_f4, R.id.pet_f5, R.id.pet_f6, R.id.pet_f7,
        R.id.pet_f8, R.id.pet_f9, R.id.pet_f10, R.id.pet_f11, R.id.pet_f12, R.id.pet_f13, R.id.pet_f14, R.id.pet_f15,
        R.id.pet_f16, R.id.pet_f17, R.id.pet_f18, R.id.pet_f19, R.id.pet_f20, R.id.pet_f21, R.id.pet_f22,
        R.id.pet_f23, R.id.pet_f24, R.id.pet_f25, R.id.pet_f26, R.id.pet_f27, R.id.pet_f28, R.id.pet_f29,
        R.id.pet_f30, R.id.pet_f31,
    )

    /** What the six drawings of a move are called in the files: feed_1 to feed_6 and so on. */
    private fun fileName(move: PetMove): String = when (move) {
        PetMove.Eat -> "feed"
        PetMove.Run -> "play"
        PetMove.Shake -> "clean"
        else -> move.name.lowercase()
    }

    /**
     * Every frame of a move in the order it shows. The surprise has no drawings of its own: it crouches in the calm
     * picture and rolls in the leap of the run, and the anim files do the rest.
     */
    fun frames(species: Species, stage: Stage, move: PetMove): List<Int> =
        if (move == PetMove.Flip) listOf("neutral", "play_2").map { PetArt.named(species, stage, it) }
        else ORDER.getValue(move).map { PetArt.named(species, stage, "${fileName(move)}_$it") }

    /** The run, the shake and the surprise have a layout of their own; every other move shows 16 frames at an easy pace. */
    fun layout(move: PetMove): Int = when (move) {
        PetMove.Run -> R.layout.widget_pet_play
        PetMove.Shake -> R.layout.widget_pet_clean
        PetMove.Flip -> R.layout.widget_pet_flip
        else -> R.layout.widget_pet_move
    }

    /** The first move of each button and the surprise end on the picture for their mood, the others on their own last drawing. */
    fun endsOnMood(move: PetMove): Boolean = move == PetMove.Eat || move == PetMove.Run || move == PetMove.Shake || move == PetMove.Flip
}
