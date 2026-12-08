package com.example.data.repository

import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

object GoogleDriveUrlHelper {

    private val DRIVE_ID_REGEX = Regex("^[A-Za-z0-9_-]{6,128}$")

    fun convertShareUrlIfNeeded(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return trimmed

        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return trimmed
        val scheme = uri.scheme?.lowercase() ?: return trimmed
        if (scheme != "http" && scheme != "https") return trimmed

        val host = uri.host?.lowercase()?.removePrefix("www.") ?: return trimmed
        if (host != "drive.google.com") return trimmed

        val segments = uri.rawPath
            ?.split('/')
            ?.filter { it.isNotBlank() }
            ?: emptyList()

        val extractedId: String? = when {
            // drive.google.com/file/d/<ID>/...
            segments.size >= 3 && segments[0] == "file" && segments[1] == "d" -> {
                segments[2]
            }
            // drive.google.com/open?id=<ID> or drive.google.com/uc?id=<ID>
            segments.firstOrNull() in setOf("open", "uc") -> {
                parseQueryParam(uri.rawQuery, "id")
            }
            else -> null
        }

        val cleanId = extractedId?.trim()?.takeIf { DRIVE_ID_REGEX.matches(it) } ?: return trimmed
        return "https://drive.google.com/thumbnail?id=$cleanId&sz=w1280"
    }

    private fun parseQueryParam(rawQuery: String?, key: String): String? {
        if (rawQuery.isNullOrBlank()) return null
        for (pair in rawQuery.split('&')) {
            val eqIdx = pair.indexOf('=')
            val rawKey = if (eqIdx >= 0) pair.substring(0, eqIdx) else pair
            if (decode(rawKey) == key) {
                val rawValue = if (eqIdx >= 0) pair.substring(eqIdx + 1) else ""
                return decode(rawValue).takeIf { it.isNotBlank() }
            }
        }
        return null
    }

    private fun decode(value: String): String {
        return runCatching {
            URLDecoder.decode(value, StandardCharsets.UTF_8.name())
        }.getOrDefault(value)
    }
}
