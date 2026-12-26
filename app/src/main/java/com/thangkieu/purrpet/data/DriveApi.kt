package com.thangkieu.purrpet.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.Instant
import java.util.UUID

/** One backup in Drive. The counts and the device are labels Purr Pet put on it. [here] means this phone made it. */
data class DriveFile(val id: String, val name: String, val createdAt: Long, val pets: Int?, val gifts: Int?, val device: String?, val here: Boolean)

/** One phone's sync file. [md5] changes whenever that phone sends something new. */
data class SyncFile(val id: String, val name: String, val device: String, val md5: String?)

class DriveError(val code: Int) : IOException("Drive answered $code")

/**
 * The files Purr Pet keeps in your Google Drive. It asks only for drive.file, so it can see the folder and files it made
 * and nothing else. Everything goes straight from the phone to Google. Each call waits for the answer.
 */
class DriveApi(private val token: String, private val open: (URL) -> HttpURLConnection = { it.openConnection() as HttpURLConnection }) {
    /** The email of the Google account, to show in Settings. Null if Google doesn't say. */
    fun email(): String? = runCatching { ask("GET", "$API/about?fields=user(emailAddress)").getValue("user").jsonObject.text("emailAddress") }.getOrNull()

    /** Finds the folder Purr Pet made before, or makes it. */
    fun folder(): String {
        search("name = '$FOLDER' and mimeType = '$FOLDER_TYPE' and trashed = false", "createdTime", "id").firstOrNull()?.let { return it.text("id")!! }
        val folder = buildJsonObject { put("name", FOLDER); put("mimeType", FOLDER_TYPE) }
        return ask("POST", "$API/files?fields=id", folder.toString().encodeToByteArray(), JSON).text("id")!!
    }

    /** Saves one backup. Only once it's there, the oldest from this [device] go, so its last five stay. Returns how many it has. */
    fun upload(name: String, zip: File, pets: Int, gifts: Int, device: String, deviceName: String): Int {
        val folder = folder()
        val about = about(folder, name, ZIP, mapOf("kind" to "backup", "pets" to "$pets", "gifts" to "$gifts", "device" to device, "deviceName" to labelFor(deviceName)))
        // The usual way takes at most 5 MB, and covers go past that. So the first call says what's coming and gets an
        // address for it, and the second sends the file there.
        val start = about.toString().encodeToByteArray()
        val coming = mapOf("X-Upload-Content-Type" to ZIP, "X-Upload-Content-Length" to "${zip.length()}")
        val address = exchange("POST", "$UPLOAD?uploadType=resumable&fields=id", JSON, start.size.toLong(), coming, send = { it.write(start) }) {
            it.getHeaderField("Location") ?: throw IOException("Drive gave no address for the file")
        }
        exchange("PUT", address, ZIP, zip.length(), wait = 120_000, send = { out -> zip.inputStream().use { it.copyTo(out) } }) {}
        // Another phone's may be the very copy you need, so those are left alone.
        val mine = backups(device, folder).filter { it.here }
        mine.drop(KEEP).forEach { runCatching { call("DELETE", "$API/files/${it.id}") } }
        return minOf(mine.size, KEEP)
    }

    /** The backups from all your phones, newest first. [device] is this one. */
    fun backups(device: String, folder: String = folder()): List<DriveFile> =
        search("'$folder' in parents and trashed = false and mimeType != '$FOLDER_TYPE'", "createdTime desc", "id,name,createdTime,appProperties").map { f ->
            val labels = f["appProperties"]?.jsonObject ?: JsonObject(emptyMap())
            DriveFile(
                f.text("id")!!, f.text("name").orEmpty(),
                runCatching { Instant.parse(f.text("createdTime")).toEpochMilli() }.getOrDefault(0),
                labels.text("pets")?.toIntOrNull(), labels.text("gifts")?.toIntOrNull(), labels.text("deviceName"), labels.text("device") == device,
            )
        }.filter { ZipBackup.isBackup(it.name) }

    /** Every phone's sync file, wherever in Drive you moved it. */
    fun syncFiles(): List<SyncFile> =
        search("appProperties has { key='kind' and value='$SYNC' } and trashed = false", "createdTime", "id,name,md5Checksum,appProperties").map { f ->
            SyncFile(f.text("id")!!, f.text("name").orEmpty(), f["appProperties"]?.jsonObject?.text("device").orEmpty(), f.text("md5Checksum"))
        }

    /** Writes this phone's sync file: over [id], or a new one when it has none yet. */
    fun saveSyncFile(id: String?, device: String, text: String) {
        // Java's own HTTP can't send PATCH, so a header says it, as Google allows.
        if (id != null) call("POST", "$UPLOAD/$id?uploadType=media&fields=id", text.encodeToByteArray(), JSON, patch = true)
        else create(folder(), "purrpet-sync-${device.take(8)}.json", "application/json", text.encodeToByteArray(), mapOf("kind" to SYNC, "device" to device))
    }

