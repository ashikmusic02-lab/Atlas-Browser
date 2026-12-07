package com.example.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.annotation.DrawableRes
import com.example.R
import com.example.browser.UrlClassifier
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Resolves and caches website logos/favicons:
 * 1. Bundled vector drawables for the core Quick Access sites.
 * 2. Disk-backed cache (capped at 200 entries) so cached icons are never re-downloaded.
 * 3. Resolution order for unknown sites:
 *    (a) largest apple-touch-icon or manifest icon (>= 128px)
 *    (b) HTML <link rel="icon"> / <link rel="shortcut icon"> (plus /favicon.ico)
 *    (c) https://www.google.com/s2/favicons?domain=<host>&sz=128
 *    (d) Letter tile fallback handled by SiteFavicon.
 */
object SiteIconResolver {

    data class IconCandidate(
        val url: String,
        val sizePx: Int = 0
    )

    data class ParsedHtmlIcons(
        val touchIcons: List<IconCandidate>,
        val htmlFavicons: List<IconCandidate>,
        val manifestUrls: List<String>
    )

    private const val MAX_CACHE_ENTRIES = 200
    private const val CONNECT_TIMEOUT_MS = 3_000
    private const val READ_TIMEOUT_MS = 3_500
    private const val MAX_HTML_BYTES = 160 * 1024
    private const val MAX_MANIFEST_BYTES = 64 * 1024
    private const val MAX_ICON_BYTES = 512 * 1024
    private const val NEGATIVE_CACHE_TTL_MS = 5 * 60_000L

    private val memoryCache = LruCache<String, Bitmap>(MAX_CACHE_ENTRIES)
    private val failedTimestamps = ConcurrentHashMap<String, Long>()
    private val inFlight = ConcurrentHashMap<String, CompletableDeferred<Bitmap?>>()

    @Volatile
    private var diskCache: SiteIconDiskCache? = null

    @DrawableRes
    fun bundledLogoResOrNull(urlOrHost: String): Int? {
        val host = UrlClassifier.extractHost(urlOrHost)
            .trim()
            .lowercase(Locale.US)
            .removeSuffix(".")
        if (host.isEmpty()) return null
        return when {
            host == "google.com" || host == "www.google.com" || host == "m.google.com" ->
                R.drawable.ic_site_google
            host == "wikipedia.org" || host.endsWith(".wikipedia.org") ->
                R.drawable.ic_site_wikipedia
            host == "github.com" || host == "www.github.com" || host == "gist.github.com" ->
                R.drawable.ic_site_github
            host == "bbc.com" || host.endsWith(".bbc.com") || host == "bbc.co.uk" || host.endsWith(".bbc.co.uk") ->
                R.drawable.ic_site_bbc
            host == "youtube.com" || host.endsWith(".youtube.com") || host == "youtu.be" ->
                R.drawable.ic_site_youtube
            host == "news.ycombinator.com" ->
                R.drawable.ic_site_hackernews
            host == "reuters.com" || host.endsWith(".reuters.com") ->
                R.drawable.ic_site_reuters
            host == "developer.mozilla.org" || host == "mdn.mozilla.org" || host == "mdn.io" ->
                R.drawable.ic_site_mdn
            else -> null
        }
    }

    fun cacheKeyFor(urlOrHost: String, customIconUrl: String? = null): String? {
        val cleanCustom = sanitizeExternalCustomIconUrl(customIconUrl)
        val host = UrlClassifier.extractHost(urlOrHost).trim().lowercase(Locale.US)
        if (cleanCustom != null) {
            return "custom_${cleanCustom}"
        }
        if (host.isBlank() || !host.contains('.')) return null
        return "host_$host"
    }

    fun getCachedFromMemory(cacheKey: String): Bitmap? = memoryCache.get(cacheKey)

