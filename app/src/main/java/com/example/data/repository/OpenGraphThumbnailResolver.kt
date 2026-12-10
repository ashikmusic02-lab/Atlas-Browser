package com.example.data.repository

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import com.example.browser.UrlClassifier
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.ConnectionSpec
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.URI
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

sealed interface OgCacheLookup {
    data object Miss : OgCacheLookup
    data class Hit(val imageUrl: String?) : OgCacheLookup
}

sealed interface OgFetchOutcome {
    data class Found(val imageUrl: String, val strategy: String) : OgFetchOutcome
    data object NoImageFound : OgFetchOutcome
    data object TransientFailure : OgFetchOutcome
}

internal data class OgImageMatch(
    val url: String,
    val strategy: String
)

interface OgThumbnailCacheStore {
    fun get(urlKey: String, nowMs: Long): OgCacheLookup
    fun putSuccess(urlKey: String, imageUrl: String, nowMs: Long)
    fun putFailure(urlKey: String, nowMs: Long)
}

class SharedPrefsOgThumbnailCacheStore(
    private val prefs: SharedPreferences
) : OgThumbnailCacheStore {

    override fun get(urlKey: String, nowMs: Long): OgCacheLookup {
        val storageKey = storageKey(urlKey)
        val raw = prefs.getString(storageKey, null) ?: return OgCacheLookup.Miss
        val lines = raw.split('\n')
        if (lines.size < 2) {
            prefs.edit().remove(storageKey).apply()
            return OgCacheLookup.Miss
        }
        val status = lines[0]
        val expiresAtMs = lines[1].toLongOrNull() ?: 0L
        if (nowMs >= expiresAtMs) {
            prefs.edit().remove(storageKey).apply()
            return OgCacheLookup.Miss
        }
        return when (status) {
            STATUS_OK -> {
                val imageUrl = lines.getOrNull(2)?.trim()?.takeIf { it.isNotEmpty() }
                if (imageUrl != null) {
                    OgCacheLookup.Hit(imageUrl)
                } else {
                    prefs.edit().remove(storageKey).apply()
                    OgCacheLookup.Miss
                }
            }
            STATUS_FAIL -> OgCacheLookup.Hit(null)
            else -> {
                prefs.edit().remove(storageKey).apply()
                OgCacheLookup.Miss
            }
        }
    }

    override fun putSuccess(urlKey: String, imageUrl: String, nowMs: Long) {
        val expiresAt = nowMs + OpenGraphThumbnailResolver.SUCCESS_TTL_MS
        prefs.edit()
            .putString(storageKey(urlKey), "$STATUS_OK\n$expiresAt\n${imageUrl.trim()}")
            .apply()
    }

    override fun putFailure(urlKey: String, nowMs: Long) {
        val expiresAt = nowMs + OpenGraphThumbnailResolver.FAILURE_TTL_MS
        prefs.edit()
            .putString(storageKey(urlKey), "$STATUS_FAIL\n$expiresAt")
            .apply()
    }

    private fun storageKey(urlKey: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(urlKey.toByteArray(Charsets.UTF_8))
        return "og_" + digest.take(16).joinToString("") { "%02x".format(it) }
    }

    companion object {
        private const val STATUS_OK = "OK"
        private const val STATUS_FAIL = "FAIL"
    }
}

internal class InMemoryCookieJar(
    private val maxCookies: Int = 500
) : CookieJar {

    private val lock = Any()
    private val stored = mutableListOf<Cookie>()

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        if (cookies.isEmpty()) return
        val now = System.currentTimeMillis()
        synchronized(lock) {
            stored.removeAll { it.expiresAt <= now }
            for (cookie in cookies) {
                stored.removeAll {
                    it.name == cookie.name &&
                        it.domain == cookie.domain &&
                        it.path == cookie.path
                }
                if (cookie.expiresAt > now) {
                    stored.add(cookie)
                }
            }
            if (stored.size > maxCookies) {
                val overflow = stored.size - maxCookies
                repeat(overflow) { stored.removeAt(0) }
            }
        }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val now = System.currentTimeMillis()
        synchronized(lock) {
            stored.removeAll { it.expiresAt <= now }
            return stored.filter { it.matches(url) }
        }
    }
}

internal object MinimalJsonReader {

    fun parse(input: String): Any? {
        val sanitized = input
            .trim()
            .removePrefix("<!--")
            .removeSuffix("-->")
            .trim()
        if (sanitized.isEmpty()) return null
        return runCatching {
            val parser = Parser(sanitized)
            parser.parseValue()
        }.getOrNull()
    }

    private class Parser(private val s: String) {
        private var pos = 0

        fun parseValue(): Any? {
            skipWhitespace()
            if (pos >= s.length) return null
            return when (s[pos]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> parseString()
                't', 'f' -> parseBoolean()
                'n' -> parseNull()
                else -> parseNumber()
            }
        }

