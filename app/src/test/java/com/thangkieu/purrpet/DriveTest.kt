package com.thangkieu.purrpet

import com.thangkieu.purrpet.core.AppState
import com.thangkieu.purrpet.core.Backup
import com.thangkieu.purrpet.core.Care
import com.thangkieu.purrpet.core.Gift
import com.thangkieu.purrpet.core.Pet
import com.thangkieu.purrpet.core.PetId
import com.thangkieu.purrpet.core.PetMove
import com.thangkieu.purrpet.core.SavedCover
import com.thangkieu.purrpet.core.SavedCovers
import com.thangkieu.purrpet.core.Species
import com.thangkieu.purrpet.core.markedSince
import com.thangkieu.purrpet.core.prepared
import com.thangkieu.purrpet.core.syncState
import com.thangkieu.purrpet.data.Access
import com.thangkieu.purrpet.data.BackupProblem
import com.thangkieu.purrpet.data.CoverKeeper
import com.thangkieu.purrpet.data.DriveApi
import com.thangkieu.purrpet.data.DriveAuth
import com.thangkieu.purrpet.data.DriveEngine
import com.thangkieu.purrpet.data.DriveFile
import com.thangkieu.purrpet.data.DriveState
import com.thangkieu.purrpet.data.GoBack
import com.thangkieu.purrpet.data.Kept
import com.thangkieu.purrpet.data.ZipBackup
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.ZoneId

/** Backup, restore and sync from start to end, with a few pretend phones sharing one stand-in for Google Drive. */
class DriveTest {
    @get:Rule val temp = TemporaryFolder()
    private val drive = FakeDrive()
    private var now = 1_790_000_000_000L
    private val cat = Species.Cat.first

    private class InMemory<T>(var value: T) : Kept<T> {
        override suspend fun get() = value
        override suspend fun update(change: (T) -> T) = change(value).also { value = it }
    }

    private class CoverFolder(val folder: File) : CoverKeeper {
        var now = SavedCovers()
        fun add(id: String, picture: String, video: String? = null) {
            File(folder, "$id.jpg").writeText(picture)
            video?.let { File(folder, "$id.cover.mp4").writeText(it) }
            now = now.copy(covers = now.covers + SavedCover(id, zoom = 2f), showing = id)
        }
        override suspend fun saved() = now
        override fun filesOf(id: String) = CoverKeeper.namesOf(id).map { File(folder, it) }.filter { it.exists() }
        override fun bringIn(id: String, from: File) = CoverKeeper.namesOf(id).map { File(from, it) }.filter { it.exists() }.forEach { it.copyTo(File(folder, it.name), true) }
        override suspend fun show(covers: SavedCovers) { now = covers }
    }

    private inner class Phone(val name: String = "Phone") : Access {
        val app = InMemory(AppState())
        val own = InMemory(DriveState())
        var token = "good"
        var answer: DriveAuth? = null
        val copies = GoBack(temp.newFolder())
        val covers = CoverFolder(temp.newFolder())
        val scratch = temp.newFolder()
        val engine = DriveEngine(app, own, this, copies, covers, scratch, { name }, { now }) { DriveApi(it, drive::open) }

        override suspend fun authorize(email: String?, pick: Boolean) = answer ?: DriveAuth.Token(token)
        override suspend fun forget(token: String) { this.token = "good" }

        /** A change you make, as the app saves it. */
        suspend fun edit(change: (AppState) -> AppState) {
            now += 1_000
            app.update { st -> st.prepared(now).let { change(it).markedSince(it, now) } }
        }
        suspend fun add(name: String, species: Species = Species.Cat) = edit { it.withNew(species, name, now) }
        suspend fun rename(from: String, to: String) = edit { st -> st.renamed(st.pets.entries.single { it.value.name == from }.key, to) }
        suspend fun remove(name: String) = edit { st -> st.without(st.pets.entries.single { it.value.name == name }.key) }
        fun names() = app.value.pets.values.map { it.name }.sorted()
        fun copy() = Backup.of(app.value, now)
        suspend fun connect() = engine.connect("good")
        suspend fun sync(): String? { now += 1_000; return engine.sync() }
        suspend fun backUp(): String? { now += 1_000; return engine.backUp("good") }
        suspend fun backups() = engine.backups("good")
        suspend fun goBack() = engine.goBack(copies.newest()!!)
    }

    private fun agree(vararg phones: Phone) = assertEquals(1, phones.map { it.app.value.syncState() }.toSet().size)

