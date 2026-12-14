package com.conversor.clases

import java.io.File
import java.io.IOException
import java.security.MessageDigest

internal object AudioCheckpoint {
    private const val VERSION = "audio-first-track-v1"
    private val shaPattern = Regex("[a-f0-9]{64}")

    fun record(sourceHash: String, audio: File, checkCancelled: () -> Unit): String {
        require(shaPattern.matches(sourceHash))
        val fingerprint = fingerprint(audio, checkCancelled)
        return "$VERSION\n$sourceHash\n$fingerprint\n"
    }

    fun matches(marker: File, sourceHash: String, audio: File, checkCancelled: () -> Unit): Boolean {
        if (!marker.isFile || marker.length() !in 1..512 || !audio.isFile || audio.length() <= 0) return false
        val saved = try { marker.readText(Charsets.UTF_8) } catch (_: IOException) { return false }
        if (!saved.startsWith("$VERSION\n$sourceHash\n")) return false
        return try { saved == record(sourceHash, audio, checkCancelled) } catch (_: IOException) { false }
    }

    private fun fingerprint(audio: File, checkCancelled: () -> Unit): String {
        val sha = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(256 * 1024)
        var bytes = 0L
        audio.inputStream().use { input ->
            val expected = input.channel.size()
            if (expected <= 0) throw IOException("Audio vacío")
            while (true) {
                checkCancelled()
                val n = input.read(buffer)
                if (n < 0) break
                if (n == 0 || n.toLong() > expected - bytes) throw IOException("Audio cambió durante la comprobación")
                sha.update(buffer, 0, n)
                bytes += n
            }
            if (bytes != expected) throw IOException("Audio incompleto")
        }
        val hash = sha.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
        return "$bytes\n$hash"
    }
}