        private fun parseObject(): Map<String, Any?> {
            val map = LinkedHashMap<String, Any?>()
            pos++ // '{'
            skipWhitespace()
            if (pos < s.length && s[pos] == '}') {
                pos++
                return map
            }
            while (pos < s.length) {
                skipWhitespace()
                if (pos >= s.length) break
                if (s[pos] == '}') {
                    pos++
                    break
                }
                if (s[pos] != '"') break
                val key = parseString()
                skipWhitespace()
                if (pos >= s.length || s[pos] != ':') break
                pos++ // ':'
                val value = parseValue()
                map[key] = value
                skipWhitespace()
                if (pos < s.length && s[pos] == ',') {
                    pos++
                    skipWhitespace()
                    if (pos < s.length && s[pos] == '}') {
                        pos++
                        break
                    }
                } else if (pos < s.length && s[pos] == '}') {
                    pos++
                    break
                } else {
                    break
                }
            }
            return map
        }

        private fun parseArray(): List<Any?> {
            val list = ArrayList<Any?>()
            pos++ // '['
            skipWhitespace()
            if (pos < s.length && s[pos] == ']') {
                pos++
                return list
            }
            while (pos < s.length) {
                skipWhitespace()
                if (pos >= s.length) break
                if (s[pos] == ']') {
                    pos++
                    break
                }
                list.add(parseValue())
                skipWhitespace()
                if (pos < s.length && s[pos] == ',') {
                    pos++
                    skipWhitespace()
                    if (pos < s.length && s[pos] == ']') {
                        pos++
                        break
                    }
                } else if (pos < s.length && s[pos] == ']') {
                    pos++
                    break
                } else {
                    break
                }
            }
            return list
        }

        private fun parseString(): String {
            pos++ // '"'
            val sb = StringBuilder()
            while (pos < s.length) {
                val c = s[pos++]
                when (c) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (pos >= s.length) break
                        when (val esc = s[pos++]) {
                            '"', '\\', '/' -> sb.append(esc)
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (pos + 4 <= s.length) {
                                    val hex = s.substring(pos, pos + 4)
                                    hex.toIntOrNull(16)?.let { sb.append(it.toChar()) }
                                    pos += 4
                                }
                            }
                            else -> sb.append(esc)
                        }
                    }
                    else -> sb.append(c)
                }
            }
            return sb.toString()
        }

        private fun parseBoolean(): Boolean? {
            return if (s.startsWith("true", pos)) {
                pos += 4
                true
            } else if (s.startsWith("false", pos)) {
                pos += 5
                false
            } else {
                null
            }
        }

        private fun parseNull(): Any? {
            if (s.startsWith("null", pos)) pos += 4
            return null
        }

        private fun parseNumber(): Number? {
            val start = pos
            while (pos < s.length && s[pos] in "-0123456789.eE+") pos++
            if (pos == start) return null
            val raw = s.substring(start, pos)
            return raw.toLongOrNull() ?: raw.toDoubleOrNull()
        }

        private fun skipWhitespace() {
            while (pos < s.length && s[pos].isWhitespace()) pos++
        }
    }
}

internal object BloggerThumbnailHelper {

