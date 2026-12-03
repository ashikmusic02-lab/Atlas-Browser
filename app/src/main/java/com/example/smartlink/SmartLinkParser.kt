package com.example.smartlink

import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.Locale

/**
 * Pure Kotlin URL and Play Install Referrer parser for Atlas Smart Links.
 * Validates host boundaries, link ID format, and referrer freshness without
 * assuming any hardcoded production domain.
 */
object SmartLinkParser {

    const val PLACEHOLDER_HOST = "unconfigured-smartlink.invalid"
    const val DEFAULT_REFERRER_MAX_AGE_SECONDS = 30L * 24L * 3600L

    private val linkIdRegex = Regex("^[A-Za-z0-9_-]{6,64}$")
    private val campaignRegex = Regex("^[A-Za-z0-9_-]{1,64}$")

    fun isValidLinkId(linkId: String?): Boolean {
        if (linkId.isNullOrBlank()) return false
        return linkIdRegex.matches(linkId.trim())
    }

    fun normalizeConfiguredHost(rawHostOrUrl: String?): String? {
        val raw = rawHostOrUrl?.trim().orEmpty()
        if (raw.isEmpty()) return null
        val candidate = if (raw.contains("://")) {
            runCatching { URI(raw).host }.getOrNull().orEmpty()
        } else {
            raw.substringBefore("/").substringBefore("?").substringBefore("#").substringBefore(":")
        }
        return candidate.trim().lowercase(Locale.US).takeIf { it.isNotEmpty() }
    }

    fun buildAllowedHosts(
        configuredSmartLinkDomain: String?,
        firebaseProjectId: String?
    ): Set<String> = buildSet {
        normalizeConfiguredHost(configuredSmartLinkDomain)?.let { host ->
            add(host)
        }
        val project = firebaseProjectId?.trim()?.lowercase(Locale.US)?.takeIf { it.isNotEmpty() }
        if (project != null) {
            add("$project.web.app")
            add("$project.firebaseapp.com")
        }
    }

    fun parseSmartLinkUri(
        uriString: String?,
        allowedHosts: Set<String>
    ): ParsedSmartLink? {
        val trimmed = uriString?.trim().orEmpty()
        if (trimmed.isEmpty() || allowedHosts.isEmpty()) return null

        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase(Locale.US) ?: return null
        val host = uri.host?.lowercase(Locale.US) ?: return null

        val normalizedAllowed = allowedHosts.map { it.lowercase(Locale.US) }.toSet()
        if (host !in normalizedAllowed) return null
        if (scheme != "https" && !(scheme == "http" && host == "localhost")) return null

        val segments = (uri.path ?: "")
            .split('/')
            .filter { it.isNotEmpty() }
        if (segments.size != 2 || segments[0] != "s") return null

        val linkId = segments[1]
        if (!isValidLinkId(linkId)) return null

        return ParsedSmartLink(linkId = linkId, rawUrl = trimmed)
    }

    fun parseInstallReferrer(
        rawReferrer: String?,
        clickTimestampSeconds: Long,
        installBeginTimestampSeconds: Long,
        currentTimeSeconds: Long = System.currentTimeMillis() / 1000L,
        maxAgeSeconds: Long = DEFAULT_REFERRER_MAX_AGE_SECONDS
    ): InstallReferrerPayload? {
        val trimmed = rawReferrer?.trim().orEmpty()
        if (trimmed.isEmpty()) return null

        if (clickTimestampSeconds > 0L && currentTimeSeconds > clickTimestampSeconds) {
            val ageSeconds = currentTimeSeconds - clickTimestampSeconds
            if (ageSeconds > maxAgeSeconds) {
                return null
            }
        }

        val candidates = buildList {
            add(trimmed)
            if (trimmed.contains("%3D", ignoreCase = true) || trimmed.contains("%26")) {
                runCatching { URLDecoder.decode(trimmed, StandardCharsets.UTF_8.name()) }
                    .getOrNull()
                    ?.let { add(it) }
            }
        }

        for (candidate in candidates) {
            val params = parseQueryMap(candidate)
            val linkId = params["smart_link_id"] ?: params["link_id"] ?: params["slid"]
            if (isValidLinkId(linkId)) {
                val safeCampaign = (params["campaign"] ?: params["utm_campaign"])
                    ?.trim()
                    ?.takeIf { campaignRegex.matches(it) }
                return InstallReferrerPayload(
                    rawReferrer = trimmed,
                    smartLinkId = linkId!!.trim(),
                    campaign = safeCampaign,
                    clickTimestampSeconds = clickTimestampSeconds,
                    installBeginTimestampSeconds = installBeginTimestampSeconds
                )
            }
        }
        return null
    }

    private fun parseQueryMap(query: String): Map<String, String> {
        val cleaned = query.substringAfter('?').trim()
        if (cleaned.isEmpty()) return emptyMap()
        val result = linkedMapOf<String, String>()
        for (pair in cleaned.split('&')) {
            if (pair.isEmpty()) continue
            val idx = pair.indexOf('=')
            val rawKey = if (idx >= 0) pair.substring(0, idx) else pair
            val rawValue = if (idx >= 0) pair.substring(idx + 1) else ""
            val key = runCatching { URLDecoder.decode(rawKey, StandardCharsets.UTF_8.name()) }
                .getOrElse { rawKey }
                .trim()
                .lowercase(Locale.US)
            val value = runCatching { URLDecoder.decode(rawValue, StandardCharsets.UTF_8.name()) }
                .getOrElse { rawValue }
                .trim()
            if (key.isNotEmpty() && value.isNotEmpty()) {
                result[key] = value
            }
        }
        return result
    }
}
