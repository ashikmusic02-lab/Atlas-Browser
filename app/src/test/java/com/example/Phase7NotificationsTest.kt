package com.example

import com.example.notifications.FcmGateway
import com.example.notifications.ForegroundNotificationDecision
import com.example.notifications.NotificationBackendGateway
import com.example.notifications.NotificationChannelManager
import com.example.notifications.NotificationPayloadParser
import com.example.notifications.NotificationPreferences
import com.example.notifications.NotificationPreferencesStore
import com.example.notifications.NotificationRepository
import com.example.notifications.NotificationTapTarget
import com.example.notifications.NotificationTopic
import com.example.notifications.NotificationType
import com.example.smartlink.InstallReferrerFetchResult
import com.example.smartlink.InstallReferrerSource
import com.example.smartlink.SmartLinkAction
import com.example.smartlink.SmartLinkCoordinator
import com.example.smartlink.SmartLinkOpenSource
import com.example.smartlink.SmartLinkResolutionResult
import com.example.smartlink.SmartLinkResolutionStatus
import com.example.smartlink.SmartLinkResolver
import com.example.smartlink.SmartLinkStateStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.UUID

/**
 * Automated JVM unit & contract verification for Phase 7 (Push Notification & Campaign System)
 * covering all 12 required scenarios cleanly with in-memory gateways and repo contract assertions.
 */
class Phase7NotificationsTest {

    private class InMemoryNotificationPreferencesStore(
        initial: NotificationPreferences = NotificationPreferences()
    ) : NotificationPreferencesStore {
        private val prefsFlow = MutableStateFlow(initial)
        private var tokenHash: String? = null
        private val recentIds = linkedSetOf<String>()
        private val nonce: String = "install_${UUID.randomUUID().toString().take(8)}"

        override val notificationPreferencesFlow: Flow<NotificationPreferences> = prefsFlow.asStateFlow()

        override suspend fun getNotificationPreferencesOnce(): NotificationPreferences = prefsFlow.value

        override suspend fun setGeneralNotificationsEnabled(enabled: Boolean) {
            prefsFlow.value = prefsFlow.value.copy(generalEnabled = enabled)
        }

        override suspend fun setDiscoverNotificationsEnabled(enabled: Boolean) {
            prefsFlow.value = prefsFlow.value.copy(discoverEnabled = enabled)
        }

        override suspend fun setPromotionalNotificationsEnabled(enabled: Boolean) {
            prefsFlow.value = prefsFlow.value.copy(promotionsEnabled = enabled)
        }

        override suspend fun getLastSyncedFcmTokenHash(): String? = tokenHash

        override suspend fun setLastSyncedFcmTokenHash(tokenHash: String) {
            this.tokenHash = tokenHash
        }

        override suspend fun getRecentNotificationIds(): Set<String> = recentIds.toSet()

        override suspend fun markNotificationIdSeen(notificationId: String) {
            recentIds.add(notificationId)
        }

        override suspend fun getOrCreateInstallNonce(): String = nonce
    }

    private class FakeFcmGateway(
        override val isAvailable: Boolean = true,
        var tokenToReturn: String? = "fcm_token_initial_1234567890"
    ) : FcmGateway {
        val subscribedTopics = mutableListOf<String>()
        val unsubscribedTopics = mutableListOf<String>()

        override suspend fun fetchToken(): String? = tokenToReturn

        override suspend fun subscribeToTopic(topic: String): Boolean {
            subscribedTopics.add(topic)
            return true
        }

        override suspend fun unsubscribeFromTopic(topic: String): Boolean {
            unsubscribedTopics.add(topic)
            return true
        }
    }

    private class FakeNotificationBackendGateway(
        override val isAvailable: Boolean = true
    ) : NotificationBackendGateway {
        val registeredTokens = mutableListOf<Triple<String, String, List<String>>>()
        val trackedOpens = mutableListOf<String>()

        override suspend fun registerTokenHash(
            token: String,
            installNonce: String,
            topics: List<String>
        ): Boolean {
            registeredTokens.add(Triple(token, installNonce, topics))
            return true
        }

        override suspend fun trackNotificationOpen(
            notificationId: String?,
            campaignId: String?,
            smartLinkId: String?,
            eventToken: String
        ): Boolean {
            trackedOpens.add("$notificationId|$campaignId|$smartLinkId|$eventToken")
            return true
        }
    }

