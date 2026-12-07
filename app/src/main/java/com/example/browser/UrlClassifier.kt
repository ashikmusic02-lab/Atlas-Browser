package com.example.browser

import com.example.data.preferences.SearchEngine
import java.net.URI
import java.net.URLEncoder
import java.text.DecimalFormat
import java.util.Locale

object UrlClassifier {

    private val ipv4Regex = Regex("^\\d{1,3}(\\.\\d{1,3}){3}(:\\d+)?(/.*)?$")
    private val localhostRegex = Regex("^localhost(:\\d+)?(/.*)?$", RegexOption.IGNORE_CASE)
    private val domainRegex = Regex(
        "^([a-zA-Z0-9-]+\\.)+[a-zA-Z]{2,}(:\\d+)?([/?#].*)?$"
    )

    fun resolveInput(
        rawInput: String,
        searchEngine: SearchEngine,
        httpsOnly: Boolean = false
    ): String {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return searchEngine.homeUrl

        val lower = trimmed.lowercase(Locale.US)
        if (lower.startsWith("https://")) {
            return trimmed
        }
        if (lower.startsWith("http://")) {
            return if (httpsOnly) "https://" + trimmed.removePrefix("http://").removePrefix("HTTP://") else trimmed
        }
        if (lower.startsWith("about:") || lower.startsWith("file://")) {
            return trimmed
        }

        if (trimmed.any { it.isWhitespace() }) {
            return buildSearchUrl(trimmed, searchEngine)
        }

        if (localhostRegex.matches(trimmed) || ipv4Regex.matches(trimmed)) {
            val scheme = if (httpsOnly) "https://" else "http://"
            return "$scheme$trimmed"
        }

        if (domainRegex.matches(trimmed)) {
            return "https://$trimmed"
        }

        return buildSearchUrl(trimmed, searchEngine)
    }

    fun buildSearchUrl(query: String, searchEngine: SearchEngine): String {
        val encoded = URLEncoder.encode(query.trim(), "UTF-8")
        return searchEngine.searchUrlTemplate.replace("%s", encoded)
    }

    fun extractHost(url: String): String {
        if (url.isBlank()) return ""
        return try {
            val host = URI(url).host
            if (!host.isNullOrBlank()) {
                host.removePrefix("www.")
            } else {
                url.substringAfter("://").substringBefore("/").substringBefore("?").removePrefix("www.")
            }
        } catch (_: Exception) {
            url.substringAfter("://").substringBefore("/").substringBefore("?").removePrefix("www.")
        }
    }

    fun isSecureUrl(url: String): Boolean {
        return url.startsWith("https://", ignoreCase = true)
    }

    fun isValidExternalHttpUrl(url: String): Boolean {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return false
        return try {
            val uri = URI(trimmed)
            val scheme = uri.scheme?.lowercase(Locale.US) ?: return false
            (scheme == "https" || scheme == "http") && !uri.host.isNullOrBlank()
        } catch (_: Exception) {
            false
        }
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "Unknown size"
        val units = arrayOf("B", "KB", "MB", "GB")
        var size = bytes.toDouble()
        var unitIdx = 0
        while (size >= 1024.0 && unitIdx < units.lastIndex) {
            size /= 1024.0
            unitIdx++
        }
        val df = DecimalFormat(if (unitIdx == 0) "#,##0" else "#,##0.0")
        return "${df.format(size)} ${units[unitIdx]}"
    }

    private val MOBILE_SUBDOMAIN_REWRITES = mapOf(
        "m.youtube.com" to "www.youtube.com",
        "m.facebook.com" to "www.facebook.com",
        "mobile.facebook.com" to "www.facebook.com",
        "mobile.twitter.com" to "x.com",
        "m.twitter.com" to "x.com",
        "m.twitch.tv" to "www.twitch.tv",
        "m.imdb.com" to "www.imdb.com",
        "en.m.wikipedia.org" to "en.wikipedia.org",
        "m.aliexpress.com" to "www.aliexpress.com"
    )

    fun rewriteForDesktopMode(url: String): String? {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return null
        return try {
            val uri = URI(trimmed)
            val scheme = uri.scheme?.lowercase(Locale.US) ?: return null
            if (scheme != "http" && scheme != "https") return null
            val host = uri.host?.lowercase(Locale.US) ?: return null
            val targetHost = MOBILE_SUBDOMAIN_REWRITES[host]
                ?: if (host.startsWith("m.") && host.count { it == '.' } >= 2) {
                    "www." + host.removePrefix("m.")
                } else if (host.contains(".m.")) {
                    host.replaceFirst(".m.", ".")
                } else {
                    return null
                }
            URI(
                uri.scheme,
                uri.userInfo,
                targetHost,
                uri.port,
                uri.rawPath,
                uri.rawQuery,
                uri.rawFragment
            ).toASCIIString()
        } catch (_: Exception) {
            null
        }
    }
}