    suspend fun resolveAndCache(
        context: Context,
        urlOrHost: String,
        customIconUrl: String? = null
    ): Bitmap? {
        if (bundledLogoResOrNull(urlOrHost) != null) return null

        val key = cacheKeyFor(urlOrHost, customIconUrl) ?: return null
        memoryCache.get(key)?.let { cached ->
            if (!cached.isRecycled) return cached
        }

        val cache = getOrCreateDiskCache(context.applicationContext)

        // Check disk cache synchronously on IO first so cached icons are never re-downloaded
        val fromDisk = withContext(Dispatchers.IO) {
            val bytes = cache.readBytes(key) ?: return@withContext null
            val bmp = decodeBitmapSafely(bytes)
            if (bmp != null) {
                memoryCache.put(key, bmp)
                bmp
            } else {
                cache.delete(key)
                null
            }
        }
        if (fromDisk != null) return fromDisk

        val failedAt = failedTimestamps[key]
        if (failedAt != null && (System.currentTimeMillis() - failedAt) < NEGATIVE_CACHE_TTL_MS) {
            return null
        }

        val existingFlight = inFlight[key]
        if (existingFlight != null) {
            return existingFlight.await()
        }

        val deferred = CompletableDeferred<Bitmap?>()
        val raced = inFlight.putIfAbsent(key, deferred)
        if (raced != null) {
            return raced.await()
        }

        return try {
            val resolved = withContext(Dispatchers.IO) {
                fetchAndPersistFirstValidIcon(
                    cache = cache,
                    key = key,
                    urlOrHost = urlOrHost,
                    customIconUrl = customIconUrl
                )
            }
            if (resolved != null) {
                failedTimestamps.remove(key)
                memoryCache.put(key, resolved)
            } else {
                failedTimestamps[key] = System.currentTimeMillis()
            }
            deferred.complete(resolved)
            resolved
        } catch (t: Throwable) {
            deferred.complete(null)
            null
        } finally {
            inFlight.remove(key, deferred)
        }
    }

    private fun getOrCreateDiskCache(appContext: Context): SiteIconDiskCache {
        return diskCache ?: synchronized(this) {
            diskCache ?: SiteIconDiskCache(appContext.cacheDir, MAX_CACHE_ENTRIES).also {
                diskCache = it
            }
        }
    }

    private fun fetchAndPersistFirstValidIcon(
        cache: SiteIconDiskCache,
        key: String,
        urlOrHost: String,
        customIconUrl: String?
    ): Bitmap? {
        // Re-check disk under lockless read in case another coroutine just completed
        cache.readBytes(key)?.let { bytes ->
            decodeBitmapSafely(bytes)?.let { return it }
        }

        val cleanCustom = sanitizeExternalCustomIconUrl(customIconUrl)
        val host = UrlClassifier.extractHost(urlOrHost).trim().lowercase(Locale.US)
        val pageUrl = normalizePageUrl(urlOrHost, host)

        val candidates = buildCandidateUrls(
            cleanCustomUrl = cleanCustom,
            host = host,
            pageUrl = pageUrl
        )

        for (candidateUrl in candidates) {
            val bytes = downloadBytes(candidateUrl, MAX_ICON_BYTES) ?: continue
            val bmp = decodeBitmapSafely(bytes) ?: continue
            cache.writeBytes(key, bytes)
            return bmp
        }
        return null
    }

    private fun buildCandidateUrls(
        cleanCustomUrl: String?,
        host: String,
        pageUrl: String?
    ): List<String> {
        var touchIcons = emptyList<IconCandidate>()
        var htmlFavicons = emptyList<IconCandidate>()
        var manifestIcons = emptyList<IconCandidate>()

        if (pageUrl != null) {
            val htmlBytes = downloadBytes(pageUrl, MAX_HTML_BYTES)
            if (htmlBytes != null) {
                val html = htmlBytes.toString(Charsets.UTF_8)
                val parsed = parseHtmlIcons(html, pageUrl)
                touchIcons = parsed.touchIcons
                htmlFavicons = parsed.htmlFavicons

                val firstManifestUrl = parsed.manifestUrls.firstOrNull()
                if (firstManifestUrl != null) {
                    val manifestBytes = downloadBytes(firstManifestUrl, MAX_MANIFEST_BYTES)
                    if (manifestBytes != null) {
                        manifestIcons = parseManifestIcons(
                            manifestJson = manifestBytes.toString(Charsets.UTF_8),
                            manifestUrl = firstManifestUrl
                        )
                    }
                }
            }
        }

        return mergeCandidatesInPriorityOrder(
            customIconUrl = cleanCustomUrl,
            host = host,
            touchIcons = touchIcons,
            manifestIcons = manifestIcons,
            htmlFavicons = htmlFavicons
        )
    }

