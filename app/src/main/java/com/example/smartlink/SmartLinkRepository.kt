package com.example.smartlink

import com.example.browser.UrlClassifier
import com.example.firebase.FirebaseClientProvider
import com.example.firebase.FirebaseFunctionsGateway
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await

interface SmartLinkResolver {
    suspend fun resolveSmartLink(
        linkId: String,
        source: SmartLinkOpenSource,
        eventToken: String
    ): SmartLinkResolutionResult
}

/**
 * Resolves Smart Link IDs directly from Firestore (`smart_links/{linkId}`) without requiring
 * Firebase Cloud Functions (compatible with the Firebase Spark plan).
 */
class FirebaseSmartLinkRepository(
    private val firebaseProvider: FirebaseClientProvider
) : SmartLinkResolver {

    @Suppress("UNUSED_PARAMETER")
    constructor(
        firebaseProvider: FirebaseClientProvider,
        functionsGateway: FirebaseFunctionsGateway?
    ) : this(firebaseProvider)

    private val recordedAppOpenTokens = LinkedHashSet<String>()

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
                errorMessage = "That link format is invalid."
            )
        }

        val db = firebaseProvider.firestore
        if (!firebaseProvider.availability.isConfigured || db == null) {
            return SmartLinkResolutionResult(
                status = SmartLinkResolutionStatus.UNCONFIGURED,
                linkId = cleanId,
                errorMessage = null
            )
        }

        val resolution = try {
            val snapshot = db.collection(COLLECTION_SMART_LINKS)
                .document(cleanId)
                .get()
                .await()

            mapSmartLinkDocument(
                requestedLinkId = cleanId,
                documentId = snapshot.id,
                exists = snapshot.exists(),
                data = snapshot.data
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            mapFirestoreFailure(requestedLinkId = cleanId, error = e)
        }

        if (resolution.status == SmartLinkResolutionStatus.ACTIVE) {
            recordAppOpenBestEffort(
                db = db,
                linkId = resolution.linkId,
                eventToken = eventToken
            )
        }

        return resolution
    }

    private fun recordAppOpenBestEffort(
        db: FirebaseFirestore,
        linkId: String,
        eventToken: String
    ) {
        if (!markEventTokenRecorded(eventToken)) {
            return
        }
        runCatching {
            db.collection(COLLECTION_SMART_LINK_STATS)
                .document(linkId)
                .set(
                    mapOf(FIELD_APP_OPENS to FieldValue.increment(1L)),
                    SetOptions.merge()
                )
                .addOnFailureListener {
                    // Best-effort stats tracking; ignore any errors silently.
                }
        }
    }

    internal fun markEventTokenRecorded(eventToken: String): Boolean {
        val cleanToken = eventToken.trim().take(MAX_EVENT_TOKEN_LENGTH)
        if (cleanToken.isEmpty()) return true
        synchronized(recordedAppOpenTokens) {
            if (!recordedAppOpenTokens.add(cleanToken)) {
                return false
            }
            while (recordedAppOpenTokens.size > MAX_TRACKED_EVENT_TOKENS) {
                val iterator = recordedAppOpenTokens.iterator()
                if (iterator.hasNext()) {
                    iterator.next()
                    iterator.remove()
                }
            }
            return true
        }
    }

    companion object {
        const val COLLECTION_SMART_LINKS = "smart_links"
        const val COLLECTION_SMART_LINK_STATS = "smart_link_stats"
        const val FIELD_APP_OPENS = "appOpens"
        private const val MAX_EVENT_TOKEN_LENGTH = 96
        private const val MAX_TRACKED_EVENT_TOKENS = 512

        internal fun mapSmartLinkDocument(
            requestedLinkId: String,
            documentId: String?,
            exists: Boolean,
            data: Map<String, Any?>?
        ): SmartLinkResolutionResult {
            if (!exists || data == null) {
                return SmartLinkResolutionResult(
                    status = SmartLinkResolutionStatus.INVALID,
                    linkId = requestedLinkId,
                    errorMessage = "This link is invalid or could not be found."
                )
            }

            val resolvedId = documentId?.trim()?.takeIf { it.isNotEmpty() } ?: requestedLinkId

            if (data["active"] == false) {
                return SmartLinkResolutionResult(
                    status = SmartLinkResolutionStatus.DISABLED,
                    linkId = resolvedId,
                    errorMessage = "This link has been disabled by the publisher."
                )
            }

            val destination = (data["destinationUrl"] as? String)?.trim().orEmpty()
            if (!UrlClassifier.isValidExternalHttpUrl(destination)) {
                return SmartLinkResolutionResult(
                    status = SmartLinkResolutionStatus.INVALID,
                    linkId = resolvedId,
                    errorMessage = "Blocked an unsafe destination link."
                )
            }

            val safeThumb = (data["thumbnailUrl"] as? String)
                ?.trim()
                ?.takeIf { UrlClassifier.isValidExternalHttpUrl(it) }

            val showAd = (data["showAd"] as? Boolean) ?: false

            return SmartLinkResolutionResult(
                status = SmartLinkResolutionStatus.ACTIVE,
                linkId = resolvedId,
                originalUrl = destination,
                postTitle = (data["title"] as? String)?.trim()?.takeIf { it.isNotEmpty() },
                thumbnailUrl = safeThumb,
                campaignName = (data["campaignId"] as? String)?.trim()?.takeIf { it.isNotEmpty() },
                category = (data["category"] as? String)?.trim()?.takeIf { it.isNotEmpty() },
                showAd = showAd
            )
        }

        internal fun mapFirestoreFailure(
            requestedLinkId: String,
            error: Throwable
        ): SmartLinkResolutionResult {
            val firestoreException = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            return mapFailureByCode(
                requestedLinkId = requestedLinkId,
                errorCodeName = firestoreException?.code?.name,
                message = error.localizedMessage
            )
        }

        internal fun mapFailureByCode(
            requestedLinkId: String,
            errorCodeName: String?,
            message: String?
        ): SmartLinkResolutionResult {
            val isMissingOrDenied = errorCodeName == FirebaseFirestoreException.Code.PERMISSION_DENIED.name ||
                errorCodeName == FirebaseFirestoreException.Code.NOT_FOUND.name
            return if (isMissingOrDenied) {
                SmartLinkResolutionResult(
                    status = SmartLinkResolutionStatus.INVALID,
                    linkId = requestedLinkId,
                    errorMessage = "This link is invalid or could not be found."
                )
            } else {
                SmartLinkResolutionResult(
                    status = SmartLinkResolutionStatus.NETWORK_ERROR,
                    linkId = requestedLinkId,
                    errorMessage = message ?: "Unable to verify this link right now."
                )
            }
        }
    }
}