    fun read(id: String): ByteArray = call("GET", "$API/files/$id?alt=media")

    fun download(id: String, to: File) = exchange("GET", "$API/files/$id?alt=media") { c ->
        c.inputStream.use { from -> to.outputStream().use { from.copyTo(it) } }
    }

    private fun about(folder: String, name: String, type: String, labels: Map<String, String>) = buildJsonObject {
        put("name", name)
        put("mimeType", type)
        put("parents", buildJsonArray { add(folder) })
        put("appProperties", buildJsonObject { put("app", "purrpet"); labels.forEach { (k, v) -> put(k, v) } })
    }

    private fun create(folder: String, name: String, type: String, content: ByteArray, labels: Map<String, String>) {
        val about = about(folder, name, type, labels)
        val edge = "purrpet-${UUID.randomUUID()}"
        val body = ByteArrayOutputStream().apply {
            write("--$edge\r\nContent-Type: $JSON\r\n\r\n$about\r\n--$edge\r\nContent-Type: $type\r\n\r\n".encodeToByteArray())
            write(content)
            write("\r\n--$edge--\r\n".encodeToByteArray())
        }.toByteArray()
        call("POST", "$UPLOAD?uploadType=multipart&fields=id", body, "multipart/related; boundary=$edge")
    }

    /** Every file that fits, also when Drive needs several answers for them. */
    private fun search(query: String, order: String, fields: String): List<JsonObject> {
        val found = mutableListOf<JsonObject>()
        var page: String? = null
        do {
            val next = page?.let { "&pageToken=${enc(it)}" }.orEmpty()
            val answer = ask("GET", "$API/files?q=${enc(query)}&orderBy=${enc(order)}&pageSize=100&spaces=drive&fields=nextPageToken,files($fields)$next")
            answer.getValue("files").jsonArray.mapTo(found) { it.jsonObject }
            page = answer.text("nextPageToken")
        } while (page != null)
        return found
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")
    private fun JsonObject.text(key: String): String? = this[key]?.jsonPrimitive?.contentOrNull?.ifBlank { null }

    private fun ask(method: String, url: String, body: ByteArray? = null, type: String? = null): JsonObject =
        Json.parseToJsonElement(call(method, url, body, type).decodeToString()).jsonObject

    private fun call(method: String, url: String, body: ByteArray? = null, type: String? = null, patch: Boolean = false): ByteArray = exchange(
        method, url, type, body?.size?.toLong() ?: 0,
        if (patch) mapOf("X-HTTP-Method-Override" to "PATCH") else emptyMap(),
        send = body?.let { b -> { it.write(b) } },
    ) { c -> c.inputStream.use { it.readBytes() } }

    /** One request. [send] writes its [length] bytes, and [read] gets the answer once Drive has said yes. */
    private fun <T> exchange(
        method: String,
        url: String,
        type: String? = null,
        length: Long = 0,
        headers: Map<String, String> = emptyMap(),
        wait: Int = 30_000,
        send: ((OutputStream) -> Unit)? = null,
        read: (HttpURLConnection) -> T,
    ): T {
        val c = open(URL(url))
        try {
            c.requestMethod = method
            c.connectTimeout = 15_000
            c.readTimeout = wait
            c.setRequestProperty("Authorization", "Bearer $token")
            headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
            if (send != null) {
                c.doOutput = true
                c.setRequestProperty("Content-Type", type)
                c.setFixedLengthStreamingMode(length)
                c.outputStream.use(send)
            }
            val code = c.responseCode
            if (code !in 200..299) throw DriveError(code)
            return read(c)
        } finally {
            c.disconnect()
        }
    }

    companion object {
        const val SCOPE = "https://www.googleapis.com/auth/drive.file"
        const val FOLDER = "Purr Pet backups"
        const val KEEP = 5
        private const val API = "https://www.googleapis.com/drive/v3"
        private const val UPLOAD = "https://www.googleapis.com/upload/drive/v3/files"
        private const val FOLDER_TYPE = "application/vnd.google-apps.folder"
        private const val ZIP = "application/zip"
        private const val JSON = "application/json; charset=UTF-8"
        /** Purr Pet's own word, so it never picks up another Purr app's sync files. */
        private const val SYNC = "purrpet-sync"

        /** Drive takes at most 124 bytes for a label and its name together. Never cuts a letter in two. */
        internal fun labelFor(name: String): String {
            var end = name.length
            while (name.substring(0, end).encodeToByteArray().size > 100) end = name.offsetByCodePoints(end, -1)
            return name.substring(0, end)
        }
    }
}
