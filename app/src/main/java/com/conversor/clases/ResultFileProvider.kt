package com.conversor.clases

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.File
import java.io.FileNotFoundException

/** Only exposes the two known output files with read-only temporary URI grants. */
class ResultFileProvider : ContentProvider() {
    override fun onCreate(): Boolean = true

    private fun validateGeneration(uri: Uri) {
        val prefs = context?.getSharedPreferences(ResultGeneration.PREFS, android.content.Context.MODE_PRIVATE)
            ?: throw FileNotFoundException("Aplicación no disponible")
        if (uri.pathSegments.size != 2 ||
            !ResultGeneration.matches(uri.pathSegments[0], prefs.getString(ResultGeneration.KEY, null))) {
            throw FileNotFoundException("Resultado anterior no disponible")
        }
    }

    private fun resolve(uri: Uri): Pair<File, String> {
        validateGeneration(uri)
        val dir = context?.filesDir ?: throw FileNotFoundException("Aplicación no disponible")
        val item = when (uri.pathSegments[1]) {
            "txt" -> "transcription_partial.txt" to "text/plain"
            "m4a" -> "audio_result.m4a" to "audio/mp4"
            else -> throw FileNotFoundException("Archivo no autorizado")
        }
        val file = File(dir, item.first)
        if (!file.isFile || file.length() <= 0L) throw FileNotFoundException("Archivo no disponible")
        return file to item.second
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw SecurityException("Solamente lectura")
        val descriptor = ParcelFileDescriptor.open(resolve(uri).first, ParcelFileDescriptor.MODE_READ_ONLY)
        try {
            validateGeneration(uri)
            return descriptor
        } catch (e: Exception) {
            descriptor.close()
            throw e
        }
    }

    override fun getType(uri: Uri): String = resolve(uri).second

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor {
        val file = resolve(uri).first
        val columns = (projection?.toList() ?: listOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE))
            .filter { it == OpenableColumns.DISPLAY_NAME || it == OpenableColumns.SIZE }
        return MatrixCursor(columns.toTypedArray()).apply {
            addRow(columns.map { if (it == OpenableColumns.DISPLAY_NAME) file.name else file.length() })
        }
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = throw UnsupportedOperationException()
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int =
        throw UnsupportedOperationException()
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int =
        throw UnsupportedOperationException()
}
