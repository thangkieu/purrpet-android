package com.thangkieu.purrpet.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import com.thangkieu.purrpet.core.SavedCover
import com.thangkieu.purrpet.core.SavedCovers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import uk.purrspective.covers.AppCoverFiles
import uk.purrspective.covers.CoverChange
import uk.purrspective.covers.CoverController
import uk.purrspective.covers.CoverFiles
import uk.purrspective.covers.CoverState
import uk.purrspective.covers.CoverStore
import uk.purrspective.covers.CoverTap
import uk.purrspective.covers.HomeCover
import uk.purrspective.covers.HomeCoverStyle
import java.io.File
import java.io.IOException

/**
 * Your cover photos and videos, with the library the Purr apps share. Android's own backup leaves both the files and
 * the list out: it stops for the whole app above 25 MB, and a list without its pictures is no use. Purr Pet's own
 * backups have them.
 */
class Covers private constructor(context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val prefs: DataStore<Preferences> = PreferenceDataStoreFactory.create(ReplaceFileCorruptionHandler { emptyPreferences() }) {
        File(context.noBackupFilesDir, "covers.preferences_pb")
    }
    private val said = Channel<String>(4, BufferOverflow.DROP_OLDEST)
    private val stored = AppCoverFiles(context)
    private val goBack = Backups.goBack(context)
    private val store = CoverStore(prefs)

    /** Short messages, such as "Cover added". */
    val messages: Flow<String> = said.receiveAsFlow()
    val state: Flow<CoverState> = store.state

    val files: CoverFiles = object : CoverFiles by stored {
        // Going back to before a restore may still need it. Once nothing does, it goes the next time Purr Pet starts.
        override fun delete(id: String) {
            if (id !in goBack.covers()) stored.delete(id)
        }
    }
    val controller = CoverController(context, scope, store, files, onMessage = { said.trySend(it) })

    /** The colour the cover on show gives the app, kept so every screen opens in it. Null for Purr Pet's own violet. */
    val seed: Flow<Int?> = prefs.data.map { it[SEED] }.distinctUntilChanged()

    suspend fun setSeed(seed: Int?) {
        if (this.seed.first() == seed) return
        prefs.edit { if (seed == null) it.remove(SEED) else it[SEED] = seed }
    }

    private val keeper = object : CoverKeeper {
        override suspend fun saved(): SavedCovers = state.first().let { s ->
            SavedCovers(
                s.covers.filter { files.still(it.id).exists() }.map { SavedCover(it.id, it.alignX, it.alignY, it.zoom) },
                s.showing?.id, s.change.name, s.style.dim, s.style.blur, s.style.matchColours, s.style.tap.name,
            )
        }

        override fun filesOf(id: String) = listOf(files.still(id), files.video(id)).filter { it.exists() }

        override fun bringIn(id: String, from: File) {
            CoverKeeper.namesOf(id).zip(listOf(files.still(id), files.video(id))).forEach { (name, to) ->
                val file = File(from, name)
                if (!file.exists()) return@forEach
                // Whole or not at all, also when the phone runs out of space.
                val part = File(to.path + ".part")
                try {
                    file.copyTo(part, overwrite = true)
                    if (!part.renameTo(to)) throw IOException("Couldn't keep $name")
                } finally {
                    part.delete()
                }
            }
        }

        override suspend fun show(covers: SavedCovers) {
            val here = covers.covers.filter { CoverKeeper.namesOf(it.id).isNotEmpty() && files.still(it.id).exists() }
            // A list whose pictures are all gone would only take away the covers you have.
            if (here.isEmpty() && covers.covers.isNotEmpty()) return
            store.restore(
                here.map { HomeCover(it.id, it.x, it.y, it.zoom) }, replace = true, showingId = covers.showing,
                mode = CoverChange.fromRaw(covers.change),
                style = HomeCoverStyle(covers.dim, covers.blur, covers.matchColours, CoverTap.fromRaw(covers.tap)),
                nowMs = System.currentTimeMillis(),
            )
        }
    }

    init {
        // Files that neither a cover nor a copy to go back to needs any more.
        scope.launch(Dispatchers.IO) { stored.deleteLeftovers(state.first().covers.map { it.id }.toSet() + goBack.covers()) }
    }

    companion object {
        private val SEED = intPreferencesKey("cover_seed")

        @Volatile private var made: Covers? = null

        fun of(context: Context): Covers = made ?: synchronized(this) { made ?: Covers(context.applicationContext).also { made = it } }

        fun keeper(context: Context): CoverKeeper = of(context).keeper
    }
}
