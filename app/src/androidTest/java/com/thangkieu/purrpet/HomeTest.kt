package com.thangkieu.purrpet

import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.platform.app.InstrumentationRegistry
import com.thangkieu.purrpet.core.AppState
import com.thangkieu.purrpet.core.Gift
import com.thangkieu.purrpet.core.Pet
import com.thangkieu.purrpet.core.PetId
import com.thangkieu.purrpet.core.Species
import com.thangkieu.purrpet.data.Backups
import com.thangkieu.purrpet.data.Store
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.io.File

/** The app's own screen: your pets and Settings, and a pet that goes out to a backup file and comes back. */
class HomeTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx = inst.targetContext
    private val before = runBlocking { Store.get(ctx) }

    @After fun putBack() {
        runBlocking { Store.update(ctx) { before } }
    }

    private fun set(state: AppState) = runBlocking { Store.update(ctx) { state } }
    private fun open() = inst.startActivitySync(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    /** Between two screens there is a moment with nothing on show, so that counts as not there yet. */
    private fun waitForText(text: String) =
        compose.waitUntil(10_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty() }

    @Test fun petsShowOnceYouHaveThemAndSettingsOpens() {
        set(AppState())
        val activity = open()
        waitForText("No pets yet. Add one here, then put it on your home screen.")
        compose.onNodeWithText("Shared shelf").assertDoesNotExist()
        set(AppState(pets = mapOf(Species.Cat.first to Pet(Species.Cat, "Miu", savedAt = System.currentTimeMillis())), gifts = mapOf(Gift.Bell to 1)))
        waitForText("Miu")
        compose.onNodeWithText("Shared shelf").assertExists()
        compose.onNodeWithContentDescription("Settings").performScrollTo().performClick()
        waitForText("Backup file")
        compose.onNodeWithText("Made with ❤️ by thangkieu in Singapore").assertExists()
        inst.runOnMainSync { activity.finish() }
    }

    @Test fun aPetCanBeAddedRenamedAndRemovedInTheApp() {
        set(AppState())
        val activity = open()
        waitForText("Add a pet")
        compose.onNodeWithText("Add a pet").performScrollTo().performClick()
        compose.onNodeWithText("Dog").performClick()
        compose.onNodeWithText("Name").performTextInput("Bo")
        compose.onNodeWithText("Add").performClick()
        waitForText("Bo")
        assertEquals(setOf(Species.Dog.first), pets().keys)

        compose.onNodeWithText("Bo").performScrollTo().performClick()
        waitForText("Manage Bo")
        compose.onNodeWithText("Rename").performScrollTo().performClick()
        compose.onNodeWithText("Name").performTextReplacement("Rex")
        compose.onNodeWithText("Save").performClick()
        waitForText("Manage Rex")

        compose.onNodeWithText("Remove").performScrollTo().performClick()
        compose.onNodeWithText("Cancel").performClick()
        assertEquals("Rex", pets().getValue(Species.Dog.first).name)
        compose.onNodeWithText("Remove").performScrollTo().performClick()
        // The dialog's button is the last one.
        compose.onAllNodesWithText("Remove").onLast().performClick()
        // The page closes by itself, back to the app.
        waitForText("No pets yet. Add one here, then put it on your home screen.")
        assertEquals(emptyMap<PetId, Pet>(), pets())
        inst.runOnMainSync { activity.finish() }
    }

    @Test fun aSecondPetOfAKindHasAPageOfItsOwn() {
        set(AppState(pets = mapOf(Species.Dog.first to Pet(Species.Dog, "Bo", savedAt = System.currentTimeMillis()))))
        val activity = open()
        waitForText("Bo")
        compose.onNodeWithText("Add a pet").performScrollTo().performClick()
        compose.onNodeWithText("Dog").performClick()
        compose.onNodeWithText("Name").performTextInput("Rex")
        compose.onNodeWithText("Add").performClick()
        waitForText("Rex")
        assertEquals(listOf("Bo", "Rex"), pets().values.map { it.name })

        compose.onNodeWithText("Rex").performScrollTo().performClick()
        waitForText("Manage Rex")
        compose.onNodeWithText("Remove").performScrollTo().performClick()
        compose.onAllNodesWithText("Remove").onLast().performClick()
        compose.waitUntil(10_000) { pets().values.map { it.name } == listOf("Bo") }
        inst.runOnMainSync { activity.finish() }
    }

    private fun pets() = runBlocking { Store.get(ctx) }.pets

    private suspend fun note() = withTimeout(30_000) { Backups.status.first { it.busy == null && it.note != null }.note }

    @Test fun exportThenImportBringsThePetBack() = runBlocking {
        val zip = File(ctx.cacheDir, "test-backup.zip")
        try {
            val cat = Pet(Species.Cat, "Miu", savedAt = 5, careDays = 6)
            set(AppState(pets = mapOf(Species.Cat.first to cat)))
            Backups.export(ctx, Uri.fromFile(zip))
            assertEquals("Exported.", note())
            set(AppState(pets = mapOf(Species.Dog.first to Pet(Species.Dog, "Bo"))))
            Backups.open(ctx, Uri.fromFile(zip))
            withTimeout(30_000) { Backups.status.first { it.busy == null && it.waiting != null } }
            Backups.restore(ctx)
            assertEquals(Backups.RESTORED, note())
            // Without the marks that sync adds.
            assertEquals(mapOf(Species.Cat.first to cat), Store.get(ctx).pets.mapValues { it.value.copy(uid = "", marks = emptyMap()) })
        } finally {
            zip.delete()
        }
    }
}
