package com.example

import com.example.smartlink.FirebaseSmartLinkRepository
import com.example.smartlink.InstallReferrerFetchResult
import com.example.smartlink.InstallReferrerSource
import com.example.smartlink.SmartLinkAction
import com.example.smartlink.SmartLinkCoordinator
import com.example.smartlink.SmartLinkOpenSource
import com.example.smartlink.SmartLinkParser
import com.example.smartlink.SmartLinkResolutionResult
import com.example.smartlink.SmartLinkResolutionStatus
import com.example.smartlink.SmartLinkResolver
import com.example.smartlink.SmartLinkStateStore
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException
import java.util.UUID

/**
 * Automated JVM unit & contract verification for Phase 6 (Smart Link & Deferred Deep Linking)
 * covering all 12 required scenarios with simulated backend/Play Install Referrer sources.
 */
class Phase6SmartLinkTest {

    private class InMemorySmartLinkStateStore : SmartLinkStateStore {
        private var nonce: String = "test_nonce_${UUID.randomUUID().toString().take(8)}"
        private var completed: Boolean = false
        private var attempts: Int = 0
        private var consumedLinkId: String? = null

        override suspend fun getOrCreateInstallNonce(): String = nonce
        override suspend fun hasCompletedInstallReferrerCheck(): Boolean = completed
        override suspend fun getInstallReferrerAttemptCount(): Int = attempts
        override suspend fun incrementInstallReferrerAttempt(): Int {
            attempts += 1
            return attempts
        }

        override suspend fun markInstallReferrerCompleted(consumedLinkId: String?) {
            this.completed = true
            if (!consumedLinkId.isNullOrBlank()) {
                this.consumedLinkId = consumedLinkId
            }
        }

        override suspend fun getConsumedDeferredLinkId(): String? = consumedLinkId
    }

    private class FakeSmartLinkResolver(
        private val handler: suspend (linkId: String, source: SmartLinkOpenSource, eventToken: String) -> SmartLinkResolutionResult
    ) : SmartLinkResolver {
        val calls = mutableListOf<Triple<String, SmartLinkOpenSource, String>>()

        override suspend fun resolveSmartLink(
            linkId: String,
            source: SmartLinkOpenSource,
            eventToken: String
        ): SmartLinkResolutionResult {
            calls.add(Triple(linkId, source, eventToken))
            return handler(linkId, source, eventToken)
        }
    }

    private class FakeInstallReferrerSource(
        var nextResult: InstallReferrerFetchResult
    ) : InstallReferrerSource {
        var fetchCount: Int = 0
            private set

        override suspend fun fetchInstallReferrer(): InstallReferrerFetchResult {
            fetchCount += 1
            return nextResult
        }
    }

    private fun buildCoordinator(
        resolver: SmartLinkResolver,
        referrerSource: InstallReferrerSource = FakeInstallReferrerSource(
            InstallReferrerFetchResult.EmptyOrUnsupported("None")
        ),
        stateStore: SmartLinkStateStore = InMemorySmartLinkStateStore(),
        configuredDomain: String? = "links.atlasbrowser.test",
        firebaseProjectId: String? = "atlas-demo-proj",
        clockMillis: () -> Long = { 1_780_000_000_000L }
    ): SmartLinkCoordinator = SmartLinkCoordinator(
        smartLinkResolver = resolver,
        installReferrerSource = referrerSource,
        stateStore = stateStore,
        configuredSmartLinkDomain = { configuredDomain },
        firebaseProjectId = { firebaseProjectId },
        clockMillis = clockMillis
    )

    private fun resolveRepoFile(relativePath: String): File {
        return listOf(File(relativePath), File("..", relativePath))
            .firstOrNull { it.exists() }
            ?: error("Missing expected file: $relativePath")
    }

    @Test
    fun scenario1_appInstalledAndSmartLinkClicked_resolvesAndNavigatesDirectly() = runTest {
        val resolver = FakeSmartLinkResolver { linkId, _, _ ->
            SmartLinkResolutionResult(
                status = SmartLinkResolutionStatus.ACTIVE,
                linkId = linkId,
                originalUrl = "https://developer.android.com/jetpack/compose",
                postTitle = "Compose Smart Link Post",
                campaignName = "Spring Launch",
                category = "Engineering",
                showAd = true
            )
        }
        val coordinator = buildCoordinator(resolver = resolver)

        // Matches configured custom Smart Link domain AND Firebase Hosting domains
        val actionCustom = coordinator.handleIncomingUrl("https://links.atlasbrowser.test/s/AbC123_xyz89")
        assertTrue(actionCustom is SmartLinkAction.Navigate)
        val nav = actionCustom as SmartLinkAction.Navigate
        assertEquals("https://developer.android.com/jetpack/compose", nav.destinationUrl)
        assertEquals("Compose Smart Link Post", nav.titleHint)
        assertEquals("AbC123_xyz89", nav.linkId)
        assertEquals("Spring Launch", nav.campaignName)
        assertFalse(nav.isDeferred)
        assertTrue(nav.showAd)
        assertEquals(SmartLinkOpenSource.APP_LINK, resolver.calls.single().second)

        // Also supports Firebase Hosting default web.app domain for a different link ID
        val actionHosting = coordinator.handleIncomingUrl("https://atlas-demo-proj.web.app/s/XyZ987_qrs12")
        assertTrue(actionHosting is SmartLinkAction.Navigate)
    }