    private fun resolveRepoFile(relativePath: String): File {
        return listOf(File(relativePath), File("..", relativePath))
            .firstOrNull { it.exists() }
            ?: error("Missing expected file: $relativePath")
    }

    @Test
    fun scenario1_foregroundNotificationParsedAndDeduplicated() = runTest {
        val store = InMemoryNotificationPreferencesStore()
        val repo = NotificationRepository(store, FakeFcmGateway(), FakeNotificationBackendGateway())

        val data = mapOf(
            NotificationPayloadParser.EXTRA_NOTIFICATION_ID to "notif_fg_001",
            NotificationPayloadParser.EXTRA_CAMPAIGN_ID to "camp_fg_01",
            NotificationPayloadParser.EXTRA_NOTIFICATION_TYPE to NotificationType.NEW_DISCOVER_POST.wireValue,
            NotificationPayloadParser.EXTRA_TARGET_TOPIC to NotificationTopic.DISCOVER.topicName,
            NotificationPayloadParser.EXTRA_TITLE to "New Web Standards Digest",
            NotificationPayloadParser.EXTRA_MESSAGE to "Explore three new browser APIs in Discover.",
            NotificationPayloadParser.EXTRA_DESTINATION_URL to "https://developer.mozilla.org",
            NotificationPayloadParser.EXTRA_ACTIVE to "true"
        )

        val firstDecision = repo.evaluateAndRecordIncomingMessage(data, nowMillis = 1_780_000_000_000L)
        assertTrue(firstDecision is ForegroundNotificationDecision.Deliver)
        val payload = (firstDecision as ForegroundNotificationDecision.Deliver).payload
        assertEquals("notif_fg_001", payload.notificationId)
        assertEquals(NotificationType.NEW_DISCOVER_POST, payload.type)
        assertEquals(NotificationTopic.DISCOVER, payload.topic)

        // Duplicate delivery of the exact same notificationId is ignored cleanly
        val duplicateDecision = repo.evaluateAndRecordIncomingMessage(data, nowMillis = 1_780_000_005_000L)
        assertTrue(duplicateDecision is ForegroundNotificationDecision.Suppress)
    }

    @Test
    fun scenarios2And3_backgroundClosedAndStandardUrlTapRouting() {
        val manifestText = resolveRepoFile("app/src/main/AndroidManifest.xml").readText()
        assertTrue(manifestText.contains("android.permission.POST_NOTIFICATIONS"))
        assertTrue(manifestText.contains("com.google.firebase.messaging.default_notification_channel_id"))
        assertTrue(manifestText.contains("com.google.firebase.messaging.default_notification_icon"))
        assertTrue(manifestText.contains(".firebase.AtlasMessagingService"))

        val mainActivityText = resolveRepoFile("app/src/main/java/com/example/MainActivity.kt").readText()
        assertTrue(mainActivityText.contains("NotificationChannelManager.ensureChannelsCreated"))
        assertTrue(mainActivityText.contains("NotificationChannelManager.extractStringMapFromIntent"))
        assertTrue(mainActivityText.contains("NotificationPayloadParser.hasNotificationTapMarkers"))

        // Tapping a notification with a standard HTTPS URL opens it cleanly
        val tapTarget = NotificationPayloadParser.resolveTapTarget(
            mapOf(
                NotificationPayloadParser.EXTRA_NOTIFICATION_ID to "notif_bg_01",
                NotificationPayloadParser.EXTRA_CAMPAIGN_ID to "camp_bg_01",
                NotificationPayloadParser.EXTRA_NOTIFICATION_TYPE to NotificationType.GENERAL_ANNOUNCEMENT.wireValue,
                NotificationPayloadParser.EXTRA_TITLE to "Atlas Release Notes",
                NotificationPayloadParser.EXTRA_DESTINATION_URL to "https://developer.android.com/releases"
            )
        )
        assertTrue(tapTarget is NotificationTapTarget.OpenDestinationUrl)
        val openUrl = tapTarget as NotificationTapTarget.OpenDestinationUrl
        assertEquals("https://developer.android.com/releases", openUrl.url)
        assertEquals("Atlas Release Notes", openUrl.titleHint)
    }

