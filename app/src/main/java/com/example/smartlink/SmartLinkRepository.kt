package com.example.smartlink

import com.example.browser.UrlClassifier
import com.example.firebase.FirebaseClientProvider
import com.example.firebase.FirebaseFunctionsGateway

interface SmartLinkResolver {
    suspend fun resolveSmartLink(
        linkId: String,
        source: SmartLinkOpenSource,
        eventToken: String
    ): SmartLinkResolutionResult
}

/**
 * Resolves Smart Link IDs via trusted Firebase Cloud Functions (`resolveSmartLink`)
 * without exposing direct client read/write access to `smart_links` or Admin metadata.
 */
class FirebaseSmartLinkRepository(
    private val firebaseProvider: FirebaseClientProvider,
    private val functionsGateway: FirebaseFunctionsGateway
) : SmartLinkResolver {

    override suspend fun resolveSmartLink(
        linkId: String,
        source: SmartLinkOpenSource,
        eventToken: String
    ): SmartLinkResolutionResult {
        val cleanId = linkId.trim()
        if (!SmartLinkParser.isValidLinkId(cleanId)) {
            return SmartLinkResolutionResult(
                status = SmartLinkResolutionStatus.INVALID,
                linkId = cleanId,
                errorMessage = "That Smart Link format is invalid."
            )
        }

        if (!firebaseProvider.availability.isConfigured || !functionsGateway.isAvailable) {
            return SmartLinkResolutionResult(
                status = SmartLinkResolutionStatus.UNCONFIGURED,
                linkId = cleanId,
                errorMessage = "Connect Firebase (google-services.json) to open Smart Links."
            )
        }

        val result = functionsGateway.callFunction(
            functionName = FUNCTION_RESOLVE_SMART_LINK,
            payload = mapOf(
                "linkId" to cleanId,
                "source" to source.wireValue,
                "eventToken" to eventToken.take(96)
            )
        )

        return result.fold(
            onSuccess = { data -> parseCallableResponse(cleanId, data) },
            onFailure = { error ->
                SmartLinkResolutionResult(
                    status = SmartLinkResolutionStatus.NETWORK_ERROR,
                    linkId = cleanId,
                    errorMessage = error.localizedMessage ?: "Unable to verify this Smart Link right now."
                )
            }
        )
    }

    companion object {
        const val FUNCTION_RESOLVE_SMART_LINK = "resolveSmartLink"

        internal fun parseCallableResponse(
            requestedLinkId: String,
            rawData: Any?
        ): SmartLinkResolutionResult {
            val map = rawData as? Map<*, *> ?: return SmartLinkResolutionResult(
                status = SmartLinkResolutionStatus.INVALID,
                linkId = requestedLinkId,
                errorMessage = "Received an unexpected response from the Smart Link service."
            )

            val statusRaw = (map["status"] as? String)?.trim()?.uppercase()
            val mappedStatus = when (statusRaw) {
                "ACTIVE" -> SmartLinkResolutionStatus.ACTIVE
                "DISABLED" -> SmartLinkResolutionStatus.DISABLED
                "EXPIRED" -> SmartLinkResolutionStatus.EXPIRED
                "INVALID" -> SmartLinkResolutionStatus.INVALID
                else -> if (map["valid"] == true) SmartLinkResolutionStatus.ACTIVE else SmartLinkResolutionStatus.INVALID
            }

            if (mappedStatus != SmartLinkResolutionStatus.ACTIVE) {
                val friendlyMessage = when (mappedStatus) {
                    SmartLinkResolutionStatus.EXPIRED -> "This Smart Link has expired and is no longer active."
                    SmartLinkResolutionStatus.DISABLED -> "This Smart Link has been disabled by the publisher."
                    else -> "This Smart Link is invalid or could not be found."
                }
                return SmartLinkResolutionResult(
                    status = mappedStatus,
                    linkId = requestedLinkId,
                    errorMessage = friendlyMessage
                )
            }

            val destination = (map["originalUrl"] as? String)?.trim().orEmpty()
            if (!UrlClassifier.isValidExternalHttpUrl(destination)) {
                return SmartLinkResolutionResult(
                    status = SmartLinkResolutionStatus.INVALID,
                    linkId = requestedLinkId,
                    errorMessage = "Blocked an unsafe Smart Link destination."
                )
            }

            val safeThumb = (map["thumbnailUrl"] as? String)
                ?.trim()
                ?.takeIf { UrlClassifier.isValidExternalHttpUrl(it) }

            return SmartLinkResolutionResult(
                status = SmartLinkResolutionStatus.ACTIVE,
                linkId = (map["linkId"] as? String)?.trim().takeIf { !it.isNullOrBlank() } ?: requestedLinkId,
                originalUrl = destination,
                postTitle = (map["postTitle"] as? String)?.trim()?.takeIf { it.isNotEmpty() },
                thumbnailUrl = safeThumb,
                campaignName = (map["campaignName"] as? String)?.trim()?.takeIf { it.isNotEmpty() },
                category = (map["category"] as? String)?.trim()?.takeIf { it.isNotEmpty() }
            )
        }
    }
}