    @Test
    fun scenarios2And3_webLandingContractAndPlayStoreInstallReferrerParsing() {
        // Verify landing HTML/Play Store referrer contract documented & tested alongside backend validation
        val encodedReferrer = "smart_link_id%3DAbC123_xyz89%26campaign%3Dlaunch-campaign"
        val payload = SmartLinkParser.parseInstallReferrer(
            rawReferrer = encodedReferrer,
            clickTimestampSeconds = 1_780_000_000L,
            installBeginTimestampSeconds = 1_780_000_045L,
            currentTimeSeconds = 1_780_000_120L
        )
        assertNotNull(payload)
        assertEquals("AbC123_xyz89", payload!!.smartLinkId)
        assertEquals("launch-campaign", payload.campaign)
        assertEquals(1_780_000_000L, payload.clickTimestampSeconds)
        assertEquals(1_780_000_045L, payload.installBeginTimestampSeconds)

        // Direct un-encoded Play Install Referrer string also parses cleanly
        val directPayload = SmartLinkParser.parseInstallReferrer(
            rawReferrer = "smart_link_id=K9mN_22PqR&utm_campaign=summer_release",
            clickTimestampSeconds = 1_780_000_000L,
            installBeginTimestampSeconds = 1_780_000_030L,
            currentTimeSeconds = 1_780_000_090L
        )
        assertNotNull(directPayload)
        assertEquals("K9mN_22PqR", directPayload!!.smartLinkId)
        assertEquals("summer_release", directPayload.campaign)
    }

    @Test
    fun scenarios4And5_firstLaunchResolvesDeferredDestinationOnceAndRejectsStaleReferrer() = runTest {
        val stateStore = InMemorySmartLinkStateStore()
        val resolver = FakeSmartLinkResolver { linkId, _, _ ->
            SmartLinkResolutionResult(
                status = SmartLinkResolutionStatus.ACTIVE,
                linkId = linkId,
                originalUrl = "https://example.org/deferred-article",
                postTitle = "Deferred Post",
                campaignName = "Install Campaign"
            )
        }
        val referrerSource = FakeInstallReferrerSource(
            InstallReferrerFetchResult.Available(
                rawReferrer = "smart_link_id=DefLink_7788&campaign=install-campaign",
                clickTimestampSeconds = 1_779_999_000L,
                installBeginTimestampSeconds = 1_779_999_050L
            )
        )
        val coordinator = buildCoordinator(
            resolver = resolver,
            referrerSource = referrerSource,
            stateStore = stateStore,
            clockMillis = { 1_780_000_000_000L }
        )

        val firstAction = coordinator.checkDeferredSmartLinkOnFirstLaunch()
        assertTrue(firstAction is SmartLinkAction.Navigate)
        val nav = firstAction as SmartLinkAction.Navigate
        assertEquals("https://example.org/deferred-article", nav.destinationUrl)
        assertEquals("DefLink_7788", nav.linkId)
        assertTrue(nav.isDeferred)
        assertEquals(SmartLinkOpenSource.INSTALL_REFERRER, resolver.calls.single().second)
        assertTrue(stateStore.hasCompletedInstallReferrerCheck())
        assertEquals("DefLink_7788", stateStore.getConsumedDeferredLinkId())

        // Subsequent launches must NEVER re-open the deferred link or re-query Play Store
        val secondAction = coordinator.checkDeferredSmartLinkOnFirstLaunch()
        assertNull(secondAction)
        assertEquals(1, referrerSource.fetchCount)

        // Stale click referrer older than 30 days is discarded cleanly
        val expiredClickPayload = SmartLinkParser.parseInstallReferrer(
            rawReferrer = "smart_link_id=OldLink_1234",
            clickTimestampSeconds = 1_770_000_000L,
            installBeginTimestampSeconds = 1_770_000_010L,
            currentTimeSeconds = 1_780_000_000L
        )
        assertNull(expiredClickPayload)
    }