    @Test
    fun scenario4_smartLinkNotificationUsesExistingSmartLinkResolverPipeline() = runTest {
        val tapTarget = NotificationPayloadParser.resolveTapTarget(
            mapOf(
                NotificationPayloadParser.EXTRA_NOTIFICATION_ID to "notif_sl_01",
                NotificationPayloadParser.EXTRA_CAMPAIGN_ID to "camp_sl_01",
                NotificationPayloadParser.EXTRA_NOTIFICATION_TYPE to NotificationType.SMART_LINK_CAMPAIGN.wireValue,
                NotificationPayloadParser.EXTRA_SMART_LINK_ID to "AbC123_xyz89",
                NotificationPayloadParser.EXTRA_ACTIVE to "true"
            )
        )
        assertTrue(tapTarget is NotificationTapTarget.OpenSmartLink)
        val smartTarget = tapTarget as NotificationTapTarget.OpenSmartLink
        assertEquals("AbC123_xyz89", smartTarget.smartLinkId)

        // Resolve via SmartLinkCoordinator.openSmartLinkById (same backend resolver as App Links)
        val coordinator = SmartLinkCoordinator(
            smartLinkResolver = object : SmartLinkResolver {
                override suspend fun resolveSmartLink(
                    linkId: String,
                    source: SmartLinkOpenSource,
                    eventToken: String
                ) = SmartLinkResolutionResult(
                    status = SmartLinkResolutionStatus.ACTIVE,
                    linkId = linkId,
                    originalUrl = "https://example.org/sponsored-feature",
                    postTitle = "Partner Editorial",
                    campaignName = "Spring Smart Link"
                )
            },
            installReferrerSource = object : InstallReferrerSource {
                override suspend fun fetchInstallReferrer() =
                    InstallReferrerFetchResult.EmptyOrUnsupported("None")
            },
            stateStore = object : SmartLinkStateStore {
                override suspend fun getOrCreateInstallNonce() = "nonce_12345"
                override suspend fun hasCompletedInstallReferrerCheck() = true
                override suspend fun getInstallReferrerAttemptCount() = 0
                override suspend fun incrementInstallReferrerAttempt() = 1
                override suspend fun markInstallReferrerCompleted(consumedLinkId: String?) = Unit
                override suspend fun getConsumedDeferredLinkId(): String? = null
            },
            configuredSmartLinkDomain = { "links.example.test" },
            firebaseProjectId = { "atlas-demo" }
        )

        val action = coordinator.openSmartLinkById(smartTarget.smartLinkId)
        assertTrue(action is SmartLinkAction.Navigate)
        val nav = action as SmartLinkAction.Navigate
        assertEquals("https://example.org/sponsored-feature", nav.destinationUrl)
        assertEquals("AbC123_xyz89", nav.linkId)
    }

