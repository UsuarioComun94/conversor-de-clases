package com.conversor.clases

import android.content.Context
import android.net.Uri
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.ArrayDeque
import java.util.concurrent.CancellationException

/** Public Drive import only. API key in memory, no OAuth, no upload, no redirect. */
internal class PublicDriveImporter(
    private val context: Context,
    private val queue: PersistentJobQueue,
    private val apiKey: String,
    private val cancelled: () -> Boolean,
    private val progress: (String) -> Unit
) {
    data class Report(val added: Int, val duplicates: Int, val rejected: Int, val issues: List<String>)
    private data class Item(val link: DriveLink, val name: String, val mime: String, val size: Long,
                            val downloadable: Boolean, val md5: String?, val sha256: String?)
    private val root = File(context.filesDir, "drive-sources")
    private val fields = "id,name,mimeType,size,resourceKey,capabilities(canDownload),md5Checksum,sha256Checksum,trashed"
    private val extensions = setOf("mp4", "mkv", "webm", "mov", "avi", "m4v", "3gp", "mp3", "m4a", "aac", "wav", "flac", "ogg", "opus")
    init { require(apiKey.matches(Regex("[A-Za-z0-9_-]{20,200}"))) { "Clave API inválida" } }

    fun import(link: DriveLink, mode: PersistentJobQueue.Mode): Report =
        AbandonedStages.withDriveImport(root) { importExclusive(link, mode) }

    private fun importExclusive(link: DriveLink, mode: PersistentJobQueue.Mode): Report {
        checkCancellation()
        val first = metadata(link)
        val pending = ArrayDeque<Item>().apply { add(first) }
        val seen = mutableSetOf<String>()
        val issues = mutableListOf<String>()
        var added = 0
        var duplicates = 0
        var rejected = 0
        var visited = 0
        var downloaded = 0L
        fun reject(message: String) {
            rejected++
            if (issues.size < 20) issues += message
        }
        while (pending.isNotEmpty()) {
            checkCancellation()
            val item = pending.removeFirst()
            if (!seen.add(item.link.id)) { duplicates++; continue }
            check(++visited <= 1000) { "Límite de elementos alcanzado; se conservan las importaciones anteriores" }
            try {
                if (item.mime == FOLDER) {
                    val children = children(item.link, 1000 - visited - pending.size)
                    pending.addAll(children)
                    continue
                }
                if (!compatible(item)) { reject("Formato no compatible"); continue }
                if (!item.downloadable) { reject("Descarga restringida por el propietario"); continue }
                check(item.size in 1..MAX_FILE) { "Tamaño no admitido" }
                check(downloaded <= MAX_BATCH - item.size) { "Límite de descarga del lote alcanzado" }
                // Count attempted bytes conservatively, even if a download fails.
                downloaded += item.size
                val file = download(item)
                checkCancellation()
                val uri = Uri.Builder().scheme("content").authority(context.packageName + ".drive-sources")
                    .appendPath(file.name).build().toString()
                val jobs = queue.enqueue(listOf(PersistentJobQueue.Source(uri, item.name.take(512).ifBlank { "Clase" }, mode)))
                if (jobs.isEmpty()) duplicates++ else added += jobs.size
            } catch (e: CancellationException) { throw e }
            catch (e: DriveFailure) { reject(e.message ?: "Drive rechazó el acceso") }
            catch (e: Exception) { reject("No se pudo importar el elemento; revisá espacio, red y permisos") }
        }
        return Report(added, duplicates, rejected, issues)
    }

    private fun compatible(item: Item): Boolean =
        item.mime.startsWith("audio/") || item.mime.startsWith("video/") ||
            (item.mime == "application/octet-stream" && item.name.substringAfterLast('.', "").lowercase(java.util.Locale.ROOT) in extensions)

    private fun metadata(link: DriveLink): Item {
        val obj = json("files/" + link.id, mapOf("fields" to fields, "supportsAllDrives" to "true"), link)
        return parseItem(obj, link.resourceKey).also { check(it.link.id == link.id) }
    }

    private fun children(folder: DriveLink, limit: Int): List<Item> {
        check(limit >= 0)
        val result = mutableListOf<Item>()
        val tokens = mutableSetOf<String>()
        var page: String? = null
        do {
            val params = mutableMapOf("q" to "'${folder.id}' in parents and trashed = false",
                "fields" to "nextPageToken,incompleteSearch,files($fields)", "pageSize" to "100",
                "supportsAllDrives" to "true", "includeItemsFromAllDrives" to "true")
            page?.let { params["pageToken"] = it }
            val obj = json("files", params, folder)
            check(!obj.optBoolean("incompleteSearch", false)) { "Enumeración incompleta" }
            val files = obj.getJSONArray("files")
            check(files.length() <= limit - result.size) { "Carpeta demasiado grande" }
            for (i in 0 until files.length()) result += parseItem(files.getJSONObject(i), null)
            page = obj.optString("nextPageToken").ifBlank { null }
            if (page != null) check(tokens.add(page) && tokens.size <= 100) { "Paginación inválida" }
        } while (page != null)
        return result
    }

    private fun parseItem(obj: JSONObject, fallbackKey: String?): Item {
        check(!obj.optBoolean("trashed", false))
        val resourceKey = obj.optString("resourceKey").ifBlank { fallbackKey }
        return Item(DriveLink(obj.getString("id"), resourceKey), obj.optString("name", "Clase"),
            obj.getString("mimeType"), obj.optString("size").toLongOrNull() ?: -1,
            obj.optJSONObject("capabilities")?.optBoolean("canDownload", false) == true,
            obj.optString("md5Checksum").ifBlank { null },
            obj.optString("sha256Checksum").ifBlank { null })
    }

    private fun json(path: String, params: Map<String, String>, link: DriveLink): JSONObject =
        request(path, params, link) { stream ->
            val buffer = java.io.ByteArrayOutputStream()
            val block = ByteArray(8192)
            while (true) {
                checkCancellation()
                val n = stream.read(block)
                if (n < 0) break
                check(buffer.size() + n <= 2 * 1024 * 1024) { "Metadatos demasiado grandes" }
                buffer.write(block, 0, n)
            }
            JSONObject(buffer.toString("UTF-8"))
        }

    private fun download(item: Item): File {
        check(root.isDirectory || root.mkdirs())
        val known = item.sha256?.lowercase(java.util.Locale.ROOT)
        if (known != null && known.matches(Regex("[a-f0-9]{64}"))) {
            val cached = File(root, known)
            if (cached.exists()) {
                check(cached.isFile && cached.length() == item.size && fileDigest(cached) == known) { "Copia local dañada" }
                return cached
            }
        }
        check(root.usableSpace >= item.size + RESERVE) { "Espacio insuficiente" }
        val staged = File.createTempFile("download-", ".part", root)
        try {
            val sha = MessageDigest.getInstance("SHA-256")
            val md5 = MessageDigest.getInstance("MD5")
            var copied = 0L
            request("files/" + item.link.id, mapOf("alt" to "media", "supportsAllDrives" to "true"), item.link) { input ->
                FileOutputStream(staged).use { out ->
                    val buffer = ByteArray(256 * 1024)
                    var lastProgress = 0L
                    while (true) {
                        checkCancellation()
                        val n = input.read(buffer)
                        if (n < 0) break
                        check(n.toLong() <= item.size - copied && root.usableSpace >= RESERVE + n)
                        out.write(buffer, 0, n)
                        sha.update(buffer, 0, n)
                        md5.update(buffer, 0, n)
                        copied += n
                        if (copied - lastProgress >= 1024 * 1024 || copied == item.size) {
                            progress("Descargando: ${copied * 100 / item.size}%")
                            lastProgress = copied
                        }
                    }
                    check(copied == item.size) { "Descarga incompleta" }
                    out.fd.sync()
                }
            }
            val digest = hex(sha.digest())
            if (item.sha256 != null) check(item.sha256.equals(digest, true)) { "SHA256 de origen distinto" }
            if (item.md5 != null) check(item.md5.equals(hex(md5.digest()), true)) { "Checksum de origen distinto" }
            checkCancellation()
            val target = File(root, digest)
            synchronized(publishLock) {
                if (target.exists()) {
                    check(target.isFile && target.length() == item.size && fileDigest(target) == digest) { "Copia local dañada" }
                } else Files.move(staged.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE)
            }
            return target
        } finally { staged.delete() }
    }

    private fun fileDigest(file: File): String {
        val hash = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(256 * 1024)
            while (true) {
                checkCancellation()
                val n = input.read(buffer)
                if (n < 0) break
                hash.update(buffer, 0, n)
            }
        }
        return hex(hash.digest())
    }

    private fun <T> request(path: String, params: Map<String, String>, link: DriveLink, read: (InputStream) -> T): T {
        checkCancellation()
        val url = Uri.parse("https://www.googleapis.com/drive/v3/$path").buildUpon().apply {
            params.forEach { (key, value) -> appendQueryParameter(key, value) }
        }.build().toString()
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "GET"
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 15000
            connection.readTimeout = 15000
            connection.useCaches = false
            connection.setRequestProperty("X-Goog-Api-Key", apiKey)
            connection.setRequestProperty("Accept-Encoding", "identity")
            link.resourceKey?.let { connection.setRequestProperty("X-Goog-Drive-Resource-Keys", "${link.id}/$it") }
            val status = connection.responseCode
            if (status != 200) throw DriveFailure(when (status) {
                401, 403 -> "Acceso o descarga no autorizados, clave inválida o cuota agotada"
                404 -> "Elemento no accesible"
                429 -> "Cuota temporal de Drive agotada"
                in 300..399 -> "Redirección no admitida; usá el selector de Drive"
                else -> "Drive respondió HTTP $status"
            })
            return connection.inputStream.use(read)
        } finally { connection.disconnect() }
    }

    private fun checkCancellation() { if (cancelled()) throw CancellationException("Importación cancelada") }
    private fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it.toInt() and 255) }
    private class DriveFailure(message: String) : Exception(message)
    private companion object {
        const val FOLDER = "application/vnd.google-apps.folder"
        const val MAX_FILE = 8L * 1024 * 1024 * 1024
        const val MAX_BATCH = 16L * 1024 * 1024 * 1024
        const val RESERVE = 64L * 1024 * 1024
        val publishLock = Any()
    }
}