    internal fun sanitizeExternalCustomIconUrl(customIconUrl: String?): String? {
        val trimmed = customIconUrl?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (!UrlClassifier.isValidExternalHttpUrl(trimmed)) return null
        val lower = trimmed.lowercase(Locale.US)
        // Skip synthetic google s2 URLs passed as legacy hints so rich site icons resolve first
        if (lower.contains("google.com/s2/favicons")) return null
        return trimmed
    }

    internal fun normalizePageUrl(urlOrHost: String, host: String): String? {
        val trimmed = urlOrHost.trim()
        if (trimmed.startsWith("https://", ignoreCase = true) ||
            trimmed.startsWith("http://", ignoreCase = true)
        ) {
            return if (UrlClassifier.isValidExternalHttpUrl(trimmed)) trimmed else null
        }
        if (host.isBlank() || !host.contains('.')) return null
        return "https://$host/"
    }

    internal fun mergeCandidatesInPriorityOrder(
        customIconUrl: String?,
        host: String,
        touchIcons: List<IconCandidate>,
        manifestIcons: List<IconCandidate>,
        htmlFavicons: List<IconCandidate>
    ): List<String> {
        val ordered = LinkedHashSet<String>()

        if (!customIconUrl.isNullOrBlank() && UrlClassifier.isValidExternalHttpUrl(customIconUrl)) {
            ordered.add(customIconUrl)
        }

        // (a) Largest apple-touch-icon or manifest icon (>= 128px first, then any remaining apple-touch-icon)
        val highResTouchAndManifest = (touchIcons + manifestIcons)
            .filter { it.sizePx >= 128 && !looksLikeSvg(it.url) }
            .sortedByDescending { it.sizePx }
        highResTouchAndManifest.forEach { ordered.add(it.url) }

        touchIcons
            .filter { !looksLikeSvg(it.url) }
            .sortedByDescending { it.sizePx }
            .forEach { ordered.add(it.url) }

        manifestIcons
            .filter { !looksLikeSvg(it.url) }
            .sortedByDescending { it.sizePx }
            .forEach { ordered.add(it.url) }

        // (b) HTML <link rel="icon"...> and root /favicon.ico
        htmlFavicons
            .filter { !looksLikeSvg(it.url) }
            .sortedByDescending { it.sizePx }
            .forEach { ordered.add(it.url) }

        if (host.isNotBlank() && host.contains('.')) {
            ordered.add("https://$host/favicon.ico")
            // (c) Google s2 high-res fallback
            ordered.add("https://www.google.com/s2/favicons?domain=${encodeHost(host)}&sz=128")
        }

        return ordered.toList()
    }

