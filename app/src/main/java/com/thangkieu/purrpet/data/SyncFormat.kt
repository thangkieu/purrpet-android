package com.thangkieu.purrpet.data

import com.thangkieu.purrpet.core.SyncState
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** The file each phone keeps in Drive for the others to read. */
object SyncFormat {
    private const val APP = "purrpet"
    /** Raise this when an older Purr Pet could no longer read the file correctly. New pets, gifts and moves are noticed by themselves. */
    private const val FORMAT = 1
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Serializable
    private data class File(val app: String, val format: Int, val state: SyncState)

    sealed interface Read {
        data class Good(val state: SyncState) : Read
        /** It's from a newer Purr Pet. */
        data object Newer : Read
        data object Damaged : Read
    }

    /** The same state always gives the same text, so a phone can tell when it has nothing new to send. */
    fun write(s: SyncState): String {
        val sorted = SyncState(s.pets.toSortedMap().mapValues { (_, p) -> p.copy(marks = p.marks.toSortedMap()) }, s.shelf.toSortedMap(), s.gone.toSortedMap())
        return json.encodeToString(File.serializer(), File(APP, FORMAT, sorted))
    }

    fun read(text: String): Read = runCatching {
        val root = json.parseToJsonElement(text).jsonObject
        if (root.getValue("app").jsonPrimitive.content != APP) return Read.Damaged
        if (root.getValue("format").jsonPrimitive.int > FORMAT) return Read.Newer
        val state = json.decodeFromJsonElement(File.serializer(), root).state
        if (state.hasNewThings()) return Read.Newer
        state.check()
        Read.Good(state)
    }.getOrDefault(Read.Damaged)
}
