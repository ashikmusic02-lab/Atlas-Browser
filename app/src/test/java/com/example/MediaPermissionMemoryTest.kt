package com.example

import android.webkit.PermissionRequest
import com.example.browser.MediaPermissionDecision
import com.example.browser.MediaPermissionMemory
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaPermissionMemoryTest {

    @Test
    fun `fresh host shows prompt and remembered allow grants immediately when OS permission exists`() {
        var nowMs = 1_000L
        val memory = MediaPermissionMemory(clockMs = { nowMs })

        assertEquals(
            MediaPermissionDecision.ShowPrompt,
            memory.evaluate(
                origin = "https://meet.example.com/",
                isIncognito = false,
                needsCamera = false,
                needsMicrophone = true,
                hasCameraOsPermission = false,
                hasMicrophoneOsPermission = true
            )
        )

        memory.recordDecision(
            origin = "https://meet.example.com/",
            isIncognito = false,
            needsCamera = false,
            needsMicrophone = true,
            allowed = true
        )

        assertEquals(
            MediaPermissionDecision.GrantImmediately,
            memory.evaluate(
                origin = "https://meet.example.com/room/123",
                isIncognito = false,
                needsCamera = false,
                needsMicrophone = true,
                hasCameraOsPermission = false,
                hasMicrophoneOsPermission = true
            )
        )

        // Requesting camera too requires prompting because only microphone was remembered
        assertEquals(
            MediaPermissionDecision.ShowPrompt,
            memory.evaluate(
                origin = "https://meet.example.com/",
                isIncognito = false,
                needsCamera = true,
                needsMicrophone = true,
                hasCameraOsPermission = true,
                hasMicrophoneOsPermission = true
            )
        )
    }

    @Test
    fun `remembered allow still prompts if Android OS runtime permission was revoked`() {
        val memory = MediaPermissionMemory()

        memory.recordDecision(
            origin = "https://voice.example.com",
            isIncognito = false,
            needsCamera = false,
            needsMicrophone = true,
            allowed = true
        )

        assertEquals(
            MediaPermissionDecision.ShowPrompt,
            memory.evaluate(
                origin = "https://voice.example.com",
                isIncognito = false,
                needsCamera = false,
                needsMicrophone = true,
                hasCameraOsPermission = false,
                hasMicrophoneOsPermission = false
            )
        )
    }

    @Test
    fun `remembered block denies silently for 60 seconds and then asks again`() {
        var nowMs = 10_000L
        val memory = MediaPermissionMemory(clockMs = { nowMs })

        memory.recordDecision(
            origin = "https://chat.example.com/",
            isIncognito = false,
            needsCamera = true,
            needsMicrophone = false,
            allowed = false
        )

        // Immediately and up to 59,999ms later: deny silently
        assertEquals(
            MediaPermissionDecision.DenySilently,
            memory.evaluate(
                origin = "https://chat.example.com/",
                isIncognito = false,
                needsCamera = true,
                needsMicrophone = false,
                hasCameraOsPermission = true,
                hasMicrophoneOsPermission = true
            )
        )

        nowMs += 59_999L
        assertEquals(
            MediaPermissionDecision.DenySilently,
            memory.evaluate(
                origin = "https://chat.example.com/",
                isIncognito = false,
                needsCamera = true,
                needsMicrophone = false,
                hasCameraOsPermission = true,
                hasMicrophoneOsPermission = true
            )
        )

        // At 60,000ms: block expired, prompt again
        nowMs += 1L
        assertEquals(
            MediaPermissionDecision.ShowPrompt,
            memory.evaluate(
                origin = "https://chat.example.com/",
                isIncognito = false,
                needsCamera = true,
                needsMicrophone = false,
                hasCameraOsPermission = true,
                hasMicrophoneOsPermission = true
            )
        )
    }

    @Test
    fun `normal and incognito permissions are isolated and incognito clears when tabs close`() {
        val memory = MediaPermissionMemory()

        // Allow in normal mode
        memory.recordDecision(
            origin = "https://video.example.com",
            isIncognito = false,
            needsCamera = true,
            needsMicrophone = true,
            allowed = true
        )

        // Incognito must NOT inherit normal grant
        assertEquals(
            MediaPermissionDecision.ShowPrompt,
            memory.evaluate(
                origin = "https://video.example.com",
                isIncognito = true,
                needsCamera = true,
                needsMicrophone = true,
                hasCameraOsPermission = true,
                hasMicrophoneOsPermission = true
            )
        )

        // Allow in incognito mode for a separate site
        memory.recordDecision(
            origin = "https://secret.example.com",
            isIncognito = true,
            needsCamera = false,
            needsMicrophone = true,
            allowed = true
        )

        // Normal mode must NOT inherit incognito grant
        assertEquals(
            MediaPermissionDecision.ShowPrompt,
            memory.evaluate(
                origin = "https://secret.example.com",
                isIncognito = false,
                needsCamera = false,
                needsMicrophone = true,
                hasCameraOsPermission = true,
                hasMicrophoneOsPermission = true
            )
        )

        // Incognito mode remembers its own grant while incognito tabs remain open
        assertEquals(
            MediaPermissionDecision.GrantImmediately,
            memory.evaluate(
                origin = "https://secret.example.com",
                isIncognito = true,
                needsCamera = false,
                needsMicrophone = true,
                hasCameraOsPermission = false,
                hasMicrophoneOsPermission = true
            )
        )

        // Closing all incognito tabs clears incognito grants & blocks but preserves normal grants
        memory.clearIncognito()

        assertEquals(
            MediaPermissionDecision.ShowPrompt,
            memory.evaluate(
                origin = "https://secret.example.com",
                isIncognito = true,
                needsCamera = false,
                needsMicrophone = true,
                hasCameraOsPermission = false,
                hasMicrophoneOsPermission = true
            )
        )
        assertEquals(
            MediaPermissionDecision.GrantImmediately,
            memory.evaluate(
                origin = "https://video.example.com",
                isIncognito = false,
                needsCamera = true,
                needsMicrophone = true,
                hasCameraOsPermission = true,
                hasMicrophoneOsPermission = true
            )
        )
    }

    @Test
    fun `filterGrantableResources grants only requested and allowed capture resources`() {
        val requestedAll = arrayOf(
            PermissionRequest.RESOURCE_AUDIO_CAPTURE,
            PermissionRequest.RESOURCE_VIDEO_CAPTURE,
            PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID
        )

        assertArrayEquals(
            arrayOf(PermissionRequest.RESOURCE_AUDIO_CAPTURE),
            MediaPermissionMemory.filterGrantableResources(
                requestedResources = requestedAll,
                allowCamera = false,
                allowMicrophone = true
            )
        )

        assertArrayEquals(
            arrayOf(
                PermissionRequest.RESOURCE_AUDIO_CAPTURE,
                PermissionRequest.RESOURCE_VIDEO_CAPTURE
            ),
            MediaPermissionMemory.filterGrantableResources(
                requestedResources = requestedAll,
                allowCamera = true,
                allowMicrophone = true
            )
        )

        assertArrayEquals(
            emptyArray<String>(),
            MediaPermissionMemory.filterGrantableResources(
                requestedResources = arrayOf(PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID),
                allowCamera = true,
                allowMicrophone = true
            )
        )
    }

    @Test
    fun `origin matching normalizes scheme case and port`() {
        assertTrue(
            MediaPermissionMemory.sameOrigin(
                "https://Example.COM:443/",
                "https://example.com"
            )
        )
        assertFalse(
            MediaPermissionMemory.sameOrigin(
                "https://app.example.com/",
                "https://www.example.com/"
            )
        )
    }

    @Test
    fun `crash report formatting includes all required metadata and stack trace`() {
        val report = CrashReporter.formatCrashReport(
            threadName = "main (id=2)",
            appVersion = "1.0 (1)",
            androidVersion = "Android 15 (API 35)",
            deviceModel = "Google Pixel",
            timestamp = "2026-12-11 18:00:00.000 +0000",
            throwable = IllegalStateException("Test sign-in failure")
        )
        assertTrue(report.contains("Timestamp: 2026-12-11 18:00:00.000 +0000"))
        assertTrue(report.contains("App Version: 1.0 (1)"))
        assertTrue(report.contains("Android Version: Android 15 (API 35)"))
        assertTrue(report.contains("Device Model: Google Pixel"))
        assertTrue(report.contains("Thread: main (id=2)"))
        assertTrue(report.contains("IllegalStateException: Test sign-in failure"))
    }
}