    internal fun parseHtmlIcons(html: String, baseUrl: String): ParsedHtmlIcons {
        if (html.isBlank()) return ParsedHtmlIcons(emptyList(), emptyList(), emptyList())
        val touchIcons = mutableListOf<IconCandidate>()
        val htmlFavicons = mutableListOf<IconCandidate>()
        val manifestUrls = mutableListOf<String>()

        val linkRegex = Regex("<link\\b[^>]*>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        val attrRegex = Regex("([a-zA-Z_:][-a-zA-Z0-9_:.]*)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s\"'=<>`]+))")

        for (match in linkRegex.findAll(html)) {
            val tag = match.value
            val attrs = mutableMapOf<String, String>()
            for (attrMatch in attrRegex.findAll(tag)) {
                val key = attrMatch.groupValues[1].lowercase(Locale.US)
                val value = attrMatch.groupValues[2].ifEmpty {
                    attrMatch.groupValues[3].ifEmpty { attrMatch.groupValues[4] }
                }
                attrs[key] = value
            }

            val rel = attrs["rel"]?.lowercase(Locale.US)?.trim().orEmpty()
            val href = attrs["href"]?.trim().orEmpty()
            if (rel.isEmpty() || href.isEmpty()) continue

            val resolvedUrl = resolveAgainstBase(baseUrl, href) ?: continue
            val relTokens = rel.split(Regex("\\s+")).toSet()
            val sizePx = parseLargestSizePx(attrs["sizes"])

            when {
                "apple-touch-icon" in relTokens || "apple-touch-icon-precomposed" in relTokens -> {
                    touchIcons.add(IconCandidate(url = resolvedUrl, sizePx = sizePx))
                }
                "manifest" in relTokens -> {
                    manifestUrls.add(resolvedUrl)
                }
                "icon" in relTokens || ("shortcut" in relTokens && "icon" in relTokens) -> {
                    if (!attrs["type"].orEmpty().contains("svg", ignoreCase = true)) {
                        htmlFavicons.add(IconCandidate(url = resolvedUrl, sizePx = sizePx))
                    }
                }
            }
        }

        return ParsedHtmlIcons(
            touchIcons = touchIcons,
            htmlFavicons = htmlFavicons,
            manifestUrls = manifestUrls
        )
    }

    internal fun parseManifestIcons(manifestJson: String, manifestUrl: String): List<IconCandidate> {
        if (manifestJson.isBlank()) return emptyList()
        val iconsArrayMatch = Regex(
            "\"icons\"\\s*:\\s*\\[(.*?)]",
            setOf(RegexOption.DOT_MATCHES_ALL)
        ).find(manifestJson) ?: return emptyList()
        val arrayBody = iconsArrayMatch.groupValues[1]
        val objectRegex = Regex("\\{([^}]*)\\}", setOf(RegexOption.DOT_MATCHES_ALL))
        val stringFieldRegex: (String, String) -> String = { body, key ->
            Regex("\"$key\"\\s*:\\s*\"([^\"]*)\"")
                .find(body)
                ?.groupValues
                ?.getOrNull(1)
                ?.replace("\\/", "/")
                ?.trim()
                .orEmpty()
        }
        return buildList {
            for (objMatch in objectRegex.findAll(arrayBody)) {
                val body = objMatch.groupValues[1]
                val src = stringFieldRegex(body, "src")
                if (src.isEmpty()) continue
                val type = stringFieldRegex(body, "type").lowercase(Locale.US)
                if (type.contains("svg") || looksLikeSvg(src)) continue
                val resolved = resolveAgainstBase(manifestUrl, src) ?: continue
                val sizePx = parseLargestSizePx(stringFieldRegex(body, "sizes"))
                add(IconCandidate(url = resolved, sizePx = sizePx))
            }
        }
    }

    internal fun parseLargestSizePx(sizesAttr: String?): Int {
        if (sizesAttr.isNullOrBlank()) return 0
        var maxPx = 0
        val dimRegex = Regex("(\\d{2,4})\\s*[xX]\\s*(\\d{2,4})")
        for (match in dimRegex.findAll(sizesAttr)) {
            val w = match.groupValues[1].toIntOrNull() ?: 0
            val h = match.groupValues[2].toIntOrNull() ?: 0
            maxPx = maxOf(maxPx, w, h)
        }
        return maxPx
    }

    internal fun resolveAgainstBase(baseUrl: String, relativeOrAbsolute: String): String? {
        val raw = relativeOrAbsolute.trim()
        if (raw.isEmpty() || raw.startsWith("data:", ignoreCase = true)) return null
        return runCatching {
            val base = URI(baseUrl)
            val resolved = if (raw.startsWith("//")) {
                URI("${base.scheme ?: "https"}:$raw")
            } else {
                base.resolve(raw)
            }
            val finalUrl = resolved.toString()
            finalUrl.takeIf { UrlClassifier.isValidExternalHttpUrl(it) }
        }.getOrNull()
    }