    @Test fun threePhonesEndUpWithTheSamePets() = runBlocking {
        val (a, b, empty) = List(3) { Phone() }
        a.add("Mimi")
        b.add("Bo", Species.Dog)
        assertNull(a.connect())
        assertNull(b.connect())
        assertNull(empty.connect())
        assertNull(a.sync())
        assertEquals(listOf("Bo", "Mimi"), empty.names())
        agree(a, b, empty)
        // Each writes only its own file, and an empty phone makes no backup.
        assertEquals(3, drive.syncFiles.size)
        assertEquals(2, drive.backups.size)
        assertEquals("me@example.com", empty.own.value.email)

        empty.edit { st -> st.withPet(st.pets.entries.single { it.value.name == "Mimi" }.key) { it.copy(lastMove = PetMove.Flip).care(Care.Feed, now, ZoneId.of("Asia/Singapore")) } }
        b.remove("Bo")
        listOf(empty, b, a, empty, b).forEach { assertNull(it.sync()) }
        assertEquals(listOf("Mimi"), empty.names())
        assertTrue(a.app.value.pets.values.single().fedOnDay)
        agree(a, b, empty)
    }

    @Test fun nothingNewSendsNothing() = runBlocking {
        val (a, b) = List(2) { Phone() }
        a.add("Mimi")
        a.connect(); b.connect(); a.sync(); b.sync()
        // Any upload would now fail.
        drive.failUploads = 500
        assertNull(a.sync())
        assertNull(b.sync())
        assertNull(a.sync())
    }

    @Test fun anotherPhonesBackupsNeverPushOutYours() = runBlocking {
        val full = Phone("Thang's phone")
        full.add("Mimi"); full.add("Momo"); full.add("Bo", Species.Dog)
        assertNull(full.backUp())
        val other = Phone("Tablet")
        other.add("Only one")
        repeat(7) { assertNull(other.backUp()) }
        assertEquals(listOf(1, 1, 1, 1, 1, 3), other.backups().map { it.pets })
        assertEquals(listOf(true, true, true, true, true, false), other.backups().map { it.here })
        assertEquals("Thang's phone", other.backups().last().device)
        assertEquals(DriveApi.KEEP, other.own.value.copies)
    }

    @Test fun aFailedUploadDeletesNothing() = runBlocking {
        val a = Phone()
        a.add("Mimi")
        repeat(5) { assertNull(a.backUp()) }
        val before = drive.files.keys.toList()
        drive.failUploads = 507
        assertTrue("507" in a.backUp()!!)
        assertEquals(before, drive.files.keys.toList())
    }

    @Test fun theWeeklyBackupWaitsAWeekAndSkipsAnEmptyApp() = runBlocking {
        val a = Phone()
        assertNull(a.connect())
        a.engine.weeklyIfDue()
        assertEquals(0, drive.backups.size)
        assertEquals(0, a.own.value.fails)
        a.add("Mimi")
        a.engine.weeklyIfDue()
        assertEquals(1, drive.backups.size)
        now += DriveEngine.WEEK_MS - 1
        a.engine.weeklyIfDue()
        assertEquals(1, drive.backups.size)
        now += 1
        a.answer = DriveAuth.Failed("no")
        a.engine.weeklyIfDue()
        a.engine.weeklyIfDue()
        assertEquals(2, a.own.value.fails)
        a.answer = null
        a.engine.weeklyIfDue()
        assertEquals(2 to 0, drive.backups.size to a.own.value.fails)
        now += DriveEngine.WEEK_MS
        a.engine.setWeekly(false)
        a.engine.weeklyIfDue()
        assertEquals(2, drive.backups.size)
    }

    @Test fun aBackupRestoresOnANewPhoneWithEverythingInIt() = runBlocking {
        val a = Phone()
        a.edit { it.copy(gifts = mapOf(Gift.Crane to 2)) }
        a.add("Mimi")
        a.edit { st -> st.withPet(cat) { it.copy(gifts = linkedMapOf(Gift.Shell to 1, Gift.Bell to 3), careDays = 15) } }
        assertNull(a.backUp())
        val b = Phone()
        val file = b.backups().single()
        assertEquals(6, file.gifts)
        val backup = b.engine.read("good", file)
        assertEquals(6, backup.giftCount)
        b.engine.restore(backup)
        assertEquals(a.app.value, b.app.value)
    }

