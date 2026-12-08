package com.example.data.repository

import android.content.Context
import android.content.SharedPreferences
import com.example.browser.UrlClassifier
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.ConnectionSpec
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.URI
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

sealed interface OgCacheLookup {
    data object Miss : OgCacheLookup
    data class Hit(val imageUrl: String?) : OgCacheLookup
}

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

object OpenGraphHtmlParser {

    private val META_TAG_REGEX = Regex("<meta\\b[^>]*>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val LINK_TAG_REGEX = Regex("<link\\b[^>]*>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val ATTR_REGEX = Regex(
        "([a-zA-Z_:][-a-zA-Z0-9_:.]*)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s\"'=<>`]+))"
    )

    fun extractFirstImageUrl(html: String, basePageUrl: String): String? {
        if (html.isBlank()) return null

        val ogImages = mutableListOf<String>()
        val ogSecureImages = mutableListOf<String>()
        val twitterImages = mutableListOf<String>()
        val linkImageSrcs = mutableListOf<String>()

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

        val orderedCandidates = ogImages + ogSecureImages + twitterImages + linkImageSrcs
        for (candidate in orderedCandidates) {
            val resolved = resolveHttpUrl(basePageUrl, candidate)
            if (resolved != null) {
                return resolved
            }
        }
        return null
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
    const val MAX_HTML_BYTES = 300 * 1024
    const val TIMEOUT_SECONDS = 6L
    const val MAX_REDIRECTS = 3
    const val SUCCESS_TTL_MS = 7L * 24 * 60 * 60 * 1000
    const val FAILURE_TTL_MS = 1L * 24 * 60 * 60 * 1000
    private const val PREFS_NAME = "atlas_og_thumbnail_cache"
    private const val MOBILE_CHROME_USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

    private val memoryCache = ConcurrentHashMap<String, Pair<Long, String?>>()
    private val inFlight = ConcurrentHashMap<String, CompletableDeferred<String?>>()
    private val fetchSemaphore = Semaphore(MAX_CONCURRENT_FETCHES)

    @Volatile
    private var sharedCacheStore: SharedPrefsOgThumbnailCacheStore? = null

    private val okHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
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
        return resolveInternal(
            normalizedUrl = normalized,
            cacheStore = store,
            nowProvider = { System.currentTimeMillis() },
            fetcher = { url -> fetchOpenGraphImageFromNetwork(url) }
        )
    }

    internal suspend fun resolveInternal(
        normalizedUrl: String,
        cacheStore: OgThumbnailCacheStore,
        nowProvider: () -> Long = { System.currentTimeMillis() },
        useMemoryCache: Boolean = true,
        fetcher: suspend (String) -> String?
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
                // Re-check disk cache once inside permit in case another caller finished earlier
                val recheckNow = nowProvider()
                when (val disk = cacheStore.get(normalizedUrl, recheckNow)) {
                    is OgCacheLookup.Hit -> disk.imageUrl
                    OgCacheLookup.Miss -> {
                        val fetched = runCatching { fetcher(normalizedUrl) }.getOrNull()
                        val writeNow = nowProvider()
                        if (fetched != null) {
                            cacheStore.putSuccess(normalizedUrl, fetched, writeNow)
                            if (useMemoryCache) {
                                memoryCache[normalizedUrl] = (writeNow + SUCCESS_TTL_MS) to fetched
                            }
                        } else {
                            cacheStore.putFailure(normalizedUrl, writeNow)
                            if (useMemoryCache) {
                                memoryCache[normalizedUrl] = (writeNow + FAILURE_TTL_MS) to null
                            }
                        }
                        fetched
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

    private suspend fun fetchOpenGraphImageFromNetwork(startUrl: String): String? =
        withContext(Dispatchers.IO) {
            var currentUrl = startUrl
            for (hop in 0..MAX_REDIRECTS) {
                val safeCurrent = normalizeHttpsDestination(currentUrl) ?: return@withContext null
                val request = Request.Builder()
                    .url(safeCurrent)
                    .get()
                    .header("User-Agent", MOBILE_CHROME_USER_AGENT)
                    .header(
                        "Accept",
                        "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8"
                    )
                    .build()

                okHttpClient.newCall(request).execute().use { response ->
                    val code = response.code
                    if (code in setOf(301, 302, 303, 307, 308)) {
                        if (hop >= MAX_REDIRECTS) return@withContext null
                        val location = response.header("Location")?.trim() ?: return@withContext null
                        val nextUrl = OpenGraphHtmlParser.resolveHttpUrl(safeCurrent, location)
                            ?: return@withContext null
                        currentUrl = normalizeHttpsDestination(nextUrl) ?: return@withContext null
                        return@use
                    }

                    if (code !in 200..299) {
                        return@withContext null
                    }

                    val contentType = response.header("Content-Type")?.lowercase(Locale.US).orEmpty()
                    if (contentType.isNotEmpty() &&
                        !contentType.contains("text/html") &&
                        !contentType.contains("application/xhtml+xml") &&
                        !contentType.contains("text/plain")
                    ) {
                        return@withContext null
                    }

                    val body = response.body ?: return@withContext null
                    val htmlBytes = body.byteStream().use { stream ->
                        readAtMostBytes(stream, MAX_HTML_BYTES)
                    }
                    if (htmlBytes.isEmpty()) return@withContext null
                    val html = htmlBytes.toString(Charsets.UTF_8)
                    return@withContext OpenGraphHtmlParser.extractFirstImageUrl(html, safeCurrent)
                }
            }
            null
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
}