    private fun looksLikeSvg(url: String): Boolean {
        val clean = url.substringBefore('?').substringBefore('#').lowercase(Locale.US)
        return clean.endsWith(".svg") || clean.endsWith(".svgz")
    }

    private fun encodeHost(host: String): String =
        java.net.URLEncoder.encode(host, "UTF-8")

    private fun decodeBitmapSafely(bytes: ByteArray): Bitmap? {
        if (bytes.isEmpty()) return null
        return runCatching {
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.takeIf {
                it.width > 0 && it.height > 0
            }
        }.getOrNull()
    }

    private fun downloadBytes(urlString: String, maxBytes: Int): ByteArray? {
        if (!UrlClassifier.isValidExternalHttpUrl(urlString)) return null
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                instanceFollowRedirects = true
                requestMethod = "GET"
                setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android) AtlasBrowser/1.0")
                setRequestProperty("Accept", "image/avif,image/webp,image/png,image/*,*/*;q=0.8")
            }
            val status = conn.responseCode
            if (status !in 200..299) return null
            conn.inputStream.use { input ->
                readCappedBytes(input, maxBytes)
            }
        } catch (_: Throwable) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    private fun readCappedBytes(input: InputStream, maxBytes: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(4096)
        var total = 0
        while (true) {
            val read = input.read(buf)
            if (read == -1) break
            total += read
            if (total > maxBytes) {
                return null
            }
            out.write(buf, 0, read)
        }
        return out.toByteArray().takeIf { it.isNotEmpty() }
    }
}

/**
 * Disk-backed LRU cache for fetched site icons, strictly capped at [maxEntries] (default 200).
 */
class SiteIconDiskCache(
    cacheRootDir: File,
    private val maxEntries: Int = 200
) {
    private val storageDir = File(cacheRootDir, DIRECTORY_NAME)
    private val lock = Any()

    fun readBytes(key: String): ByteArray? = synchronized(lock) {
        val file = fileForKey(key)
        if (!file.exists() || file.length() <= 0L) return@synchronized null
        return@synchronized runCatching {
            file.setLastModified(System.currentTimeMillis())
            file.readBytes().takeIf { it.isNotEmpty() }
        }.getOrNull()
    }

    fun writeBytes(key: String, bytes: ByteArray) {
        if (bytes.isEmpty()) return
        synchronized(lock) {
            if (!storageDir.exists()) {
                storageDir.mkdirs()
            }
            val target = fileForKey(key)
            runCatching {
                target.writeBytes(bytes)
                target.setLastModified(System.currentTimeMillis())
            }
            evictOverflowLocked()
        }
    }

    fun delete(key: String) = synchronized(lock) {
        runCatching { fileForKey(key).delete() }
    }

    fun cachedEntryCount(): Int = synchronized(lock) {
        storageDir.listFiles { file -> file.isFile && file.name.endsWith(FILE_EXT) }?.size ?: 0
    }

    private fun evictOverflowLocked() {
        val files = storageDir.listFiles { file -> file.isFile && file.name.endsWith(FILE_EXT) }
            ?: return
        val limit = maxEntries.coerceAtLeast(1)
        if (files.size <= limit) return
        val toRemove = files.size - limit
        files.sortedBy { it.lastModified() }
            .take(toRemove)
            .forEach { oldFile -> runCatching { oldFile.delete() } }
    }

    private fun fileForKey(key: String): File = File(storageDir, "${hashKey(key)}$FILE_EXT")

    companion object {
        private const val DIRECTORY_NAME = "site_icons"
        private const val FILE_EXT = ".img"

        fun hashKey(key: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(key.toByteArray(Charsets.UTF_8))
            return digest.take(16).joinToString("") { "%02x".format(it) }
        }
    }
}
