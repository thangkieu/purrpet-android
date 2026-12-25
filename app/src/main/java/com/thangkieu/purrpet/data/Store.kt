package com.thangkieu.purrpet.data

import android.content.Context
import androidx.datastore.core.CorruptionException
import androidx.datastore.core.DataStore
import androidx.datastore.core.Serializer
import androidx.datastore.dataStore
import com.thangkieu.purrpet.core.AppState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.InputStream
import java.io.OutputStream

private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

private object AppStateSerializer : Serializer<AppState> {
    override val defaultValue = AppState()

    override suspend fun readFrom(input: InputStream): AppState = try {
        json.decodeFromString(AppState.serializer(), input.readBytes().decodeToString())
    } catch (e: SerializationException) {
        throw CorruptionException("Couldn't read Purr Pet's saved pets", e)
    } catch (e: IllegalArgumentException) {
        throw CorruptionException("Couldn't read Purr Pet's saved pets", e)
    }

    override suspend fun writeTo(t: AppState, output: OutputStream) {
        output.write(json.encodeToString(AppState.serializer(), t).encodeToByteArray())
    }
}

private val Context.appStore: DataStore<AppState> by dataStore("purrpet.json", AppStateSerializer)

/** One place for Purr Pet's pets and settings, shared by the app and its widgets. */
object Store {
    fun data(context: Context): Flow<AppState> = context.applicationContext.appStore.data

    suspend fun get(context: Context): AppState = data(context).first()

    suspend fun update(context: Context, change: (AppState) -> AppState): AppState =
        context.applicationContext.appStore.updateData { change(it) }
}