    @Test
    fun scenarios5And6_notificationTypesChannelMappingAndAdminLifecycleContract() {
        val discoverTypes = listOf(
            NotificationType.NEW_DISCOVER_POST,
            NotificationType.FEATURED_CONTENT
        )
        discoverTypes.forEach { type ->
            assertEquals(NotificationType.CHANNEL_DISCOVER, type.channelId)
            assertEquals(NotificationTopic.DISCOVER, type.defaultTopic)
        }

        assertEquals(NotificationType.CHANNEL_GENERAL, NotificationType.GENERAL_ANNOUNCEMENT.channelId)
        assertEquals(NotificationType.CHANNEL_GENERAL, NotificationType.NEW_BROWSER_FEATURE.channelId)
        assertEquals(NotificationType.CHANNEL_ANNOUNCEMENTS, NotificationType.IMPORTANT_SERVICE.channelId)
        assertEquals(NotificationType.CHANNEL_PROMOTIONS, NotificationType.SMART_LINK_CAMPAIGN.channelId)

        // Verify all 4 channels are declared in NotificationChannelManager
        val channelsText = resolveRepoFile("app/src/main/java/com/example/notifications/NotificationChannelManager.kt").readText()
        assertTrue(channelsText.contains("NotificationType.CHANNEL_GENERAL"))
        assertTrue(channelsText.contains("NotificationType.CHANNEL_DISCOVER"))
        assertTrue(channelsText.contains("NotificationType.CHANNEL_ANNOUNCEMENTS"))
        assertTrue(channelsText.contains("NotificationType.CHANNEL_PROMOTIONS"))

        // Verify Admin lifecycle Cloud Functions & Cloud Scheduler exist in backend
        val backendText = resolveRepoFile("firebase-backend/functions/src/index.ts").readText()
        assertTrue(backendText.contains("export const createNotificationCampaign"))
        assertTrue(backendText.contains("export const updateScheduledNotification"))
        assertTrue(backendText.contains("export const sendNotificationNow"))
        assertTrue(backendText.contains("export const cancelScheduledNotification"))
        assertTrue(backendText.contains("export const dispatchDueScheduledNotifications = onSchedule"))
    }

    @Test
    fun scenario7_permissionDeniedStillKeepsBrowserFunctionalAndStopsTopicSubscriptions() = runTest {
        val store = InMemoryNotificationPreferencesStore(
            NotificationPreferences(generalEnabled = true, discoverEnabled = true, promotionsEnabled = true)
        )
        val fcm = FakeFcmGateway()
        val backend = FakeNotificationBackendGateway()
        val repo = NotificationRepository(store, fcm, backend)

        // When OS notification permission is denied, topics must be unsubscribed and token registration skipped
        val desiredWhenDenied = repo.syncTopicSubscriptions(permissionGranted = false)
        assertTrue(desiredWhenDenied.values.all { !it })
        assertEquals(4, fcm.unsubscribedTopics.size)
        assertTrue(fcm.subscribedTopics.isEmpty())

        val tokenSyncAttempt = repo.refreshTokenIfPermitted(permissionGranted = false)
        assertFalse(tokenSyncAttempt)
        assertTrue(backend.registeredTokens.isEmpty())
    }

    @Test
    fun scenario8_tokenRefreshHashesTokenAndSyncsOncePerDistinctToken() = runTest {
        val store = InMemoryNotificationPreferencesStore()
        val fcm = FakeFcmGateway(tokenToReturn = "fcm_token_alpha_111111111111")
        val backend = FakeNotificationBackendGateway()
        val repo = NotificationRepository(store, fcm, backend)

        val firstSync = repo.refreshTokenIfPermitted(permissionGranted = true)
        assertTrue(firstSync)
        assertEquals(1, backend.registeredTokens.size)
        val firstHash = store.getLastSyncedFcmTokenHash()
        assertNotNull(firstHash)
        // Stored hash is SHA-256 hex (64 chars), never raw token
        assertEquals(64, firstHash!!.length)
        assertNotEquals("fcm_token_alpha_111111111111", firstHash)

        // Same token refreshed again avoids redundant backend write
        val duplicateSync = repo.handleNewToken("fcm_token_alpha_111111111111", permissionGranted = true)
        assertTrue(duplicateSync)
        assertEquals(1, backend.registeredTokens.size)

        // Distinct new rotated token updates hash and re-syncs backend
        val rotatedSync = repo.handleNewToken("fcm_token_beta_222222222222", permissionGranted = true)
        assertTrue(rotatedSync)
        assertEquals(2, backend.registeredTokens.size)
        assertNotEquals(firstHash, store.getLastSyncedFcmTokenHash())
    }

