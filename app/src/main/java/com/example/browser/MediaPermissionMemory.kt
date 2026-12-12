package com.example.browser

import android.webkit.PermissionRequest
import java.net.URI
import java.util.Locale

enum class MediaPermissionResource {
    CAMERA,
    MICROPHONE
}

sealed interface MediaPermissionDecision {
    data object GrantImmediately : MediaPermissionDecision
    data object DenySilently : MediaPermissionDecision
    data object ShowPrompt : MediaPermissionDecision
}

/**
 * In-memory, per-process media capture permission decision cache separated by normal/incognito mode.
 * Normal and Incognito memories are strictly isolated; Incognito state is cleared when all
 * Incognito tabs close. Blocked decisions suppress repeat prompts for 60 seconds.
 */
class MediaPermissionMemory(
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val blockDurationMs: Long = DEFAULT_BLOCK_DURATION_MS
) {
    private data class Key(
        val host: String,
        val isIncognito: Boolean,
        val resource: MediaPermissionResource
    )

    private val allowed = mutableSetOf<Key>()
    private val blockedAtMs = mutableMapOf<Key, Long>()

    @Synchronized
    fun evaluate(
        origin: String,
        isIncognito: Boolean,
        needsCamera: Boolean,
        needsMicrophone: Boolean,
        hasCameraOsPermission: Boolean,
        hasMicrophoneOsPermission: Boolean
    ): MediaPermissionDecision {
        val requested = requestedResources(needsCamera, needsMicrophone)
        if (requested.isEmpty()) return MediaPermissionDecision.DenySilently

        val host = normalizeHost(origin)
        if (host.isEmpty()) return MediaPermissionDecision.ShowPrompt

        val now = clockMs()
        for (resource in requested) {
            val key = Key(host, isIncognito, resource)
            val blockedTime = blockedAtMs[key]
            if (blockedTime != null) {
                if (now - blockedTime < blockDurationMs) {
                    return MediaPermissionDecision.DenySilently
                } else {
                    blockedAtMs.remove(key)
                }
            }
        }

        val allAllowedInMemory = requested.all { resource ->
            Key(host, isIncognito, resource) in allowed
        }
        if (allAllowedInMemory) {
            val osGranted = (!needsCamera || hasCameraOsPermission) &&
                (!needsMicrophone || hasMicrophoneOsPermission)
            if (osGranted) {
                return MediaPermissionDecision.GrantImmediately
            }
        }

        return MediaPermissionDecision.ShowPrompt
    }

    @Synchronized
    fun recordDecision(
        origin: String,
        isIncognito: Boolean,
        needsCamera: Boolean,
        needsMicrophone: Boolean,
        allowed: Boolean
    ) {
        val host = normalizeHost(origin)
        if (host.isEmpty()) return
        val requested = requestedResources(needsCamera, needsMicrophone)
        if (requested.isEmpty()) return

        val now = clockMs()
        for (resource in requested) {
            val key = Key(host, isIncognito, resource)
            if (allowed) {
                blockedAtMs.remove(key)
                this.allowed.add(key)
            } else {
                this.allowed.remove(key)
                blockedAtMs[key] = now
            }
        }
    }

    @Synchronized
    fun clearIncognito() {
        allowed.removeAll { it.isIncognito }
        blockedAtMs.keys.removeAll { it.isIncognito }
    }

    @Synchronized
    fun clearAll() {
        allowed.clear()
        blockedAtMs.clear()
    }

    companion object {
        const val DEFAULT_BLOCK_DURATION_MS = 60_000L

        fun normalizeHost(origin: String): String {
            val trimmed = origin.trim()
            if (trimmed.isEmpty()) return ""
            val uriHost = try {
                URI(trimmed).host
            } catch (_: Exception) {
                null
            }
            val rawHost = uriHost?.takeIf { it.isNotBlank() }
                ?: trimmed.substringAfter("://", trimmed)
                    .substringBefore("/")
                    .substringBefore("?")
                    .substringBefore("#")
                    .substringBefore(":")
            return rawHost.trim().lowercase(Locale.US)
        }

        fun sameOrigin(first: String, second: String): Boolean {
            val h1 = normalizeHost(first)
            val h2 = normalizeHost(second)
            if (h1.isNotEmpty() && h2.isNotEmpty()) {
                return h1 == h2
            }
            return first.trim().equals(second.trim(), ignoreCase = true)
        }

        fun filterGrantableResources(
            requestedResources: Array<String>,
            allowCamera: Boolean,
            allowMicrophone: Boolean
        ): Array<String> {
            return requestedResources.filter { res ->
                (res == PermissionRequest.RESOURCE_VIDEO_CAPTURE && allowCamera) ||
                    (res == PermissionRequest.RESOURCE_AUDIO_CAPTURE && allowMicrophone)
            }.distinct().toTypedArray()
        }

        private fun requestedResources(
            needsCamera: Boolean,
            needsMicrophone: Boolean
        ): List<MediaPermissionResource> = buildList {
            if (needsCamera) add(MediaPermissionResource.CAMERA)
            if (needsMicrophone) add(MediaPermissionResource.MICROPHONE)
        }
    }
}
