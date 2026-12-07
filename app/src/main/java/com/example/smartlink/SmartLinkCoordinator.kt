package com.example.smartlink

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

interface SmartLinkStateStore {
    suspend fun getOrCreateInstallNonce(): String
    suspend fun hasCompletedInstallReferrerCheck(): Boolean
    suspend fun getInstallReferrerAttemptCount(): Int
    suspend fun incrementInstallReferrerAttempt(): Int
    suspend fun markInstallReferrerCompleted(consumedLinkId: String?)
    suspend fun getConsumedDeferredLinkId(): String?
}

sealed interface SmartLinkAction {
    data class OpenStandardUrl(val url: String) : SmartLinkAction
    data class IgnoredDuplicate(val linkId: String) : SmartLinkAction
    data class Navigate(
        val destinationUrl: String,
        val titleHint: String?,
        val linkId: String,
        val campaignName: String?,
        val isDeferred: Boolean,
        val showAd: Boolean = false
    ) : SmartLinkAction
    data class ShowNotice(val notice: SmartLinkNotice) : SmartLinkAction
}

/**
 * Coordinates App Link URI parsing, duplicate-navigation prevention, and one-time
 * Play Install Referrer deferred deep-link resolution for [com.example.ui.BrowserViewModel].
 */
class SmartLinkCoordinator(
    private val smartLinkResolver: SmartLinkResolver,
    private val installReferrerSource: InstallReferrerSource,
    private val stateStore: SmartLinkStateStore,
    private val configuredSmartLinkDomain: () -> String?,
    private val firebaseProjectId: () -> String?,
    private val clockMillis: () -> Long = { System.currentTimeMillis() },
    private val duplicateWindowMs: Long = 1_500L
) {
    private val recentDispatches = ConcurrentHashMap<String, Long>()
    private val inFlightLinks = ConcurrentHashMap.newKeySet<String>()
    private val eventSequence = AtomicLong(0L)

    fun allowedHosts(): Set<String> = SmartLinkParser.buildAllowedHosts(
        configuredSmartLinkDomain = configuredSmartLinkDomain(),
        firebaseProjectId = firebaseProjectId()
    )

    fun parseSmartLink(url: String?): ParsedSmartLink? =
        SmartLinkParser.parseSmartLinkUri(url, allowedHosts())

    suspend fun handleIncomingUrl(url: String): SmartLinkAction {
        val parsed = parseSmartLink(url) ?: return SmartLinkAction.OpenStandardUrl(url)
        return resolveByIdWithDedupe(parsed.linkId, fallbackStandardUrl = url)
    }

    suspend fun openSmartLinkById(linkId: String): SmartLinkAction {
        val cleanId = linkId.trim()
        if (!SmartLinkParser.isValidLinkId(cleanId)) {
            return SmartLinkAction.ShowNotice(
                SmartLinkNotice(
                    linkId = cleanId,
                    title = "Invalid Link",
                    message = "This link is invalid or is no longer available.",
                    canRetry = false
                )
            )
        }
        return resolveByIdWithDedupe(cleanId)
    }

    private suspend fun resolveByIdWithDedupe(
        linkId: String,
        fallbackStandardUrl: String? = null
    ): SmartLinkAction {
        val now = clockMillis()
        val previousTime = recentDispatches[linkId]
        if (previousTime != null && (now - previousTime) < duplicateWindowMs) {
            return SmartLinkAction.IgnoredDuplicate(linkId)
        }
        if (!inFlightLinks.add(linkId)) {
            return SmartLinkAction.IgnoredDuplicate(linkId)
        }
        recentDispatches[linkId] = now

        return try {
            val nonce = stateStore.getOrCreateInstallNonce()
            val seq = eventSequence.incrementAndGet()
            val resolution = smartLinkResolver.resolveSmartLink(
                linkId = linkId,
                source = SmartLinkOpenSource.APP_LINK,
                eventToken = "${nonce}_app_${seq}"
            )
            mapResolutionToAction(
                resolution = resolution,
                isDeferred = false,
                fallbackStandardUrl = fallbackStandardUrl
            )
        } finally {
            inFlightLinks.remove(linkId)
        }
    }

    suspend fun retrySmartLink(linkId: String): SmartLinkAction {
        if (!inFlightLinks.add(linkId)) {
            return SmartLinkAction.IgnoredDuplicate(linkId)
        }
        recentDispatches[linkId] = clockMillis()
        return try {
            val nonce = stateStore.getOrCreateInstallNonce()
            val seq = eventSequence.incrementAndGet()
            val resolution = smartLinkResolver.resolveSmartLink(
                linkId = linkId,
                source = SmartLinkOpenSource.APP_LINK,
                eventToken = "${nonce}_retry_${seq}"
            )
            mapResolutionToAction(resolution, isDeferred = false)
        } finally {
            inFlightLinks.remove(linkId)
        }
    }

    suspend fun checkDeferredSmartLinkOnFirstLaunch(
        skipNavigationDueToDirectIntent: Boolean = false
    ): SmartLinkAction? {
        if (stateStore.hasCompletedInstallReferrerCheck()) {
            return null
        }

        when (val fetchResult = installReferrerSource.fetchInstallReferrer()) {
            is InstallReferrerFetchResult.TransientError -> {
                val attempts = stateStore.incrementInstallReferrerAttempt()
                if (attempts >= MAX_REFERRER_ATTEMPTS) {
                    stateStore.markInstallReferrerCompleted(null)
                }
                return null
            }

            is InstallReferrerFetchResult.EmptyOrUnsupported -> {
                stateStore.markInstallReferrerCompleted(null)
                return null
            }

            is InstallReferrerFetchResult.Available -> {
                val payload = SmartLinkParser.parseInstallReferrer(
                    rawReferrer = fetchResult.rawReferrer,
                    clickTimestampSeconds = fetchResult.clickTimestampSeconds,
                    installBeginTimestampSeconds = fetchResult.installBeginTimestampSeconds,
                    currentTimeSeconds = clockMillis() / 1000L
                )
                if (payload == null) {
                    stateStore.markInstallReferrerCompleted(null)
                    return null
                }

                val alreadyConsumed = stateStore.getConsumedDeferredLinkId()
                if (alreadyConsumed == payload.smartLinkId) {
                    stateStore.markInstallReferrerCompleted(alreadyConsumed)
                    return null
                }

                if (skipNavigationDueToDirectIntent) {
                    stateStore.markInstallReferrerCompleted(payload.smartLinkId)
                    return null
                }

                val nonce = stateStore.getOrCreateInstallNonce()
                val resolution = smartLinkResolver.resolveSmartLink(
                    linkId = payload.smartLinkId,
                    source = SmartLinkOpenSource.INSTALL_REFERRER,
                    eventToken = "${nonce}_deferred_${payload.smartLinkId}"
                )

                if (resolution.status == SmartLinkResolutionStatus.NETWORK_ERROR) {
                    val attempts = stateStore.incrementInstallReferrerAttempt()
                    if (attempts >= MAX_REFERRER_ATTEMPTS) {
                        stateStore.markInstallReferrerCompleted(payload.smartLinkId)
                    }
                    return mapResolutionToAction(resolution, isDeferred = true)
                }

                stateStore.markInstallReferrerCompleted(payload.smartLinkId)
                return mapResolutionToAction(resolution, isDeferred = true)
            }
        }
    }

    private fun mapResolutionToAction(
        resolution: SmartLinkResolutionResult,
        isDeferred: Boolean,
        fallbackStandardUrl: String? = null
    ): SmartLinkAction {
        val destination = resolution.originalUrl
        if (resolution.status == SmartLinkResolutionStatus.ACTIVE && !destination.isNullOrBlank()) {
            return SmartLinkAction.Navigate(
                destinationUrl = destination,
                titleHint = resolution.postTitle,
                linkId = resolution.linkId,
                campaignName = resolution.campaignName,
                isDeferred = isDeferred,
                showAd = resolution.showAd
            )
        }

        if (resolution.status == SmartLinkResolutionStatus.UNCONFIGURED) {
            return if (!fallbackStandardUrl.isNullOrBlank()) {
                SmartLinkAction.OpenStandardUrl(fallbackStandardUrl)
            } else {
                SmartLinkAction.IgnoredDuplicate(resolution.linkId)
            }
        }

        val (title, defaultMessage, canRetry) = when (resolution.status) {
            SmartLinkResolutionStatus.EXPIRED -> Triple(
                "Link Expired",
                "This link has expired and can no longer be opened.",
                false
            )
            SmartLinkResolutionStatus.DISABLED -> Triple(
                "Link Unavailable",
                "This link has been disabled by its publisher.",
                false
            )
            SmartLinkResolutionStatus.NETWORK_ERROR -> Triple(
                "Connection Needed",
                "Check your internet connection and try opening this link again.",
                true
            )
            else -> Triple(
                "Invalid Link",
                "This link is invalid or is no longer available.",
                false
            )
        }

        return SmartLinkAction.ShowNotice(
            SmartLinkNotice(
                linkId = resolution.linkId,
                title = title,
                message = resolution.errorMessage ?: defaultMessage,
                canRetry = canRetry
            )
        )
    }

    private companion object {
        const val MAX_REFERRER_ATTEMPTS = 3
    }
}