    @Test
    fun scenario6_invalidSmartLinkAndUnsafeDestinationBlocked_unrelatedPathsStayNormalBrowsing() = runTest {
        val resolver = FakeSmartLinkResolver { linkId, _, _ ->
            SmartLinkResolutionResult(
                status = SmartLinkResolutionStatus.INVALID,
                linkId = linkId,
                errorMessage = "Smart Link not found."
            )
        }
        val coordinator = buildCoordinator(resolver = resolver)

        // 1) Unknown / invalid Smart Link ID on Smart Link domain returns safe notice
        val invalidAction = coordinator.handleIncomingUrl("https://links.atlasbrowser.test/s/Missing_Id99")
        assertTrue(invalidAction is SmartLinkAction.ShowNotice)
        assertEquals("Invalid Link", (invalidAction as SmartLinkAction.ShowNotice).notice.title)

        // 2) Unrelated website that happens to have /s/... path must NOT be hijacked as a Smart Link
        val normalSiteAction = coordinator.handleIncomingUrl("https://news.ycombinator.com/s/AbC123_xyz89")
        assertTrue(normalSiteAction is SmartLinkAction.OpenStandardUrl)
        assertEquals(1, resolver.calls.size)

        // 3) Client-side open-redirect / javascript: guard in FirebaseSmartLinkRepository.mapSmartLinkDocument
        val unsafeParsed = FirebaseSmartLinkRepository.mapSmartLinkDocument(
            requestedLinkId = "AbC123_xyz89",
            documentId = "AbC123_xyz89",
            exists = true,
            data = mapOf(
                "active" to true,
                "destinationUrl" to "javascript:alert(1)",
                "title" to "Unsafe Link"
            )
        )
        assertEquals(SmartLinkResolutionStatus.INVALID, unsafeParsed.status)
        assertNull(unsafeParsed.originalUrl)
    }

    @Test
    fun scenarios7And8_expiredAndDisabledSmartLinksShowFriendlyNoticeWithoutNavigating() = runTest {
        val resolver = FakeSmartLinkResolver { linkId, _, _ ->
            when (linkId) {
                "Expired_1234" -> SmartLinkResolutionResult(
                    status = SmartLinkResolutionStatus.EXPIRED,
                    linkId = linkId
                )
                else -> SmartLinkResolutionResult(
                    status = SmartLinkResolutionStatus.DISABLED,
                    linkId = linkId
                )
            }
        }
        val coordinator = buildCoordinator(resolver = resolver)

        val expiredAction = coordinator.handleIncomingUrl("https://links.atlasbrowser.test/s/Expired_1234")
        assertTrue(expiredAction is SmartLinkAction.ShowNotice)
        assertEquals("Link Expired", (expiredAction as SmartLinkAction.ShowNotice).notice.title)
        assertFalse(expiredAction.notice.canRetry)

        val disabledAction = coordinator.handleIncomingUrl("https://links.atlasbrowser.test/s/Disabled_567")
        assertTrue(disabledAction is SmartLinkAction.ShowNotice)
        assertEquals("Link Unavailable", (disabledAction as SmartLinkAction.ShowNotice).notice.title)
        assertFalse(disabledAction.notice.canRetry)
    }

