package com.thangkieu.purrpet

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.put
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import java.security.MessageDigest
import java.time.Instant

/** Stands in for Google Drive: answers the requests Purr Pet makes, and keeps the files in memory. */
class FakeDrive {
    class Stored(val id: String, val about: JsonObject, var body: ByteArray, val at: Long) {
        val name get() = about.getValue("name").jsonPrimitive.content
        val isFolder get() = about.getValue("mimeType").jsonPrimitive.content.endsWith(".folder")
        fun label(key: String) = about["appProperties"]?.jsonObject?.get(key)?.jsonPrimitive?.content
    }

    val files = linkedMapOf<String, Stored>()
    val syncFiles get() = files.values.filter { it.label("kind") == "purrpet-sync" }
    val backups get() = files.values.filter { it.label("kind") == "backup" }
    /** Tokens Google no longer takes. */
    val stale = mutableSetOf<String>()
    var offline = false
    /** Uploads answer with this instead. */
    var failUploads: Int? = null
    private var count = 0
    /** Uploads that were announced and whose file is still to come, by session. */
    private val coming = mutableMapOf<String, JsonObject>()

    fun open(url: URL): HttpURLConnection = Request(url)

    private fun keep(about: JsonObject, body: ByteArray): ByteArray {
        val id = "file${++count}"
        files[id] = Stored(id, about, body, count.toLong())
        return buildJsonObject { put("id", id) }.toString().encodeToByteArray()
    }

    private fun describe(f: Stored) = buildJsonObject {
        f.about.forEach { (k, v) -> put(k, v) }
        put("id", f.id)
        put("createdTime", Instant.ofEpochSecond(f.at).toString())
        put("md5Checksum", MessageDigest.getInstance("MD5").digest(f.body).joinToString("") { "%02x".format(it) })
    }

    private fun find(url: String): ByteArray {
        val q = URLDecoder.decode(url.substringAfter("q=").substringBefore('&'), "UTF-8")
        val found = files.values.filter { f ->
            when {
                "key='kind'" in q -> f.label("kind") == q.substringAfter("value='").substringBefore("'")
                "in parents" in q -> !f.isFolder && f.about["parents"]?.jsonArray?.first()?.jsonPrimitive?.content == q.split("'")[1]
                else -> f.isFolder && f.name == q.split("'")[1]
            }
        }.sortedBy { if ("desc" in url) -it.at else it.at }
        // A page at a time, as Drive does.
        val from = url.substringAfter("pageToken=", "0").toInt()
        return buildJsonObject {
            put("files", JsonArray(found.drop(from).take(PAGE).map(::describe)))
            if (from + PAGE < found.size) put("nextPageToken", "${from + PAGE}")
        }.toString().encodeToByteArray()
    }

    private inner class Request(url: URL) : HttpURLConnection(url) {
        private val sent = ByteArrayOutputStream()
        private var type: String? = null
        private var token = ""
        private var patch = false
        private var address: String? = null
        private val answer: Pair<Int, ByteArray> by lazy { answer() }

        // Java hides the Authorization header from subclasses, so catch it here.
        override fun setRequestProperty(key: String, value: String?) {
            when (key) {
                "Authorization" -> token = value!!.removePrefix("Bearer ")
                "Content-Type" -> type = value
                "X-HTTP-Method-Override" -> patch = value == "PATCH"
            }
        }

        private fun answer(): Pair<Int, ByteArray> {
            if (offline) throw IOException("offline")
            if (token in stale) return 401 to ByteArray(0)
            val u = url.toString()
            val id = url.path.substringAfterLast('/')
            val body = sent.toByteArray()
            if ("/upload/" in u) failUploads?.let { return it to ByteArray(0) }
            if (requestMethod == "PUT") return 200 to keep(coming.remove(u.substringAfter("session="))!!, body)
            if (requestMethod != "POST" && id != "files" && "about" != id && id !in files) return 404 to ByteArray(0)
            return 200 to when {
                requestMethod == "DELETE" -> { files.remove(id); ByteArray(0) }
                "uploadType=resumable" in u -> {
                    val session = "${++count}"
                    coming[session] = Json.parseToJsonElement(body.decodeToString()).jsonObject
                    address = "https://www.googleapis.com/upload/drive/v3/files?session=$session"
                    ByteArray(0)
                }
                "uploadType=multipart" in u -> multipart(body, type!!.substringAfter("boundary="))
                "uploadType=media" in u -> { check(patch); files.getValue(id).body = body; "{}".encodeToByteArray() }
                "alt=media" in u -> files.getValue(id).body
                requestMethod == "POST" -> keep(Json.parseToJsonElement(body.decodeToString()).jsonObject, ByteArray(0))
                id == "about" -> """{"user":{"emailAddress":"me@example.com"}}""".encodeToByteArray()
                else -> find(u)
            }
        }

        private fun multipart(body: ByteArray, edge: String): ByteArray {
            // One byte a letter, so a zip comes through whole.
            val parts = body.toString(Charsets.ISO_8859_1).split("--$edge").drop(1).dropLast(1).map { it.substringAfter("\r\n\r\n").removeSuffix("\r\n") }
            check(parts.size == 2)
            return keep(Json.parseToJsonElement(parts[0].toByteArray(Charsets.ISO_8859_1).decodeToString()).jsonObject, parts[1].toByteArray(Charsets.ISO_8859_1))
        }

        override fun getOutputStream() = sent
        override fun getResponseCode(): Int = answer.first
        override fun getInputStream() = ByteArrayInputStream(answer.second)
        override fun getHeaderField(name: String?) = if (name == "Location") address else null
        override fun connect() {}
        override fun disconnect() {}
        override fun usingProxy() = false
    }

    private companion object {
        const val PAGE = 4
    }
}
