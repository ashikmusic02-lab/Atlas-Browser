package com.example.data.repository

import android.graphics.Bitmap
import android.util.Log
import com.example.browser.UrlClassifier
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import kotlin.math.roundToInt

data class ContinueWhereYouLeftEntry(
    val url: String,
    val title: String,
    val faviconUrl: String?,
    val timestampMs: Long,
    val screenshotFileName: String
)

/**
 * Disk-backed store for recent page preview cards shown in Home's "Continue where you left" section.
 * Captures non-incognito WebView snapshots scaled to 320px wide (JPEG quality 70), caps at 10 entries,
 * deduplicates by URL, and deletes evicted/cleared files cleanly.
 */
class ContinueWhereYouLeftStore(cacheDir: File) {

    private val storageDir = File(cacheDir, DIRECTORY_NAME)
    private val metadataFile = File(storageDir, METADATA_FILE_NAME)
    private val lock = Any()

    fun loadEntries(): List<ContinueWhereYouLeftEntry> = synchronized(lock) {
        readEntriesLocked().filter { entry ->
            UrlClassifier.isValidExternalHttpUrl(entry.url) &&
                File(storageDir, entry.screenshotFileName).exists()
        }
    }

    fun getScreenshotFile(entry: ContinueWhereYouLeftEntry): File =
        File(storageDir, entry.screenshotFileName)

    fun savePageSnapshot(
        url: String,
        title: String,
        faviconUrl: String?,
        sourceBitmap: Bitmap?,
        nowMs: Long = System.currentTimeMillis()
    ): List<ContinueWhereYouLeftEntry> = synchronized(lock) {
        val cleanUrl = url.trim()
        if (!UrlClassifier.isValidExternalHttpUrl(cleanUrl) || sourceBitmap == null) {
            return@synchronized loadEntriesLockedSafe()
        }

        if (!storageDir.exists()) {
            storageDir.mkdirs()
        }

        val fileName = "snap_${nowMs}_${cleanUrl.hashCode().toUInt().toString(16)}.jpg"
        val targetFile = File(storageDir, fileName)
        val writeSucceeded = writeScaledJpeg(sourceBitmap, targetFile)
        if (!writeSucceeded) {
            targetFile.delete()
            return@synchronized loadEntriesLockedSafe()
        }

        val cleanTitle = title.trim().ifBlank { UrlClassifier.extractHost(cleanUrl).ifBlank { cleanUrl } }
        val cleanFavicon = faviconUrl?.trim()?.takeIf { UrlClassifier.isValidExternalHttpUrl(it) }
        val newEntry = ContinueWhereYouLeftEntry(
            url = cleanUrl,
            title = cleanTitle,
            faviconUrl = cleanFavicon,
            timestampMs = nowMs,
            screenshotFileName = fileName
        )

        val current = readEntriesLocked()
        val (updated, evictedFiles) = pruneAndInsert(current, newEntry, MAX_ENTRIES)
        writeEntriesLocked(updated)

        evictedFiles.forEach { oldName ->
            if (oldName != fileName) {
                File(storageDir, oldName).delete()
            }
        }
        updated
    }

    fun clearAll(): List<ContinueWhereYouLeftEntry> = synchronized(lock) {
        if (storageDir.exists()) {
            storageDir.listFiles()?.forEach { file ->
                runCatching { file.delete() }
            }
        }
        emptyList()
    }

    private fun loadEntriesLockedSafe(): List<ContinueWhereYouLeftEntry> =
        readEntriesLocked().filter { File(storageDir, it.screenshotFileName).exists() }

    private fun readEntriesLocked(): List<ContinueWhereYouLeftEntry> {
        if (!metadataFile.exists()) return emptyList()
        return runCatching {
            val raw = metadataFile.readText()
            if (raw.isBlank()) return emptyList()
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val url = obj.optString("url")
                    val title = obj.optString("title")
                    val favicon = obj.optString("faviconUrl").takeIf { it.isNotBlank() }
                    val ts = obj.optLong("timestampMs", 0L)
                    val fileName = obj.optString("screenshotFileName")
                    if (url.isNotBlank() && fileName.isNotBlank()) {
                        add(
                            ContinueWhereYouLeftEntry(
                                url = url,
                                title = title,
                                faviconUrl = favicon,
                                timestampMs = ts,
                                screenshotFileName = fileName
                            )
                        )
                    }
                }
            }.sortedByDescending { it.timestampMs }
        }.onFailure {
            Log.w(TAG, "Failed to read continue_left metadata: ${it.message}")
        }.getOrDefault(emptyList())
    }

    private fun writeEntriesLocked(entries: List<ContinueWhereYouLeftEntry>) {
        runCatching {
            if (!storageDir.exists()) storageDir.mkdirs()
            val array = JSONArray()
            entries.forEach { entry ->
                array.put(
                    JSONObject().apply {
                        put("url", entry.url)
                        put("title", entry.title)
                        put("faviconUrl", entry.faviconUrl ?: "")
                        put("timestampMs", entry.timestampMs)
                        put("screenshotFileName", entry.screenshotFileName)
                    }
                )
            }
            metadataFile.writeText(array.toString())
        }.onFailure {
            Log.w(TAG, "Failed to write continue_left metadata: ${it.message}")
        }
    }

    private fun writeScaledJpeg(source: Bitmap, targetFile: File): Boolean {
        if (source.isRecycled || source.width <= 0 || source.height <= 0) return false
        var scaled: Bitmap? = null
        return try {
            val bitmapToSave = if (source.width > TARGET_WIDTH_PX) {
                val scale = TARGET_WIDTH_PX.toFloat() / source.width.toFloat()
                val targetHeight = (source.height * scale).roundToInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(source, TARGET_WIDTH_PX, targetHeight, true).also {
                    scaled = it
                }
            } else {
                source
            }
            FileOutputStream(targetFile).use { out ->
                bitmapToSave.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
                out.flush()
            }
            true
        } catch (e: Exception) {
            Log.w(TAG, "Failed saving snapshot JPEG: ${e.message}")
            false
        } finally {
            val safeScaled = scaled
            if (safeScaled != null && safeScaled !== source && !safeScaled.isRecycled) {
                safeScaled.recycle()
            }
        }
    }

    companion object {
        const val DIRECTORY_NAME = "continue_left"
        const val METADATA_FILE_NAME = "entries.json"
        const val TARGET_WIDTH_PX = 320
        const val JPEG_QUALITY = 70
        const val MAX_ENTRIES = 10

        private const val TAG = "ContinueWhereLeft"

        fun normalizeUrlKey(url: String): String = url.trim().trimEnd('/').lowercase()

        fun pruneAndInsert(
            existing: List<ContinueWhereYouLeftEntry>,
            newEntry: ContinueWhereYouLeftEntry,
            maxEntries: Int = MAX_ENTRIES
        ): Pair<List<ContinueWhereYouLeftEntry>, List<String>> {
            val key = normalizeUrlKey(newEntry.url)
            val removedDuplicates = existing.filter { normalizeUrlKey(it.url) == key }
            val remaining = existing.filterNot { normalizeUrlKey(it.url) == key }
            val combined = (listOf(newEntry) + remaining).sortedByDescending { it.timestampMs }
            val kept = combined.take(maxEntries.coerceAtLeast(1))
            val evictedOverflow = combined.drop(maxEntries.coerceAtLeast(1))
            val filesToDelete = (removedDuplicates + evictedOverflow)
                .map { it.screenshotFileName }
                .distinct()
            return kept to filesToDelete
        }
    }
}
