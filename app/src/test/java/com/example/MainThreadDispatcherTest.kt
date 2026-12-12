package com.example

import com.example.ads.MainThreadDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MainThreadDispatcherTest {

    @Test
    fun runOrPost_whenAlreadyOnMainThread_runsInlineWithoutDispatching() {
        var dispatchCount = 0
        val events = mutableListOf<String>()
        val dispatcher = MainThreadDispatcher(
            isMainThread = { true },
            dispatchToMain = { action ->
                dispatchCount++
                action()
            }
        )

        dispatcher.runOrPost {
            events.add("inline")
        }

        assertTrue(dispatcher.isOnMainThread())
        assertEquals(0, dispatchCount)
        assertEquals(listOf("inline"), events)
    }

    @Test
    fun runOrPost_whenOffMainThread_dispatchesOntoMainAndDoesNotRunInline() {
        var onMain = false
        val queued = ArrayDeque<() -> Unit>()
        val executionThreads = mutableListOf<Boolean>()
        val dispatcher = MainThreadDispatcher(
            isMainThread = { onMain },
            dispatchToMain = { action -> queued.addLast(action) }
        )

        dispatcher.runOrPost {
            executionThreads.add(onMain)
        }

        // Must not have executed on the background thread
        assertFalse(dispatcher.isOnMainThread())
        assertTrue(executionThreads.isEmpty())
        assertEquals(1, queued.size)

        // Drain on simulated main thread
        onMain = true
        while (queued.isNotEmpty()) {
            queued.removeFirst().invoke()
        }

        assertEquals(listOf(true), executionThreads)
    }

    @Test
    fun runOrPost_nestedCallsFromBackground_preserveSequentialOrderOnMain() {
        var onMain = false
        val queued = ArrayDeque<() -> Unit>()
        val events = mutableListOf<String>()
        lateinit var dispatcher: MainThreadDispatcher
        dispatcher = MainThreadDispatcher(
            isMainThread = { onMain },
            dispatchToMain = { action -> queued.addLast(action) }
        )

        dispatcher.runOrPost {
            events.add("outer_start")
            dispatcher.runOrPost {
                events.add("inner_inline")
            }
            events.add("outer_end")
        }

        assertTrue(events.isEmpty())
        assertEquals(1, queued.size)

        onMain = true
        while (queued.isNotEmpty()) {
            queued.removeFirst().invoke()
        }

        assertEquals(
            listOf("outer_start", "inner_inline", "outer_end"),
            events
        )
    }
}
