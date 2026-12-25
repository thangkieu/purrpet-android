package com.thangkieu.purrpet

import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.platform.app.InstrumentationRegistry
import com.thangkieu.purrpet.core.AppState
import com.thangkieu.purrpet.core.Gift
import com.thangkieu.purrpet.core.Pet
import com.thangkieu.purrpet.core.Species
import com.thangkieu.purrpet.data.FileBackup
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
    private fun waitForText(text: String) =
        compose.waitUntil(10_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }

    @Test fun petsShowOnceYouHaveThemAndSettingsOpens() {
        set(AppState())
        val activity = open()
        waitForText("No pets yet. Add the widget to your home screen, then tap it to pick a pet and name it.")
        compose.onNodeWithText("Pet album").assertDoesNotExist()
        set(AppState(pets = mapOf(Species.Cat to Pet(Species.Cat, "Miu", savedAt = System.currentTimeMillis())), gifts = mapOf(Gift.Bell to 1)))
        waitForText("Miu")
        compose.onNodeWithText("1 of ${Gift.entries.size} gifts found. Your pet leaves one the morning after a good day.").assertExists()
        compose.onNodeWithContentDescription("Settings").performScrollTo().performClick()
        waitForText("Backup file")
        compose.onNodeWithText("Made with ❤️ by thangkieu in Singapore").assertExists()
        inst.runOnMainSync { activity.finish() }
    }

    private suspend fun note() = withTimeout(30_000) { FileBackup.status.first { it.busy == null && it.note != null }.note }

    @Test fun exportThenImportBringsThePetBack() = runBlocking {
        val zip = File(ctx.cacheDir, "test-backup.zip")
        try {
            val cat = Pet(Species.Cat, "Miu", savedAt = 5, careDays = 6)
            set(AppState(pets = mapOf(Species.Cat to cat)))
            FileBackup.export(ctx, Uri.fromFile(zip))
            assertEquals("Exported.", note())
            set(AppState(pets = mapOf(Species.Dog to Pet(Species.Dog, "Bo"))))
            FileBackup.import(ctx, Uri.fromFile(zip))
            assertEquals(FileBackup.IMPORTED, note())
            assertEquals(mapOf(Species.Cat to cat), Store.get(ctx).pets)
        } finally {
            zip.delete()
        }
    }
}
