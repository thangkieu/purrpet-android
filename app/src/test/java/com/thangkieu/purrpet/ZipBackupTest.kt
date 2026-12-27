package com.thangkieu.purrpet

import com.thangkieu.purrpet.core.AppState
import com.thangkieu.purrpet.core.Gift
import com.thangkieu.purrpet.core.Pet
import com.thangkieu.purrpet.core.PetId
import com.thangkieu.purrpet.core.PetMove
import com.thangkieu.purrpet.core.Species
import com.thangkieu.purrpet.core.Stage
import com.thangkieu.purrpet.core.ThemeMode
import com.thangkieu.purrpet.core.WidgetStyle
import com.thangkieu.purrpet.data.BackupProblem
import com.thangkieu.purrpet.data.ZipBackup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** The backup file: Purr Pet's own, and the one from Purr Widgets that pets move here with. */
class ZipBackupTest {
    @get:Rule val temp = TemporaryFolder()
    private val state = AppState(
        themeMode = ThemeMode.Dark,
        pets = mapOf(Species.Cat.first to Pet(Species.Cat, "Mimi", careDays = 9, savedAt = 5, gifts = linkedMapOf(Gift.Shell to 3), treatYear = mapOf(Gift.National to 2026), seen = setOf(PetMove.Flip), grownTo = Stage.Adult), Species.Fish.first to Pet(Species.Fish, "Bubbles", savedAt = 6), PetId("Cat 2") to Pet(Species.Cat, "Momo", savedAt = 7)),
        gifts = linkedMapOf(Gift.Bell to 2, Gift.Christmas to 1),
        treatYear = mapOf(Gift.Christmas to 2026),
        widgetPet = mapOf(4 to Species.Cat.first),
        widgetStyle = mapOf(4 to WidgetStyle(frosted = true)),
    )

    private fun zip(name: String, text: String) = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { it.putNextEntry(ZipEntry(name)); it.write(text.encodeToByteArray()); it.closeEntry() }
    }.toByteArray()

    private fun read(bytes: ByteArray) = ZipBackup.read(ByteArrayInputStream(bytes))
    private fun problem(bytes: ByteArray) = assertThrows(BackupProblem::class.java) { read(bytes) }.message.orEmpty()

    @Test fun whatWasExportedComesBackAndTheWidgetsHereStay() {
        val out = ByteArrayOutputStream()
        ZipBackup.write(state, 10, out)
        val here = AppState(pets = mapOf(Species.Dog.first to Pet(Species.Dog, "Bo")), widgetPet = mapOf(7 to Species.Dog.first))
        assertEquals(state.copy(widgetPet = here.widgetPet, widgetStyle = here.widgetStyle), read(out.toByteArray()).over(here))
    }

    /** purr-widgets-backup.zip was exported by Purr Widgets' own code, with stocks, places and a photo beside the pets. */
    @Test fun petsMoveOverFromPurrWidgets() {
        val backup = javaClass.getResourceAsStream("/purr-widgets-backup.zip")!!.use { ZipBackup.read(it) }
        val after = backup.over(AppState())
        assertEquals(setOf(Species.Cat.first, Species.Dog.first, Species.Marimo.first, Species.Fish.first), after.pets.keys)
        val cat = after.pets.getValue(Species.Cat.first)
        assertEquals("Mimi", cat.name)
        assertEquals(9, cat.careDays)
        assertEquals(listOf("2026-12-20"), cat.goodDays)
        assertEquals(PetMove.Heart, cat.lastMove)
        assertEquals(listOf(Gift.Bell to 2, Gift.Christmas to 1), after.gifts.toList())
        assertEquals(mapOf(Gift.Christmas to 2026), after.treatYear)
        // Its album was shared, so the pets' own galleries start empty.
        assertEquals(emptyMap<Gift, Int>(), cat.gifts)
        assertEquals(ThemeMode.Dark, after.themeMode)
    }

    /** Written the way Purr Pet 1.0.0 did, before pets had galleries. */
    @Test fun aBackupFromTheFirstVersionStillReads() {
        val after = read(zip("purrpet-backup.json", """{"version":1,"madeAt":1,"themeMode":"Light","pets":{"Dog":{"species":"Dog","name":"Bo","careDays":4,"lastMove":"Run"}},"gifts":{"Bell":2},"treatYear":{"Christmas":2026}}""")).over(AppState())
        assertEquals(Pet(Species.Dog, "Bo", careDays = 4, lastMove = PetMove.Run), after.pets.getValue(Species.Dog.first))
        assertEquals(mapOf(Gift.Bell to 2), after.gifts)
    }

    @Test fun onlyTheFilesOfItsOwnCoversAreTaken() {
        val folder = temp.newFolder()
        val bytes = ByteArrayOutputStream().also { out ->
            ZipOutputStream(out).use { zip ->
                fun put(name: String, text: String) { zip.putNextEntry(ZipEntry(name)); zip.write(text.encodeToByteArray()); zip.closeEntry() }
                put("purrpet-backup.json", """{"version":3,"madeAt":1,"homeCovers":{"covers":[{"id":"cover_1"},{"id":"../out"}]}}""")
                put("covers/cover_1.jpg", "yes")
                put("covers/cover_2.jpg", "not listed")
                put("covers/../out.jpg", "outside")
                put("covers/cover_1.txt", "not a picture")
            }
        }.toByteArray()
        assertEquals(2, ZipBackup.read(ByteArrayInputStream(bytes), folder).homeCovers!!.covers.size)
        assertEquals(listOf("cover_1.jpg"), folder.listFiles()!!.map { it.name })
        assertEquals("yes", File(folder, "cover_1.jpg").readText())
    }

    @Test fun aFileWithoutPetsIsRefusedSoItWipesNothing() {
        assertEquals("There are no pets in this backup file.", problem(zip("purrlook-backup.json", """{"install":"a","madeAt":1}""")))
    }

    @Test fun otherFilesAreRefusedWithAReason() {
        assertEquals("This isn't a backup file from Purr Pet or Purr Widgets.", problem(zip("notes.txt", "hello")))
        assertEquals("This isn't a backup file from Purr Pet or Purr Widgets.", problem("not a zip".encodeToByteArray()))
        assertEquals("This version of Purr Pet can't read the backup. Update Purr Pet and try again.", problem(zip("purrpet-backup.json", "{")))
        assertEquals("The backup was made by a newer version of Purr Pet. Update Purr Pet and try again.", problem(zip("purrpet-backup.json", """{"version":4,"madeAt":1}""")))
    }
}