    private val GENERATOR_BLOGGER_REGEX = Regex(
        """<meta\b[^>]*name\s*=\s*["']?generator["']?[^>]*content\s*=\s*["'][^"']*(?:blogger|blogspot)[^"']*["']|<meta\b[^>]*content\s*=\s*["'][^"']*(?:blogger|blogspot)[^"']*["'][^>]*name\s*=\s*["']?generator["']?""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val BLOGGER_PATH_SIZE_REGEX = Regex(
        """/(?:s|w)(\d+)(?:-h\d+)?(?:-[a-zA-Z0-9_]+)*/(?=[^/?#]+(?:[?#]|$))"""
    )
    private val BLOGGER_SUFFIX_SIZE_REGEX = Regex(
        """=[sw](\d+)(?:-h\d+)?(?:-[a-zA-Z0-9_]+)*(?=[?#]|$)"""
    )

    fun isBloggerHost(url: String?): Boolean {
        val host = runCatching { URI(url?.trim() ?: return false).host?.lowercase(Locale.US) }
            .getOrNull()
            ?: return false
        return host.endsWith(".blogspot.com") || host.contains(".blogspot.")
    }

    fun hasBloggerMarkers(html: String): Boolean {
        if (html.isBlank()) return false
        return GENERATOR_BLOGGER_REGEX.containsMatchIn(html) ||
            html.contains("blogger.com", ignoreCase = true) ||
            html.contains("blogspot.com", ignoreCase = true) ||
            html.contains("blogger.googleusercontent.com", ignoreCase = true)
    }

    fun withMobileZeroParam(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        val hashIndex = trimmed.indexOf('#')
        val beforeHash = if (hashIndex >= 0) trimmed.substring(0, hashIndex) else trimmed
        val fragment = if (hashIndex >= 0) trimmed.substring(hashIndex) else ""

        val queryIndex = beforeHash.indexOf('?')
        val base = if (queryIndex >= 0) beforeHash.substring(0, queryIndex) else beforeHash
        val query = if (queryIndex >= 0) beforeHash.substring(queryIndex + 1) else ""

        val kept = query
            .split('&')
            .filter { part ->
                part.isNotEmpty() && !part.substringBefore('=').equals("m", ignoreCase = true)
            }
        val rebuiltQuery = (kept + "m=0").joinToString("&")
        return "$base?$rebuiltQuery$fragment"
    }

    fun upgradeBloggerImageUrlIfNeeded(rawUrl: String): String {
        val host = runCatching { URI(rawUrl).host?.lowercase(Locale.US) }.getOrNull() ?: return rawUrl
        val isBloggerCdn = host == "blogger.googleusercontent.com" ||
            host.endsWith(".blogger.googleusercontent.com") ||
            host == "bp.blogspot.com" ||
            host.endsWith(".bp.blogspot.com")
        if (!isBloggerCdn) return rawUrl

        var updated = BLOGGER_PATH_SIZE_REGEX.replace(rawUrl) { match ->
            val size = match.groupValues[1].toIntOrNull() ?: 0
            if (size in 1 until 1280) "/s1280/" else match.value
        }
        updated = BLOGGER_SUFFIX_SIZE_REGEX.replace(updated) { match ->
            val size = match.groupValues[1].toIntOrNull() ?: 0
            if (size in 1 until 1280) "=w1280-h720-c" else match.value
        }
        return updated
    }

    fun buildBloggerFeedUrl(pageUrl: String): String? {
        val uri = runCatching { URI(pageUrl.trim()) }.getOrNull() ?: return null
        val host = uri.host?.takeIf { it.isNotBlank() } ?: return null
        val base = "https://$host/feeds/posts/default?alt=json&max-results=1"
        val rawPath = uri.rawPath.orEmpty()
        if (rawPath.isBlank() || rawPath == "/") {
            return base
        }
        val encodedPath = URLEncoder.encode(rawPath, "UTF-8").replace("+", "%20")
        return "$base&path=$encodedPath"
    }

    fun extractImageFromBloggerFeedJson(json: String, blogBaseUrl: String): String? {
        val root = MinimalJsonReader.parse(json) as? Map<*, *> ?: return null
        val feed = root["feed"] as? Map<*, *> ?: return null
        val entries = feed["entry"] as? List<*> ?: return null
        val firstEntry = entries.firstOrNull() as? Map<*, *> ?: return null

        val mediaThumb = firstEntry["media\$thumbnail"] as? Map<*, *>
        val thumbUrl = (mediaThumb?.get("url") as? String)?.trim()
        if (!thumbUrl.isNullOrEmpty()) {
            val resolved = OpenGraphHtmlParser.resolveHttpUrl(blogBaseUrl, thumbUrl)
            if (resolved != null) {
                return upgradeBloggerImageUrlIfNeeded(resolved)
            }
        }

        val contentObj = firstEntry["content"] as? Map<*, *>
        val contentHtml = (contentObj?.get("\$t") as? String).orEmpty()
        if (contentHtml.isNotBlank()) {
            val bodyImage = OpenGraphHtmlParser.extractFirstQualifiedImg(contentHtml, blogBaseUrl)
            if (bodyImage != null) {
                return upgradeBloggerImageUrlIfNeeded(bodyImage)
            }
        }
        return null
    }
}

object OpenGraphHtmlParser {

    private val META_TAG_REGEX = Regex("<meta\\b[^>]*>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val LINK_TAG_REGEX = Regex("<link\\b[^>]*>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val SCRIPT_LD_JSON_REGEX = Regex(
        "<script\\b([^>]*)>(.*?)</script>",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val CONTAINER_OPEN_REGEX = Regex(
        """<(article|div|section|main)\b([^>]*)>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val IMG_TAG_REGEX = Regex("<img\\b[^>]*>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val ATTR_REGEX = Regex(
        "([a-zA-Z_:][-a-zA-Z0-9_:.]*)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s\"'=<>`]+))"
    )
    private val NOISE_TOKEN_REGEX = Regex(
        """(?:^|[^a-z0-9])(icon|logo|avatar|pixel|emoji|favicon|badge|spinner|spacer|1x1|emoticon|twemoji|smilies|tracking|blogger_logo)(?:$|[^a-z0-9])""",
        RegexOption.IGNORE_CASE
    )
    private val BODY_CLASS_MARKER_REGEX = Regex("""(?:^|\s)(post-body|entry-content)(?:\s|$)""", RegexOption.IGNORE_CASE)

    fun extractFirstImageUrl(html: String, basePageUrl: String): String? {
        return extractImageMatch(html, basePageUrl)?.url
    }

    internal fun extractImageMatch(html: String, basePageUrl: String): OgImageMatch? {
        if (html.isBlank()) return null

        val ogImages = mutableListOf<String>()
        val ogSecureImages = mutableListOf<String>()
        val twitterImages = mutableListOf<String>()
        val linkImageSrcs = mutableListOf<String>()
        val itemPropImages = mutableListOf<String>()

        for (match in META_TAG_REGEX.findAll(html)) {
            val attrs = parseAttributes(match.value)
            val content = attrs["content"]?.trim().orEmpty()
            if (content.isEmpty()) continue

            val prop = attrs["property"]?.lowercase(Locale.US)?.trim().orEmpty()
            val name = attrs["name"]?.lowercase(Locale.US)?.trim().orEmpty()
            val key = prop.ifEmpty { name }
            when (key) {
                "og:image", "og:image:url" -> ogImages.add(content)
                "og:image:secure_url" -> ogSecureImages.add(content)
                "twitter:image", "twitter:image:src" -> twitterImages.add(content)
            }

            val itemPropTokens = attrs["itemprop"]
                ?.lowercase(Locale.US)
                ?.trim()
                ?.split(Regex("\\s+"))
                ?.toSet()
                ?: emptySet()
            if ("image" in itemPropTokens || "image_url" in itemPropTokens) {
                itemPropImages.add(content)
            }
        }

        for (match in LINK_TAG_REGEX.findAll(html)) {
            val attrs = parseAttributes(match.value)
            val relTokens = attrs["rel"]
                ?.lowercase(Locale.US)
                ?.trim()
                ?.split(Regex("\\s+"))
                ?.toSet()
                ?: emptySet()
            if ("image_src" in relTokens) {
                val href = attrs["href"]?.trim().orEmpty()
                if (href.isNotEmpty()) {
                    linkImageSrcs.add(href)
                }
            }
        }

        val strategyGroups = listOf(
            "og:image" to ogImages,
            "og:image:secure_url" to ogSecureImages,
            "twitter:image" to twitterImages,
            "link:image_src" to linkImageSrcs,
            "itemprop" to itemPropImages
        )

        for ((strategy, candidates) in strategyGroups) {
            for (candidate in candidates) {
                val resolved = resolveHttpUrl(basePageUrl, candidate)
                if (resolved != null) {
                    return OgImageMatch(
                        url = BloggerThumbnailHelper.upgradeBloggerImageUrlIfNeeded(resolved),
                        strategy = strategy
                    )
                }
            }
        }

        extractJsonLdImageUrl(html, basePageUrl)?.let { jsonLdImage ->
            return OgImageMatch(
                url = BloggerThumbnailHelper.upgradeBloggerImageUrlIfNeeded(jsonLdImage),
                strategy = "json-ld"
            )
        }

        extractPostBodyImageUrl(html, basePageUrl)?.let { bodyImage ->
            return OgImageMatch(
                url = BloggerThumbnailHelper.upgradeBloggerImageUrlIfNeeded(bodyImage),
                strategy = "post-body-img"
            )
        }

        return null
    }

    internal fun extractJsonLdImageUrl(html: String, basePageUrl: String): String? {
        for (match in SCRIPT_LD_JSON_REGEX.findAll(html)) {
            val scriptAttrs = parseAttributes("<script ${match.groupValues[1]}>")
            val type = scriptAttrs["type"]?.lowercase(Locale.US)?.trim().orEmpty()
            if (!type.contains("ld+json")) continue
            val rawJson = match.groupValues[2].trim()
            if (rawJson.isEmpty()) continue
            val parsed = MinimalJsonReader.parse(rawJson) ?: continue
            val candidates = ArrayList<String>()
            collectJsonLdImageCandidates(parsed, candidates)
            for (candidate in candidates) {
                val resolved = resolveHttpUrl(basePageUrl, candidate)
                if (resolved != null) return resolved
            }
        }
        return null
    }

    private fun collectJsonLdImageCandidates(node: Any?, out: MutableList<String>) {
        when (node) {
            is Map<*, *> -> {
                extractImageFieldValue(node["image"], out)
                node["@graph"]?.let { graph -> collectJsonLdImageCandidates(graph, out) }
            }
            is List<*> -> {
                for (item in node) {
                    collectJsonLdImageCandidates(item, out)
                }
            }
        }
    }

    private fun extractImageFieldValue(value: Any?, out: MutableList<String>) {
        when (value) {
            is String -> if (value.isNotBlank()) out.add(value.trim())
            is Map<*, *> -> {
                val url = (value["url"] as? String) ?: (value["contentUrl"] as? String)
                if (!url.isNullOrBlank()) out.add(url.trim())
            }
            is List<*> -> {
                for (entry in value) {
                    extractImageFieldValue(entry, out)
                }
            }
        }
    }

    internal fun extractPostBodyImageUrl(html: String, basePageUrl: String): String? {
        val postBodyBlocks = mutableListOf<String>()
        val articleBlocks = mutableListOf<String>()

        for (match in CONTAINER_OPEN_REGEX.findAll(html)) {
            val tagName = match.groupValues[1].lowercase(Locale.US)
            val attrs = parseAttributes(match.value)
            val classAttr = attrs["class"].orEmpty()
            val isBodyClass = BODY_CLASS_MARKER_REGEX.containsMatchIn(classAttr)
            val isArticle = tagName == "article"
            if (!isBodyClass && !isArticle) continue

            val block = extractBalancedTagBlock(html, tagName, match.range.first)
            if (isBodyClass) {
                postBodyBlocks.add(block)
            } else {
                articleBlocks.add(block)
            }
        }

        for (block in postBodyBlocks + articleBlocks) {
            val found = extractFirstQualifiedImg(block, basePageUrl)
            if (found != null) return found
        }
        return null
    }

    internal fun extractFirstQualifiedImg(htmlFragment: String, basePageUrl: String): String? {
        for (match in IMG_TAG_REGEX.findAll(htmlFragment)) {
            val attrs = parseAttributes(match.value)
            val rawSrc = attrs["src"]?.trim().orEmpty()
            if (rawSrc.lowercase(Locale.US).startsWith("data:") && attrs["data-src"].isNullOrBlank()) {
                continue
            }
            val candidate = when {
                rawSrc.isNotEmpty() && !rawSrc.lowercase(Locale.US).startsWith("data:") -> rawSrc
                else -> attrs["data-src"]?.trim().orEmpty().ifEmpty { attrs["data-original"]?.trim().orEmpty() }
            }
            if (candidate.isEmpty()) continue
            if (candidate.lowercase(Locale.US).startsWith("data:")) continue

            val widthPx = parsePixelDimension(attrs["width"] ?: attrs["data-original-width"])
            val heightPx = parsePixelDimension(attrs["height"] ?: attrs["data-original-height"])
            if (widthPx != null && widthPx <= 200) continue
            if (heightPx != null && heightPx <= 200) continue

            if (isLikelyNonContentImage(candidate, attrs)) continue

            val resolved = resolveHttpUrl(basePageUrl, candidate)
            if (resolved != null) return resolved
        }
        return null
    }

    private fun extractBalancedTagBlock(html: String, tagName: String, startIndex: Int): String {
        val tagRegex = Regex("""<(/?)$tagName\b[^>]*>""", RegexOption.IGNORE_CASE)
        var depth = 0
        for (tagMatch in tagRegex.findAll(html, startIndex)) {
            val isClosing = tagMatch.groupValues[1] == "/"
            val isSelfClosing = !isClosing && tagMatch.value.trimEnd().endsWith("/>")
            if (isClosing) {
                depth--
                if (depth <= 0) {
                    return html.substring(startIndex, tagMatch.range.last + 1)
                }
            } else if (!isSelfClosing) {
                depth++
            }
        }
        return html.substring(startIndex)
    }

    private fun parsePixelDimension(raw: String?): Int? {
        val cleaned = raw?.trim()?.lowercase(Locale.US) ?: return null
        if (cleaned.isEmpty() || cleaned.endsWith("%")) return null
        return cleaned.removeSuffix("px").trim().toIntOrNull()
    }

    private fun isLikelyNonContentImage(candidateUrl: String, attrs: Map<String, String>): Boolean {
        val urlPath = runCatching { URI(candidateUrl).path }.getOrNull() ?: candidateUrl
        val checks = listOfNotNull(
            urlPath,
            attrs["class"],
            attrs["id"],
            attrs["alt"],
            attrs["role"]
        )
        return checks.any { value ->
            value.contains("gravatar.com", ignoreCase = true) ||
                value.contains("s.w.org/images/core/emoji", ignoreCase = true) ||
                NOISE_TOKEN_REGEX.containsMatchIn(value)
        }
    }

    internal fun resolveHttpUrl(basePageUrl: String, rawCandidate: String): String? {
        val decoded = decodeHtmlEntities(rawCandidate).trim()
        if (decoded.isEmpty()) return null
        val lower = decoded.lowercase(Locale.US)
        if (lower.startsWith("data:") || lower.startsWith("javascript:")) return null

        return runCatching {
            val base = URI(basePageUrl)
            val resolved = if (decoded.startsWith("//")) {
                URI("${base.scheme ?: "https"}:$decoded")
            } else {
                base.resolve(decoded)
            }
            val finalUrl = resolved.toString()
            finalUrl.takeIf { UrlClassifier.isValidExternalHttpUrl(it) }
        }.getOrNull()
    }

    private fun parseAttributes(tag: String): Map<String, String> {
        val attrs = HashMap<String, String>()
        for (attrMatch in ATTR_REGEX.findAll(tag)) {
            val key = attrMatch.groupValues[1].lowercase(Locale.US)
            val value = attrMatch.groupValues[2].ifEmpty {
                attrMatch.groupValues[3].ifEmpty { attrMatch.groupValues[4] }
            }
            attrs[key] = value
        }
        return attrs
    }

    private fun decodeHtmlEntities(value: String): String {
        return value
            .replace("&amp;", "&", ignoreCase = true)
            .replace("&#38;", "&")
            .replace("&#x26;", "&", ignoreCase = true)
    }
}

object OpenGraphThumbnailResolver {

    const val MAX_CONCURRENT_FETCHES = 3
    const val MAX_HTML_BYTES = 600 * 1024
    const val TIMEOUT_SECONDS = 10L
    const val MAX_REDIRECTS = 6
    const val SUCCESS_TTL_MS = 7L * 24 * 60 * 60 * 1000
    const val FAILURE_TTL_MS = 1L * 60 * 60 * 1000
    private const val LOG_TAG = "UjanOg"
    private const val PREFS_NAME = "atlas_og_thumbnail_cache"
    private const val MOBILE_CHROME_USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

    private val memoryCache = ConcurrentHashMap<String, Pair<Long, String?>>()
    private val inFlight = ConcurrentHashMap<String, CompletableDeferred<String?>>()
    private val fetchSemaphore = Semaphore(MAX_CONCURRENT_FETCHES)

    @Volatile
    private var sharedCacheStore: SharedPrefsOgThumbnailCacheStore? = null

    internal val cookieJar = InMemoryCookieJar()

    private val okHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .cookieJar(cookieJar)
            .connectTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .writeTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .callTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .connectionSpecs(listOf(ConnectionSpec.MODERN_TLS, ConnectionSpec.COMPATIBLE_TLS))
            .build()
    }

    fun getCachedIfValid(context: Context, destinationUrl: String): String? {
        val normalized = normalizeHttpsDestination(destinationUrl) ?: return null
        val nowMs = System.currentTimeMillis()
        memoryCache[normalized]?.let { (expiresAt, cachedUrl) ->
            if (nowMs < expiresAt) return cachedUrl
            memoryCache.remove(normalized)
        }
        val store = getOrCreateCacheStore(context.applicationContext)
        return when (val lookup = store.get(normalized, nowMs)) {
            is OgCacheLookup.Hit -> {
                val ttl = if (lookup.imageUrl != null) SUCCESS_TTL_MS else FAILURE_TTL_MS
                memoryCache[normalized] = (nowMs + ttl) to lookup.imageUrl
                lookup.imageUrl
            }
            OgCacheLookup.Miss -> null
        }
    }

    suspend fun resolve(context: Context, destinationUrl: String): String? {
        val normalized = normalizeHttpsDestination(destinationUrl) ?: return null
        val store = getOrCreateCacheStore(context.applicationContext)
        return resolveOutcomeInternal(
            normalizedUrl = normalized,
            cacheStore = store,
            nowProvider = { System.currentTimeMillis() },
            outcomeFetcher = { url -> fetchOpenGraphImageFromNetwork(url) }
        )
    }

    internal suspend fun resolveInternal(
        normalizedUrl: String,
        cacheStore: OgThumbnailCacheStore,
        nowProvider: () -> Long = { System.currentTimeMillis() },
        useMemoryCache: Boolean = true,
        fetcher: suspend (String) -> String?
    ): String? {
        return resolveOutcomeInternal(
            normalizedUrl = normalizedUrl,
            cacheStore = cacheStore,
            nowProvider = nowProvider,
            useMemoryCache = useMemoryCache,
            outcomeFetcher = { url ->
                val result = fetcher(url)
                if (result != null) OgFetchOutcome.Found(result, "custom") else OgFetchOutcome.NoImageFound
            }
        )
    }

    internal suspend fun resolveOutcomeInternal(
        normalizedUrl: String,
        cacheStore: OgThumbnailCacheStore,
        nowProvider: () -> Long = { System.currentTimeMillis() },
        useMemoryCache: Boolean = true,
        outcomeFetcher: suspend (String) -> OgFetchOutcome
    ): String? {
        val nowMs = nowProvider()
        if (useMemoryCache) {
            memoryCache[normalizedUrl]?.let { (expiresAt, cachedUrl) ->
                if (nowMs < expiresAt) return cachedUrl
                memoryCache.remove(normalizedUrl)
            }
        }

        when (val disk = cacheStore.get(normalizedUrl, nowMs)) {
            is OgCacheLookup.Hit -> {
                if (useMemoryCache) {
                    val ttl = if (disk.imageUrl != null) SUCCESS_TTL_MS else FAILURE_TTL_MS
                    memoryCache[normalizedUrl] = (nowMs + ttl) to disk.imageUrl
                }
                return disk.imageUrl
            }
            OgCacheLookup.Miss -> Unit
        }

        val existing = inFlight[normalizedUrl]
        if (existing != null) {
            return existing.await()
        }

        val deferred = CompletableDeferred<String?>()
        val raced = inFlight.putIfAbsent(normalizedUrl, deferred)
        if (raced != null) {
            return raced.await()
        }

        return try {
            val resolved = fetchSemaphore.withPermit {
                val recheckNow = nowProvider()
                when (val disk = cacheStore.get(normalizedUrl, recheckNow)) {
                    is OgCacheLookup.Hit -> disk.imageUrl
                    OgCacheLookup.Miss -> {
                        val outcome = runCatching { outcomeFetcher(normalizedUrl) }
                            .getOrElse { OgFetchOutcome.TransientFailure }
                        val writeNow = nowProvider()
                        when (outcome) {
                            is OgFetchOutcome.Found -> {
                                cacheStore.putSuccess(normalizedUrl, outcome.imageUrl, writeNow)
                                if (useMemoryCache) {
                                    memoryCache[normalizedUrl] = (writeNow + SUCCESS_TTL_MS) to outcome.imageUrl
                                }
                                outcome.imageUrl
                            }
                            OgFetchOutcome.NoImageFound -> {
                                cacheStore.putFailure(normalizedUrl, writeNow)
                                if (useMemoryCache) {
                                    memoryCache[normalizedUrl] = (writeNow + FAILURE_TTL_MS) to null
                                }
                                null
                            }
                            OgFetchOutcome.TransientFailure -> {
                                logDebug("Transient failure for $normalizedUrl; skipping negative cache")
                                null
                            }
                        }
                    }
                }
            }
            deferred.complete(resolved)
            resolved
        } catch (_: Throwable) {
            deferred.complete(null)
            null
        } finally {
            inFlight.remove(normalizedUrl, deferred)
        }
    }

    internal fun normalizeHttpsDestination(rawUrl: String?): String? {
        val trimmed = rawUrl?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (!trimmed.startsWith("https://", ignoreCase = true)) return null
        return trimmed.takeIf { UrlClassifier.isValidExternalHttpUrl(it) }
    }

    private fun getOrCreateCacheStore(appContext: Context): SharedPrefsOgThumbnailCacheStore {
        return sharedCacheStore ?: synchronized(this) {
            sharedCacheStore ?: SharedPrefsOgThumbnailCacheStore(
                appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ).also { sharedCacheStore = it }
        }
    }

    private sealed interface PageResponse {
        data class Html(val finalUrl: String, val body: String) : PageResponse
        data class NonRetryable(val reason: String) : PageResponse
        data class Transient(val reason: String) : PageResponse
    }

    private suspend fun fetchOpenGraphImageFromNetwork(startUrl: String): OgFetchOutcome =
        withContext(Dispatchers.IO) {
            logDebug("Start resolve: $startUrl")
            val isBlogspot = BloggerThumbnailHelper.isBloggerHost(startUrl)
            val m0Url = BloggerThumbnailHelper.withMobileZeroParam(startUrl)
            val attemptUrls = if (isBlogspot && m0Url != startUrl) {
                listOf(m0Url, startUrl)
            } else {
                listOf(startUrl)
            }

            var bloggerDetected = isBlogspot
            var bloggerTargetUrl = startUrl
            var anyLoadedNonTransient = false
            var lastTransientReason: String? = null
            val triedUrls = HashSet<String>()

            for ((index, attemptUrl) in attemptUrls.withIndex()) {
                if (!triedUrls.add(attemptUrl)) continue
                if (index > 0) {
                    logDebug("Retrying original URL after m=0 attempt: $attemptUrl")
                }

                when (val result = executeHtmlFetch(attemptUrl)) {
                    is PageResponse.Html -> {
                        anyLoadedNonTransient = true
                        if (BloggerThumbnailHelper.isBloggerHost(result.finalUrl) ||
                            BloggerThumbnailHelper.hasBloggerMarkers(result.body)
                        ) {
                            bloggerDetected = true
                            bloggerTargetUrl = result.finalUrl
                        }
                        val match = OpenGraphHtmlParser.extractImageMatch(result.body, result.finalUrl)
                        if (match != null) {
                            logDebug("Success [${match.strategy}] for ${result.finalUrl} -> ${match.url}")
                            return@withContext OgFetchOutcome.Found(match.url, match.strategy)
                        }
                        logDebug("HTML loaded but no image found for ${result.finalUrl} (blogger=$bloggerDetected)")
                    }
                    is PageResponse.NonRetryable -> {
                        anyLoadedNonTransient = true
                        logDebug("No image (${result.reason}) for $attemptUrl")
                    }
                    is PageResponse.Transient -> {
                        lastTransientReason = result.reason
                        logDebug("Transient failure (${result.reason}) for $attemptUrl")
                    }
                }
            }

            // Custom Blogger domains detected via HTML markers: try ?m=0 if not yet tried
            if (bloggerDetected && m0Url !in triedUrls) {
                triedUrls.add(m0Url)
                logDebug("Blogger marker detected; retrying with m=0: $m0Url")
                when (val result = executeHtmlFetch(m0Url)) {
                    is PageResponse.Html -> {
                        anyLoadedNonTransient = true
                        bloggerTargetUrl = result.finalUrl
                        val match = OpenGraphHtmlParser.extractImageMatch(result.body, result.finalUrl)
                        if (match != null) {
                            logDebug("Success [${match.strategy}] on m=0 retry -> ${match.url}")
                            return@withContext OgFetchOutcome.Found(match.url, match.strategy)
                        }
                    }
                    is PageResponse.NonRetryable -> {
                        anyLoadedNonTransient = true
                        logDebug("No image on m=0 retry (${result.reason}) for $m0Url")
                    }
                    is PageResponse.Transient -> {
                        lastTransientReason = result.reason
                        logDebug("Transient failure on m=0 retry (${result.reason}) for $m0Url")
                    }
                }
            }

            // Blogger JSON feed fallback
            if (bloggerDetected) {
                val feedUrl = BloggerThumbnailHelper.buildBloggerFeedUrl(bloggerTargetUrl)
                if (feedUrl != null && normalizeHttpsDestination(feedUrl) != null) {
                    logDebug("Attempting Blogger feed fallback: $feedUrl")
                    when (val feedResult = executeFeedFetch(feedUrl)) {
                        is PageResponse.Html -> {
                            val feedImage = BloggerThumbnailHelper.extractImageFromBloggerFeedJson(
                                feedResult.body,
                                bloggerTargetUrl
                            )
                            if (feedImage != null) {
                                logDebug("Success [blogger-feed] -> $feedImage")
                                return@withContext OgFetchOutcome.Found(feedImage, "blogger-feed")
                            }
                            logDebug("Blogger feed loaded but contained no thumbnail for $bloggerTargetUrl")
                        }
                        is PageResponse.NonRetryable -> {
                            logDebug("Blogger feed unavailable (${feedResult.reason})")
                        }
                        is PageResponse.Transient -> {
                            logDebug("Blogger feed transient error (${feedResult.reason}); not caching failure")
                            return@withContext OgFetchOutcome.TransientFailure
                        }
                    }
                }
            }

            if (!anyLoadedNonTransient && lastTransientReason != null) {
                logDebug("All attempts failed transiently ($lastTransientReason) for $startUrl")
                return@withContext OgFetchOutcome.TransientFailure
            }

            logDebug("Final outcome: no image found for $startUrl")
            OgFetchOutcome.NoImageFound
        }

    private fun executeHtmlFetch(startUrl: String): PageResponse {
        var currentUrl = startUrl
        for (hop in 0..MAX_REDIRECTS) {
            val safeCurrent = normalizeHttpsDestination(currentUrl)
                ?: return PageResponse.NonRetryable("invalid or non-HTTPS URL: $currentUrl")
            val request = Request.Builder()
                .url(safeCurrent)
                .get()
                .header("User-Agent", MOBILE_CHROME_USER_AGENT)
                .header(
                    "Accept",
                    "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8"
                )
                .header("Accept-Language", "en-US,en;q=0.9")
                .build()

            try {
                okHttpClient.newCall(request).execute().use { response ->
                    val code = response.code
                    logDebug("HTTP $code hop=$hop url=$safeCurrent")

                    if (code in setOf(301, 302, 303, 307, 308)) {
                        if (hop >= MAX_REDIRECTS) {
                            return PageResponse.NonRetryable("exceeded max redirects ($MAX_REDIRECTS)")
                        }
                        val location = response.header("Location")?.trim()
                            ?: return PageResponse.NonRetryable("redirect $code missing Location")
                        val nextUrl = OpenGraphHtmlParser.resolveHttpUrl(safeCurrent, location)
                            ?: return PageResponse.NonRetryable("invalid redirect Location: $location")
                        val safeNext = normalizeHttpsDestination(nextUrl)
                            ?: return PageResponse.NonRetryable("blocked non-HTTPS redirect: $nextUrl")
                        logDebug("Redirect hop=${hop + 1}: $safeCurrent -> $safeNext")
                        currentUrl = safeNext
                        return@use
                    }

                    if (code in 500..599) {
                        return PageResponse.Transient("server HTTP $code")
                    }
                    if (code !in 200..299) {
                        return PageResponse.NonRetryable("HTTP $code")
                    }

                    val contentType = response.header("Content-Type")?.lowercase(Locale.US).orEmpty()
                    if (contentType.isNotEmpty() &&
                        !contentType.contains("text/html") &&
                        !contentType.contains("application/xhtml+xml") &&
                        !contentType.contains("text/plain")
                    ) {
                        return PageResponse.NonRetryable("non-HTML content-type: $contentType")
                    }

                    val body = response.body ?: return PageResponse.NonRetryable("empty response body")
                    val htmlBytes = body.byteStream().use { stream ->
                        readAtMostBytes(stream, MAX_HTML_BYTES)
                    }
                    if (htmlBytes.isEmpty()) {
                        return PageResponse.NonRetryable("empty HTML body")
                    }
                    return PageResponse.Html(safeCurrent, htmlBytes.toString(Charsets.UTF_8))
                }
            } catch (e: IOException) {
                return PageResponse.Transient("${e.javaClass.simpleName}: ${e.message}")
            }
        }
        return PageResponse.NonRetryable("redirect limit reached")
    }

    private fun executeFeedFetch(feedUrl: String): PageResponse {
        val safeUrl = normalizeHttpsDestination(feedUrl)
            ?: return PageResponse.NonRetryable("non-HTTPS feed URL")
        val request = Request.Builder()
            .url(safeUrl)
            .get()
            .header("User-Agent", MOBILE_CHROME_USER_AGENT)
            .header("Accept", "application/json,text/javascript,*/*;q=0.8")
            .build()

        return try {
            okHttpClient.newCall(request).execute().use { response ->
                val code = response.code
                logDebug("Blogger feed HTTP $code url=$safeUrl")
                if (code in 500..599) return PageResponse.Transient("feed HTTP $code")
                if (code !in 200..299) return PageResponse.NonRetryable("feed HTTP $code")
                val body = response.body ?: return PageResponse.NonRetryable("empty feed body")
                val bytes = body.byteStream().use { stream ->
                    readAtMostBytes(stream, MAX_HTML_BYTES)
                }
                if (bytes.isEmpty()) return PageResponse.NonRetryable("empty feed bytes")
                PageResponse.Html(safeUrl, bytes.toString(Charsets.UTF_8))
            }
        } catch (e: IOException) {
            PageResponse.Transient("feed ${e.javaClass.simpleName}: ${e.message}")
        }
    }

    internal fun readAtMostBytes(input: InputStream, maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(4096)
        var remaining = maxBytes
        while (remaining > 0) {
            val toRead = minOf(buffer.size, remaining)
            val read = input.read(buffer, 0, toRead)
            if (read == -1) break
            out.write(buffer, 0, read)
            remaining -= read
        }
        return out.toByteArray()
    }

    private fun logDebug(message: String) {
        runCatching { Log.d(LOG_TAG, message) }
    }
}