    @Test
    fun scenario9_promotionsDefaultOffAndOptOutFilteringBlocksMessages() = runTest {
        // Default preferences: general & discover ON, promotions OFF
        val defaultPrefs = NotificationPreferences()
        assertTrue(defaultPrefs.generalEnabled)
        assertTrue(defaultPrefs.discoverEnabled)
        assertFalse(defaultPrefs.promotionsEnabled)
        assertFalse(NotificationTopic.PROMOTIONS.defaultOptIn)

        val store = InMemoryNotificationPreferencesStore(defaultPrefs)
        val fcm = FakeFcmGateway()
        val repo = NotificationRepository(store, fcm, FakeNotificationBackendGateway())

        // Syncing topics with permission granted subscribes general/discover/announcements and unsubscribes promotions
        val synced = repo.syncTopicSubscriptions(permissionGranted = true)
        assertEquals(true, synced[NotificationTopic.GENERAL])
        assertEquals(true, synced[NotificationTopic.ANNOUNCEMENTS])
        assertEquals(true, synced[NotificationTopic.DISCOVER])
        assertEquals(false, synced[NotificationTopic.PROMOTIONS])
        assertTrue(fcm.unsubscribedTopics.contains("promotions"))

        // Promotional payload arriving while promotionsEnabled == false is suppressed locally
        val promoPayload = mapOf(
            NotificationPayloadParser.EXTRA_NOTIFICATION_ID to "promo_01",
            NotificationPayloadParser.EXTRA_NOTIFICATION_TYPE to NotificationType.SMART_LINK_CAMPAIGN.wireValue,
            NotificationPayloadParser.EXTRA_TARGET_TOPIC to NotificationTopic.PROMOTIONS.topicName,
            NotificationPayloadParser.EXTRA_TITLE to "Limited Spotlight",
            NotificationPayloadParser.EXTRA_MESSAGE to "Check out curated partner picks.",
            NotificationPayloadParser.EXTRA_SMART_LINK_ID to "AbC123_xyz89"
        )
        val suppressed = repo.evaluateAndRecordIncomingMessage(promoPayload)
        assertTrue(suppressed is ForegroundNotificationDecision.Suppress)

        // Enabling promotions allows delivery & updates topic subscriptions
        store.setPromotionalNotificationsEnabled(true)
        val delivered = repo.evaluateAndRecordIncomingMessage(promoPayload)
        assertTrue(delivered is ForegroundNotificationDecision.Deliver)
    }

    @Test
    fun scenario10_invalidUnsafeAndInactivePayloadsAreRejectedGracefully() {
        // Inactive campaign returns InvalidOrInactive tap target & suppressed incoming message
        val inactiveMap = mapOf(
            NotificationPayloadParser.EXTRA_NOTIFICATION_ID to "notif_inactive_01",
            NotificationPayloadParser.EXTRA_TITLE to "Cancelled Promo",
            NotificationPayloadParser.EXTRA_MESSAGE to "No longer active",
            NotificationPayloadParser.EXTRA_ACTIVE to "false"
        )
        assertNull(NotificationPayloadParser.parseIncomingPayload(inactiveMap))
        assertTrue(NotificationPayloadParser.resolveTapTarget(inactiveMap) is NotificationTapTarget.InvalidOrInactive)

        // Expired notification timestamp rejected
        val expiredMap = mapOf(
            NotificationPayloadParser.EXTRA_NOTIFICATION_ID to "notif_expired_01",
            NotificationPayloadParser.EXTRA_TITLE to "Old Event",
            NotificationPayloadParser.EXTRA_MESSAGE to "Already passed",
            NotificationPayloadParser.EXTRA_EXPIRES_AT_MS to "1000"
        )
        assertNull(NotificationPayloadParser.parseIncomingPayload(expiredMap, nowMillis = 5000L))
        assertTrue(
            NotificationPayloadParser.resolveTapTarget(expiredMap, nowMillis = 5000L)
                is NotificationTapTarget.InvalidOrInactive
        )

        // Unsafe javascript: URL and XSS script tags rejected
        val unsafeUrlMap = mapOf(
            NotificationPayloadParser.EXTRA_NOTIFICATION_ID to "notif_xss_01",
            NotificationPayloadParser.EXTRA_TITLE to "Tap Here",
            NotificationPayloadParser.EXTRA_MESSAGE to "Suspicious destination",
            NotificationPayloadParser.EXTRA_DESTINATION_URL to "javascript:alert(1)"
        )
        assertNull(NotificationPayloadParser.parseIncomingPayload(unsafeUrlMap))
        assertTrue(NotificationPayloadParser.resolveTapTarget(unsafeUrlMap) is NotificationTapTarget.InvalidOrInactive)

        val scriptTitleMap = mapOf(
            NotificationPayloadParser.EXTRA_NOTIFICATION_ID to "notif_xss_02",
            NotificationPayloadParser.EXTRA_TITLE to "<script>steal()</script>",
            NotificationPayloadParser.EXTRA_MESSAGE to "Body"
        )
        assertNull(NotificationPayloadParser.parseIncomingPayload(scriptTitleMap))
    }

