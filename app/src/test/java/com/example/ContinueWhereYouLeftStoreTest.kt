package com.example

import com.example.data.repository.ContinueWhereYouLeftEntry
import com.example.data.repository.ContinueWhereYouLeftStore
import org.junit.Assert.assertEquals
import org.junit.Test

class ContinueWhereYouLeftStoreTest {

    @Test
    fun pruneAndInsert_deduplicatesByUrlAndCapsAtTenEntries() {
        var current = emptyList<ContinueWhereYouLeftEntry>()
        for (i in 1..12) {
            val newEntry = ContinueWhereYouLeftEntry(
                url = "https://example.org/page-$i",
                title = "Page $i",
                faviconUrl = null,
                timestampMs = i * 1000L,
                screenshotFileName = "snap_$i.jpg"
            )
            val (next, evicted) = ContinueWhereYouLeftStore.pruneAndInsert(current, newEntry)
            current = next
            if (i <= 10) {
                assertEquals(emptyList<String>(), evicted)
            } else {
                assertEquals(1, evicted.size)
            }
        }

        assertEquals(10, current.size)
        assertEquals("https://example.org/page-12", current.first().url)

        val duplicate = ContinueWhereYouLeftEntry(
            url = "https://EXAMPLE.ORG/page-5/",
            title = "Page 5 Revisited",
            faviconUrl = null,
            timestampMs = 50_000L,
            screenshotFileName = "snap_5_new.jpg"
        )
        val (deduped, evictedFiles) = ContinueWhereYouLeftStore.pruneAndInsert(current, duplicate)
        assertEquals(10, deduped.size)
        assertEquals("Page 5 Revisited", deduped.first().title)
        assertEquals(listOf("snap_5.jpg"), evictedFiles)
    }
}
