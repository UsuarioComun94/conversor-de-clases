package com.conversor.clases

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest

internal object ExportIntegrity {
    enum class Result { VERIFIED, WRITTEN_UNVERIFIED }
    private data class Digest(val bytes: Long, val hash: ByteArray)

    fun copy(source: File, openTarget: () -> OutputStream, readTarget: () -> InputStream, validateSource: () -> Unit = {}): Result {
        val sent = source.inputStream().use { input ->
            validateSource()
            val expected = input.channel.size()
            if (expected <= 0) throw IOException("No hay resultado para guardar")
            openTarget().use { output -> transfer(input, expected, output) }
        }
        val received = try {
            readTarget().use { transfer(it, sent.bytes, null) }
        } catch (e: ContentMismatchException) {
            throw e
        } catch (_: IOException) {
            return Result.WRITTEN_UNVERIFIED
        } catch (_: SecurityException) {
            return Result.WRITTEN_UNVERIFIED
        } catch (_: UnsupportedOperationException) {
            return Result.WRITTEN_UNVERIFIED
        }
        if (!MessageDigest.isEqual(sent.hash, received.hash)) {
            throw ContentMismatchException("El contenido guardado no coincide con el resultado local")
        }
        return Result.VERIFIED
    }

    private fun transfer(input: InputStream, expected: Long, output: OutputStream?): Digest {
        val sha = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(128 * 1024)
        var bytes = 0L
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            if (n == 0) throw IOException("El flujo no avanzó")
            if (n.toLong() > expected - bytes) throw ContentMismatchException("Tamaño de exportación distinto")
            output?.write(buffer, 0, n)
            sha.update(buffer, 0, n)
            bytes += n
        }
        if (bytes != expected) throw ContentMismatchException("Exportación incompleta")
        return Digest(bytes, sha.digest())
    }

    private class ContentMismatchException(message: String) : IOException(message)
}