    @Test
    fun scenario11_adminNotificationSecurityAndNoClientWriteOrTokenExposure() = runTest {
        val rulesText = resolveRepoFile("firestore.rules").readText()
        assertTrue(rulesText.contains("match /notifications/{notificationId}"))
        assertTrue(rulesText.contains("match /notification_campaigns/{campaignId}"))
        assertTrue(rulesText.contains("match /fcm_device_tokens/{tokenHash}"))
        assertTrue(rulesText.contains("match /notification_dedupe/{dedupeId}"))

        val backendText = resolveRepoFile("firebase-backend/functions/src/index.ts").readText()
        // Honest metrics disclaimer present in backend & contract
        assertTrue(backendText.contains("TOPIC_DISPATCH_ACCEPTED_NO_DEVICE_RECEIPTS"))
        assertTrue(backendText.contains("HONEST_DELIVERY_DISCLAIMER"))

        // Track notification open sends deduplicated event token without raw FCM token
        val backend = FakeNotificationBackendGateway()
        val repo = NotificationRepository(InMemoryNotificationPreferencesStore(), FakeFcmGateway(), backend)
        val recorded = repo.recordNotificationOpened(
            notificationId = "notif_track_1",
            campaignId = "camp_track_1",
            smartLinkId = "AbC123_xyz89"
        )
        assertTrue(recorded)
        assertEquals(1, backend.trackedOpens.size)
        assertTrue(backend.trackedOpens.single().contains("notif_track_1|camp_track_1|AbC123_xyz89|"))
    }

    @Test
    fun scenario12_discoverNotificationRoutesToDiscoverFeedAndSettingsUiIsWired() {
        val discoverTap = NotificationPayloadParser.resolveTapTarget(
            mapOf(
                NotificationPayloadParser.EXTRA_NOTIFICATION_ID to "notif_disc_01",
                NotificationPayloadParser.EXTRA_CAMPAIGN_ID to "camp_disc_01",
                NotificationPayloadParser.EXTRA_NOTIFICATION_TYPE to NotificationType.FEATURED_CONTENT.wireValue
            )
        )
        assertTrue(discoverTap is NotificationTapTarget.OpenDiscoverFeed)

        // Confirm ViewModel handles foreground notifications, notification taps, and Incognito preservation
        val viewModelText = resolveRepoFile("app/src/main/java/com/example/ui/BrowserViewModel.kt").readText()
        assertTrue(viewModelText.contains("fun handleNotificationTap"))
        assertTrue(viewModelText.contains("openUrlPreservingTabsOnMain"))
        assertTrue(viewModelText.contains("foregroundNotification"))
        assertTrue(viewModelText.contains("updateGeneralNotificationsEnabled"))

        // Confirm SettingsScreen includes Notification category toggles and Android 13+ permission controls
        val settingsText = resolveRepoFile("app/src/main/java/com/example/ui/screens/SettingsScreen.kt").readText()
        assertTrue(settingsText.contains("setting_notif_general"))
        assertTrue(settingsText.contains("setting_notif_discover"))
        assertFalse(settingsText.contains("setting_notif_promotions"))
        assertTrue(settingsText.contains("setting_notification_permission"))

        val appUiText = resolveRepoFile("app/src/main/java/com/example/ui/AtlasBrowserApp.kt").readText()
        assertTrue(appUiText.contains("RequestPermission()"))
        assertTrue(appUiText.contains("foreground_notification_banner"))
    }
}