    @Test fun coversComeAlongInABackupAndGoBackWithTheRest() = runBlocking {
        val a = Phone()
        a.add("Mimi")
        // More than Drive takes in one go, and than fits in one read.
        val film = "film".repeat(1_500_000)
        a.covers.add("cover_1", "photo")
        a.covers.add("cover_2", "still", film)
        a.covers.now = a.covers.now.copy(dim = .3f, matchColours = false)
        assertNull(a.backUp())

        val b = Phone()
        b.add("Bo", Species.Dog)
        b.covers.add("cover_9", "mine")
        val media = temp.newFolder()
        val backup = b.engine.read("good", b.backups().single(), media)
        // Nothing has changed until you say yes.
        assertEquals(listOf("cover_9"), b.covers.now.covers.map { it.id })
        b.engine.restore(backup, media)
        assertEquals(a.covers.now, b.covers.now)
        assertEquals(film, File(b.covers.folder, "cover_2.cover.mp4").readText())
        assertEquals("photo", File(b.covers.folder, "cover_1.jpg").readText())
        assertEquals(setOf("cover_9"), b.copies.covers())
        b.goBack()
        assertEquals(listOf("cover_9"), b.covers.now.covers.map { it.id })
        assertEquals(listOf("Bo"), b.names())
        assertEquals(emptyList<File>(), (a.scratch.listFiles()!! + b.scratch.listFiles()!!).toList())
    }

    @Test fun aBackupFromBeforeCoversLeavesYoursAlone() = runBlocking {
        val a = Phone()
        a.covers.add("cover_1", "photo")
        a.engine.restore(javaClass.getResourceAsStream("/purr-widgets-backup.zip")!!.use { ZipBackup.read(it) })
        assertEquals(listOf("cover_1"), a.covers.now.covers.map { it.id })
    }

    @Test fun aFailedDownloadOrACoverThatWontFitChangesNothing() = runBlocking {
        val a = Phone()
        a.add("Mimi")
        a.covers.add("cover_1", "photo")
        a.backUp()
        val media = temp.newFolder()
        val backup = a.engine.read("good", a.backups().single(), media)
        a.rename("Mimi", "Miu")
        a.covers.folder.deleteRecursively()
        a.covers.folder.writeText("in the way")
        assertTrue(runCatching { a.engine.restore(backup, media) }.isFailure)
        assertEquals(listOf("Miu"), a.names())
        assertNull(a.copies.newest())
        drive.offline = true
        assertTrue(runCatching { a.engine.read("good", DriveFile("file2", "x", 0, null, null, null, true), media) }.isFailure)
        assertEquals(emptyList<File>(), a.scratch.listFiles()!!.toList())
    }

    @Test fun restoringWithSyncOnChangesTheOtherPhonesToo() = runBlocking {
        val (a, b) = List(2) { Phone() }
        a.add("Mimi")
        a.connect(); b.connect()
        val old = a.copy()
        a.rename("Mimi", "Miu")
        a.add("Extra")
        a.edit { st -> st.withPet(cat) { it.copy(gifts = mapOf(Gift.Bell to 1)) } }
        a.sync(); b.sync()
        assertEquals(listOf("Extra", "Miu"), b.names())
        now += 1_000
        a.engine.restore(old)
        assertNull(a.sync()); assertNull(b.sync()); assertNull(a.sync())
        assertEquals(listOf("Mimi"), a.names())
        assertEquals(listOf("Mimi"), b.names())
        assertEquals(emptyMap<Gift, Int>(), b.app.value.pets.getValue(cat).gifts)
        agree(a, b)
        // And going back brings them all back, on both.
        now += 1_000
        a.goBack()
        a.sync(); b.sync(); a.sync()
        assertEquals(listOf("Extra", "Miu"), b.names())
        assertEquals(mapOf(Gift.Bell to 1), b.app.value.pets.getValue(cat).gifts)
        agree(a, b)
    }

    @Test fun anOldBackupRestoredWithSyncOffCatchesUpOnceSyncIsOn() = runBlocking {
        val (a, b) = List(2) { Phone() }
        a.add("Old")
        val backup = a.copy()
        a.connect(); b.connect()
        b.rename("Old", "New")
        b.add("Extra")
        b.sync(); a.sync()
        a.engine.syncOff()
        now += 1_000
        a.engine.restore(backup)
        assertEquals(listOf("Old"), a.names())
        assertNull(a.engine.syncOn("good"))
        b.sync()
        assertEquals(listOf("Extra", "New"), a.names())
        agree(a, b)
    }