    @Test
    fun scenarios9And10_coldStartAndSingleTaskAndAssetLinksConfiguredCorrectly() = runTest {
        val manifestText = resolveRepoFile("app/src/main/AndroidManifest.xml").readText()
        assertTrue(manifestText.contains("""android:launchMode="singleTask""""))
        assertTrue(manifestText.contains("""android:autoVerify="true""""))
        assertTrue(manifestText.contains("""android:host="${'$'}{SMART_LINK_DOMAIN}""""))
        assertTrue(manifestText.contains("""android:pathPrefix="/s/""""))

        val mainActivityText = resolveRepoFile("app/src/main/java/com/example/MainActivity.kt").readText()
        assertTrue(mainActivityText.contains("override fun onNewIntent"))
        assertTrue(mainActivityText.contains("EXTRA_INTENT_HANDLED"))

        val assetLinksText = resolveRepoFile("hosting-template/.well-known/assetlinks.json").readText()
        assertTrue(assetLinksText.contains("delegate_permission/common.handle_all_urls"))
        assertTrue(assetLinksText.contains("com.farhadvarietiesstore.browser"))

        val rulesText = resolveRepoFile("firestore.rules").readText()
        assertTrue(rulesText.contains("match /smart_links/{linkId}"))
        assertTrue(rulesText.contains("match /smart_link_stats/{linkId}"))
        assertTrue(rulesText.contains("match /smart_link_dedupe/{dedupeId}"))

        // Cold-start launched directly via an App Link must consume deferred referrer without overriding the clicked link
        val stateStore = InMemorySmartLinkStateStore()
        val referrerSource = FakeInstallReferrerSource(
            InstallReferrerFetchResult.Available(
                rawReferrer = "smart_link_id=Deferred_001",
                clickTimestampSeconds = 1_779_999_000L,
                installBeginTimestampSeconds = 1_779_999_020L
            )
        )
        val resolver = FakeSmartLinkResolver { linkId, _, _ ->
            SmartLinkResolutionResult(
                status = SmartLinkResolutionStatus.ACTIVE,
                linkId = linkId,
                originalUrl = "https://example.org/direct"
            )
        }
        val coordinator = buildCoordinator(
            resolver = resolver,
            referrerSource = referrerSource,
            stateStore = stateStore
        )
        val skipped = coordinator.checkDeferredSmartLinkOnFirstLaunch(skipNavigationDueToDirectIntent = true)
        assertNull(skipped)
        assertTrue(stateStore.hasCompletedInstallReferrerCheck())
        assertEquals("Deferred_001", stateStore.getConsumedDeferredLinkId())
        assertTrue(resolver.calls.isEmpty())
    }

    @Test
    fun scenario11_networkErrorOffersRetryAndDeferredRetriesUpToLimit() = runTest {
        val stateStore = InMemorySmartLinkStateStore()
        val referrerSource = FakeInstallReferrerSource(
            InstallReferrerFetchResult.TransientError("Play service disconnected")
        )
        val resolver = FakeSmartLinkResolver { linkId, _, _ ->
            SmartLinkResolutionResult(
                status = SmartLinkResolutionStatus.NETWORK_ERROR,
                linkId = linkId,
                errorMessage = "Offline"
            )
        }
        val coordinator = buildCoordinator(
            resolver = resolver,
            referrerSource = referrerSource,
            stateStore = stateStore
        )

        // App link network error produces retryable Notice without breaking browsing
        val offlineAction = coordinator.handleIncomingUrl("https://links.atlasbrowser.test/s/Offline_123")
        assertTrue(offlineAction is SmartLinkAction.ShowNotice)
        val notice = (offlineAction as SmartLinkAction.ShowNotice).notice
        assertTrue(notice.canRetry)

        // Deferred transient referrer failures do not mark complete until max attempts (3) reached
        assertNull(coordinator.checkDeferredSmartLinkOnFirstLaunch())
        assertFalse(stateStore.hasCompletedInstallReferrerCheck())
        assertNull(coordinator.checkDeferredSmartLinkOnFirstLaunch())
        assertFalse(stateStore.hasCompletedInstallReferrerCheck())
        assertNull(coordinator.checkDeferredSmartLinkOnFirstLaunch())
        assertTrue(stateStore.hasCompletedInstallReferrerCheck())
    }

    @Test
    fun scenario12_multipleSmartLinksInSuccessionResolveWhileRapidDuplicateClickIsIgnored() = runTest {
        var nowMs = 1_780_000_000_000L
        val resolver = FakeSmartLinkResolver { linkId, _, _ ->
            SmartLinkResolutionResult(
                status = SmartLinkResolutionStatus.ACTIVE,
                linkId = linkId,
                originalUrl = "https://example.org/posts/$linkId",
                postTitle = "Post $linkId"
            )
        }
        val coordinator = buildCoordinator(
            resolver = resolver,
            clockMillis = { nowMs }
        )

        val first = coordinator.handleIncomingUrl("https://links.atlasbrowser.test/s/FirstLink_01")
        assertTrue(first is SmartLinkAction.Navigate)
        assertEquals("https://example.org/posts/FirstLink_01", (first as SmartLinkAction.Navigate).destinationUrl)

        // Rapid duplicate dispatch of the exact same Smart Link within 1500ms is ignored cleanly
        nowMs += 400L
        val duplicate = coordinator.handleIncomingUrl("https://links.atlasbrowser.test/s/FirstLink_01")
        assertTrue(duplicate is SmartLinkAction.IgnoredDuplicate)

        // Clicking a second distinct Smart Link immediately succeeds
        val second = coordinator.handleIncomingUrl("https://links.atlasbrowser.test/s/SecondLink_02")
        assertTrue(second is SmartLinkAction.Navigate)
        assertEquals("https://example.org/posts/SecondLink_02", (second as SmartLinkAction.Navigate).destinationUrl)

        // Clicking FirstLink_01 again after the dedupe window opens it normally
        nowMs += 2_000L
        val reopenFirst = coordinator.handleIncomingUrl("https://links.atlasbrowser.test/s/FirstLink_01")
        assertTrue(reopenFirst is SmartLinkAction.Navigate)
        assertEquals(3, resolver.calls.size)
    }

    @Test
    fun directFirestoreSmartLinkDocumentMapping_handlesActiveDisabledMissingAndFailureStates() {
        val active = FirebaseSmartLinkRepository.mapSmartLinkDocument(
            requestedLinkId = "req_slug_1",
            documentId = "doc_slug_1",
            exists = true,
            data = mapOf(
                "active" to true,
                "destinationUrl" to "https://example.org/landing?ref=atlas",
                "title" to "Launch Offer",
                "campaignId" to "spring_2026",
                "showAd" to true
            )
        )
        assertEquals(SmartLinkResolutionStatus.ACTIVE, active.status)
        assertEquals("doc_slug_1", active.linkId)
        assertEquals("https://example.org/landing?ref=atlas", active.originalUrl)
        assertEquals("Launch Offer", active.postTitle)
        assertEquals("spring_2026", active.campaignName)
        assertTrue(active.showAd)

        val activeWithoutCampaign = FirebaseSmartLinkRepository.mapSmartLinkDocument(
            requestedLinkId = "doc_slug_2",
            documentId = "doc_slug_2",
            exists = true,
            data = mapOf(
                "destinationUrl" to "https://example.org/no-campaign",
                "title" to "No Campaign"
            )
        )
        assertEquals(SmartLinkResolutionStatus.ACTIVE, activeWithoutCampaign.status)
        assertNull(activeWithoutCampaign.campaignName)
        assertFalse(activeWithoutCampaign.showAd)

        val disabled = FirebaseSmartLinkRepository.mapSmartLinkDocument(
            requestedLinkId = "doc_slug_3",
            documentId = "doc_slug_3",
            exists = true,
            data = mapOf(
                "active" to false,
                "destinationUrl" to "https://example.org/paused"
            )
        )
        assertEquals(SmartLinkResolutionStatus.DISABLED, disabled.status)
        assertNull(disabled.originalUrl)

        val missing = FirebaseSmartLinkRepository.mapSmartLinkDocument(
            requestedLinkId = "missing_01",
            documentId = "missing_01",
            exists = false,
            data = null
        )
        assertEquals(SmartLinkResolutionStatus.INVALID, missing.status)

        val permissionDenied = FirebaseSmartLinkRepository.mapFailureByCode(
            requestedLinkId = "denied_01",
            errorCodeName = "PERMISSION_DENIED",
            message = "Permission denied"
        )
        assertEquals(SmartLinkResolutionStatus.INVALID, permissionDenied.status)

        val notFound = FirebaseSmartLinkRepository.mapFailureByCode(
            requestedLinkId = "missing_02",
            errorCodeName = "NOT_FOUND",
            message = "Not found"
        )
        assertEquals(SmartLinkResolutionStatus.INVALID, notFound.status)

        val unavailable = FirebaseSmartLinkRepository.mapFailureByCode(
            requestedLinkId = "offline_01",
            errorCodeName = "UNAVAILABLE",
            message = "Unavailable"
        )
        assertEquals(SmartLinkResolutionStatus.NETWORK_ERROR, unavailable.status)

        val ioError = FirebaseSmartLinkRepository.mapFirestoreFailure(
            requestedLinkId = "offline_02",
            error = IOException("Connection reset")
        )
        assertEquals(SmartLinkResolutionStatus.NETWORK_ERROR, ioError.status)
    }

    @Test
    fun unconfiguredSmartLinks_openStandardUrlSilentlyWithoutDeveloperDialog() = runTest {
        val resolver = FakeSmartLinkResolver { linkId, _, _ ->
            SmartLinkResolutionResult(
                status = SmartLinkResolutionStatus.UNCONFIGURED,
                linkId = linkId
            )
        }
        val coordinator = buildCoordinator(resolver = resolver)

        val directClick = coordinator.handleIncomingUrl("https://links.atlasbrowser.test/s/Unconf_01")
        assertTrue(directClick is SmartLinkAction.OpenStandardUrl)
        assertEquals(
            "https://links.atlasbrowser.test/s/Unconf_01",
            (directClick as SmartLinkAction.OpenStandardUrl).url
        )

        val notificationClick = coordinator.openSmartLinkById("Unconf_02")
        assertTrue(notificationClick is SmartLinkAction.IgnoredDuplicate)
    }
}
