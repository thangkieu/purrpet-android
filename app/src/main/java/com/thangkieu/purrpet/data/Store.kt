package com.thangkieu.purrpet.data

import android.content.Context
import androidx.datastore.core.CorruptionException
import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.Serializer
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.dataStore
import com.thangkieu.purrpet.core.AppState
import com.thangkieu.purrpet.core.markedSince
import com.thangkieu.purrpet.core.prepared
import com.thangkieu.purrpet.core.syncState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.File
import java.io.InputStream
import java.io.OutputStream

private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

private class JsonFile<T>(private val kind: KSerializer<T>, override val defaultValue: T, private val what: String) : Serializer<T> {
    override suspend fun readFrom(input: InputStream): T = try {
        json.decodeFromString(kind, input.readBytes().decodeToString())
    } catch (e: SerializationException) {
        throw CorruptionException("Couldn't read $what", e)
    } catch (e: IllegalArgumentException) {
        throw CorruptionException("Couldn't read $what", e)
    }

    override suspend fun writeTo(t: T, output: OutputStream) {
        output.write(json.encodeToString(kind, t).encodeToByteArray())
    }
}

private val Context.appStore: DataStore<AppState> by dataStore("purrpet.json", JsonFile(AppState.serializer(), AppState(), "Purr Pet's saved pets"))

/** Something kept on the phone that changes one step at a time. */
interface Kept<T> {
    suspend fun get(): T
    suspend fun update(change: (T) -> T): T
}

private class InStore<T>(private val store: DataStore<T>) : Kept<T> {
    override suspend fun get() = store.data.first()
    override suspend fun update(change: (T) -> T) = store.updateData { change(it) }
}

/** One place for Purr Pet's pets and settings, shared by the app and its widgets. */
object Store {
    fun data(context: Context): Flow<AppState> = context.applicationContext.appStore.data

    suspend fun get(context: Context): AppState = data(context).first()

    /** A change made on this phone. It's marked with the time, and goes to your other phones if sync is on. */
    suspend fun update(context: Context, change: (AppState) -> AppState): AppState {
        var changed = false
        val state = context.applicationContext.appStore.updateData { saved ->
            val now = System.currentTimeMillis()
            val before = saved.prepared(now)
            change(before).markedSince(before, now).also { changed = it.syncState() != before.syncState() }
        }
        if (changed && DriveStore.get(context).sync) DriveWorker.soon(context)
        return state
    }

    /** The store as it is, for sync and restore, which bring times of their own. */
    fun raw(context: Context): Kept<AppState> = InStore(context.applicationContext.appStore)
}

/** What this phone remembers about Drive. Android's own backup leaves it out, so a new phone gets a name and a sync file of its own. */
object DriveStore {
    @Volatile private var store: DataStore<DriveState>? = null

    private fun of(context: Context): DataStore<DriveState> = store ?: synchronized(this) {
        store ?: DataStoreFactory.create(
            JsonFile(DriveState.serializer(), DriveState(), "the Drive settings"),
            // Nothing in it is worth more than a working app: you connect again.
            ReplaceFileCorruptionHandler { DriveState() },
        ) { File(context.applicationContext.noBackupFilesDir, "drive.json") }.also { store = it }
    }

    fun data(context: Context): Flow<DriveState> = of(context).data
    suspend fun get(context: Context): DriveState = data(context).first()
    fun kept(context: Context): Kept<DriveState> = InStore(of(context))
}