    @Test fun goingBackTwiceUndoesTwoRestores() = runBlocking {
        val a = Phone()
        a.add("Mine")
        fun backupOf(name: String) = Backup(madeAt = 1, pets = mapOf(cat to Pet(Species.Cat, name, savedAt = 5)))
        a.engine.restore(backupOf("Wrong one"))
        a.engine.restore(backupOf("Another"))
        a.goBack()
        assertEquals(listOf("Wrong one"), a.names())
        a.goBack()
        assertEquals(listOf("Mine"), a.names())
        assertNull(a.copies.newest())
        repeat(8) { now += 1; a.engine.restore(backupOf("Pet $it")) }
        repeat(GoBack.KEEP) { a.goBack() }
        assertEquals(listOf("Pet 2"), a.names())
        assertNull(a.copies.newest())
    }

    @Test fun aWidgetFollowsItsPetIntoABackupFromAnotherPhone() = runBlocking {
        val (a, b) = List(2) { Phone() }
        a.add("Mimi"); b.add("Momo")
        a.connect(); b.connect(); a.sync()
        // On b, Mimi is the second cat. On a, she's the first.
        b.app.update { it.copy(widgetPet = mapOf(8 to PetId("Cat 2"))) }
        assertEquals("Mimi", b.app.value.petFor(8)?.name)
        b.engine.restore(a.copy())
        assertEquals("Mimi", b.app.value.petFor(8)?.name)
    }

    @Test fun aZipFromPurrWidgetsRestoresWithSyncOn() = runBlocking {
        val (a, b) = List(2) { Phone() }
        a.connect(); b.connect()
        a.engine.restore(javaClass.getResourceAsStream("/purr-widgets-backup.zip")!!.use { ZipBackup.read(it) })
        a.sync(); b.sync()
        assertEquals(4, b.names().size)
        assertEquals(mapOf(Gift.Bell to 2, Gift.Christmas to 1), b.app.value.gifts)
        agree(a, b)
    }

    @Test fun aDamagedSyncFileIsSaidAndPutRightByItsOwnPhone() = runBlocking {
        val (a, b, c) = List(3) { Phone() }
        a.add("From A")
        a.connect()
        val file = drive.syncFiles.single()
        c.add("From C")
        c.connect()
        file.body = file.body.copyOf(file.body.size / 2)
        // The other files still come in, and b's own still goes up.
        b.add("From B")
        val problem = b.connect()
        assertTrue(file.name in problem!!)
        assertEquals(problem, b.own.value.syncProblem)
        assertEquals(0L, b.own.value.syncedAt)
        assertTrue("From C" in b.names())
        assertEquals(3, drive.syncFiles.size)
        assertNotNull(b.sync())
        assertNull(a.sync())
        assertNull(b.sync())
        assertNull(b.own.value.syncProblem)
        assertEquals(listOf("From A", "From B", "From C"), b.names())
    }

    @Test fun aFileFromANewerPurrPetAsksForTheUpdate() = runBlocking {
        val (a, b) = List(2) { Phone() }
        a.add("Mimi")
        a.connect()
        drive.syncFiles.single().let { it.body = it.body.decodeToString().replace("\"format\":1", "\"format\":2").encodeToByteArray() }
        assertEquals(DriveEngine.NEWER, b.connect())
    }

    @Test fun aTokenThatRanOutIsReplacedAndBeingOfflineIsSaid() = runBlocking {
        val a = Phone()
        a.add("Mimi")
        a.connect()
        drive.stale += "old"
        a.token = "old"
        assertNull(a.sync())
        a.token = "old"
        assertNull(a.engine.backUp("old"))
        drive.offline = true
        assertTrue("connection" in a.sync()!!)
        assertTrue(runCatching { a.backups() }.exceptionOrNull() is BackupProblem)
        drive.offline = false
        assertNull(a.sync())
    }

    @Test fun disconnectingKeepsThePetsAndThePhonesNameInDrive() = runBlocking {
        val a = Phone()
        a.add("Mimi")
        a.connect()
        val device = a.own.value.device
        a.engine.disconnect()
        assertEquals(DriveState(device = device), a.own.value)
        assertEquals(listOf("Mimi"), a.names())
        a.add("Momo")
        assertNull(a.sync())
        assertFalse("Momo" in drive.syncFiles.single().body.decodeToString())
        assertNull(a.connect())
        assertEquals(1, drive.syncFiles.size)
    }

    @Test fun aLongPhoneNameFitsInItsLabel() {
        assertEquals("Thang's phone", DriveApi.labelFor("Thang's phone"))
        assertEquals("🐱".repeat(25), DriveApi.labelFor("🐱".repeat(60)))
    }
}
