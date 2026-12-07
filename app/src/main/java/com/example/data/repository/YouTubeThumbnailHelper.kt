package com.example.data.repository

import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

data class YouTubeThumbnailUrls(
    val maxResUrl: String,
    val hqFallbackUrl: String
)

object YouTubeThumbnailHelper {

    private val VIDEO_ID_REGEX = Regex("^[A-Za-z0-9_-]{6,20}$")

    fun extractVideoId(rawUrl: String?): String? {
        val candidate = rawUrl?.trim()?.takeIf { it.isNotBlank() } ?: return null
        val uri = runCatching { URI(candidate) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase() ?: return null
        if (scheme != "http" && scheme != "https") return null

        val host = uri.host?.lowercase()?.removePrefix("www.") ?: return null
        val segments = uri.rawPath
            ?.split('/')
            ?.filter { it.isNotBlank() }
            ?: emptyList()

        val rawId: String? = when (host) {
            "youtu.be" -> segments.firstOrNull()
            "youtube.com", "m.youtube.com", "music.youtube.com", "youtube-nocookie.com" -> {
                val first = segments.firstOrNull()?.lowercase()
                when (first) {
                    "watch" -> parseQueryParam(uri.rawQuery, "v")
                    "shorts", "embed", "live", "v" -> segments.getOrNull(1)
                    else -> null
                }
            }
            else -> null
        }

        val cleaned = rawId
            ?.substringBefore('?')
            ?.substringBefore('&')
            ?.substringBefore('#')
            ?.trim()
            ?: return null

        return cleaned.takeIf { VIDEO_ID_REGEX.matches(it) }
    }

    fun thumbnailUrlsFor(rawUrl: String?): YouTubeThumbnailUrls? {
        val videoId = extractVideoId(rawUrl) ?: return null
        return YouTubeThumbnailUrls(
            maxResUrl = "https://img.youtube.com/vi/$videoId/maxresdefault.jpg",
            hqFallbackUrl = "https://img.youtube.com/vi/$videoId/hqdefault.jpg"
        )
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
