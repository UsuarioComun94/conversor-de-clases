package com.conversor.clases

import java.net.URI
import java.net.URLDecoder

internal data class DriveLink(val id: String, val resourceKey: String?) {
    init {
        require(valid(id) && (resourceKey == null || valid(resourceKey))) { "Identificador de Drive inválido" }
    }

    companion object {
        private val token = Regex("[A-Za-z0-9_-]{1,200}")
        private fun valid(value: String) = token.matches(value)

        fun parse(value: String): DriveLink {
            val uri = runCatching { URI(value.trim()) }.getOrElse { throw IllegalArgumentException("Enlace inválido") }
            require(uri.scheme == "https" && uri.host == "drive.google.com" && uri.userInfo == null &&
                uri.port == -1) { "Usá un enlace HTTPS oficial de Google Drive" }
            val query = mutableMapOf<String, String>()
            uri.rawQuery.orEmpty().split('&').filter { it.isNotEmpty() }.forEach {
                val parts = it.split('=', limit = 2)
                val key = URLDecoder.decode(parts[0], "UTF-8")
                val decoded = URLDecoder.decode(parts.getOrElse(1) { "" }, "UTF-8")
                if (key == "id" || key == "resourcekey") require(query.put(key, decoded) == null) { "Enlace ambiguo" }
            }
            val path = uri.rawPath.orEmpty().split('/').filter { it.isNotEmpty() }
            val id = when {
                path.size in 3..4 && path[0] == "file" && path[1] == "d" &&
                    (path.size == 3 || path[3] in setOf("view", "preview", "edit")) -> path[2]
                path.size == 3 && path[0] == "drive" && path[1] == "folders" -> path[2]
                path.size == 5 && path[0] == "drive" && path[1] == "u" && path[2].all { it.isDigit() } && path[3] == "folders" -> path[4]
                path.size == 2 && path[0] == "folders" -> path[1]
                path.size == 1 && path[0] in setOf("open", "uc") -> query["id"]
                else -> null
            } ?: throw IllegalArgumentException("Enlace de archivo o carpeta no reconocido")
            return DriveLink(id, query["resourcekey"])
        }
    }
}
