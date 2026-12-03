# Atlas Browser — Shared Firebase & Admin Web Panel Integration Contract (Phase 5)

The **Admin Web Panel** lives in a **separate GitHub repository** and connects to the **Android Browser App** strictly through the shared Firebase project (`Firestore`, `Firebase Auth`, and `Firebase Cloud Functions`).

---

## 1. Admin Authentication & Authorization

- **Admin Panel Login:** Sign in operators with Firebase Authentication (e.g., Google Sign-In) in the separate Admin Web Panel.
- **Role Verification (Server-Verified Only):**
  - Never trust a client-side `isAdmin` state or client-editable Firestore field.
  - Provision admin authority out-of-band using the Firebase Admin SDK:
    ```bash
    GOOGLE_APPLICATION_CREDENTIALS=/path/to/serviceAccount.json \
      node firebase-backend/scripts/grant-admin-claim.mjs owner@example.com grant
    ```
  - This sets custom claim `{ admin: true }` on the operator's Firebase Auth ID token (`request.auth.token.admin === true` in `firestore.rules` and Cloud Functions).
- **Ordinary Android Users:** Receive only `users/{uid}` with immutable `role: "USER"` and **never** receive `{ admin: true }`.
- **Logout:** Call `signOut(auth)` and clear in-memory admin UI state; Cloud Functions and `firestore.rules` reject unauthenticated requests immediately.

---

## 2. Shared Firestore Collections & Field Contracts

| Collection / Document | Android Browser Access | Admin Web Panel Access | Purpose |
| :--- | :--- | :--- | :--- |
| `discover_posts/{postId}` | Read where `published == true` | Read/Write via Admin claim or Cloud Functions | Discover cards & featured articles |
| `discover_categories/{categoryId}` | Read where `active == true` | Read/Write via Admin claim or Cloud Functions | Dynamic Discover category chips |
| `website_shortcuts/{shortcutId}` | Read where `active == true` | Read/Write via Admin claim or Cloud Functions | Quick Access shortcuts on Home Start |
| `app_config/public` | Real-time listener (`observePublicConfig`) | Read/Write via Admin claim or `updateRemoteAppConfig` | Visibility flags, banners, `contentRevision` |
| `users/{uid}` | Owner-scoped read/write (`role == "USER"`) | Not exposed to public | Browser user preferences & profile |
| `admin_dashboard/stats` | Denied | Admin Read-Only (written by Cloud Functions) | Real-time backend dashboard counts |
| `admin_activity_logs/{logId}` | Denied | Admin Read-Only (written by Cloud Functions) | Recent management audit log |
| `smart_links/{linkId}` | Resolved via `resolveSmartLink` Cloud Function (no raw table read) | Admin Read + Cloud Functions CRUD | Smart Link routing metadata & expiry |
| `smart_link_stats/{linkId}` | Denied | Admin Read-Only (written by Cloud Functions) | Per-link clicks, app opens, Play redirects, deferred installs |
| `campaign_analytics/{campaignId}` | Denied | Admin Read-Only (written by Cloud Functions) | Campaign-level aggregated Smart Link metrics |

### Exact Document Schemas

1. **`discover_posts/{postId}`**
   - `title` (`string`, 1..180)
   - `description` (`string`, 1..1000)
   - `destinationUrl` (`string`, validated `http://` or `https://`)
   - `thumbnailUrl` (`string | null`, optional `http://` or `https://`)
   - `categoryId` (`string`, 1..64)
   - `categoryLabel` (`string`, optional 1..64)
   - `sourceName` (`string`, optional 1..80)
   - `readTimeLabel` (`string`, optional 1..40)
   - `published` (`boolean`)
   - `featured` (`boolean`)
   - `trending` (`boolean`)
   - `recommendedWebsite` (`boolean`)
   - `sponsored` (`boolean`)
   - `sortOrder` (`integer`)
   - `publishedAt`, `createdAt`, `updatedAt` (`Timestamp` via `serverTimestamp()`)

2. **`discover_categories/{categoryId}`**
   - `label` (`string`, 1..64)
   - `sortOrder` (`integer`)
   - `active` (`boolean`)
   - `updatedAt` (`Timestamp`)

3. **`website_shortcuts/{shortcutId}`**
   - `name` (`string`, 1..40)
   - `destinationUrl` (`string`, validated `http://` or `https://`)
   - `iconUrl` (`string | null`, optional `http://` or `https://`)
   - `displayOrder` (`integer`)
   - `active` (`boolean`)
   - `accentColorHex` (`integer`, e.g. `0xFF2563EB`)
   - `updatedAt` (`Timestamp`)

4. **`app_config/public`**
   - `discoverEnabled` (`boolean`, default `true`)
   - `shortcutsSyncEnabled` (`boolean`, default `true`)
   - `managedShortcutsOnly` (`boolean`, default `false`)
   - `featuredSectionEnabled` (`boolean`, default `true`)
   - `homeDiscoverPreviewEnabled` (`boolean`, default `true`)
   - `maxHomeShortcuts` (`integer`, `1..16`, default `8`)
   - `defaultSearchEngine` (`string`, e.g. `"GOOGLE"`)
   - `maintenanceMode` (`boolean`, default `false`)
   - `minSupportedVersionCode` (`integer`, >= 1)
   - `announcementBanner` (`string | null`, <= 240 chars)
   - `adsEnabled` (`boolean`, default `true`)
   - `bannerEnabled` (`boolean`, default `true`)
   - `interstitialEnabled` (`boolean`, default `true`)
   - `rewardedEnabled` (`boolean`, default `true`)
   - `homeBannerEnabled` (`boolean`, default `true`)
   - `discoverBannerEnabled` (`boolean`, default `true`)
   - `interstitialFrequency` (`integer`, default `3`)
   - `minimumInterstitialInterval` (`integer`, default `60` seconds)
   - `contentRevision` (`integer`, incremented whenever Admin changes Discover posts or categories)
   - `updatedAt` (`Timestamp`)

5. **`smart_links/{linkId}`** *(Document ID = random 12-char URL-safe `linkId`)*
   - `linkId` (`string`, matching document ID)
   - `originalUrl` (`string`, public `http://` or `https://`)
   - `postTitle` (`string`, 1..180)
   - `thumbnailUrl` (`string | null`)
   - `campaignName` (`string | null`)
   - `campaignId` (`string`, normalized `[a-z0-9_-]`)
   - `category` (`string | null`)
   - `active` (`boolean`)
   - `expiresAt` (`Timestamp | null`)
   - `createdBy` (`string`, Admin UID)
   - `createdAt`, `updatedAt` (`Timestamp`)

6. **`smart_link_stats/{linkId}` & `campaign_analytics/{campaignId}`**
   - `totalClicks`, `appOpens`, `playStoreRedirects`, `deferredResolutions` (`integer`, deduplicated server-side)
   - `lastEventAt` / `lastClickAt`, `updatedAt` (`Timestamp`)

---

## 3. Cloud Functions API (`firebase-backend/functions/src/index.ts`)

All Admin callable endpoints enforce `request.auth?.token?.admin === true` and server-side HTTP/HTTPS validation:

- `upsertDiscoverPost(payload)` — Creates or edits a post, sets server timestamps, increments `app_config/public.contentRevision`, logs activity, and recomputes `admin_dashboard/stats`.
- `setDiscoverPostPublished({ postId, published })` — Publishes or unpublishes a post and triggers instant Android Discover sync via `contentRevision`.
- `deleteDiscoverPost({ postId })` — Deletes a post, increments `contentRevision`, and updates stats.
- `upsertDiscoverCategory({ categoryId, label, sortOrder, active })` — Creates/updates category and increments `contentRevision`.
- `upsertWebsiteShortcut(payload)` — Adds, edits, reorders, or enables/disables a shortcut.
- `deleteWebsiteShortcut({ shortcutId })` — Deletes a shortcut.
- `updateRemoteAppConfig(payload)` — Safely updates public configuration flags and announcement banner (rejects executable/APK URLs).
- `getAdminDashboardStats()` — Returns live Firestore `.count()` aggregations (`totalPublishedPosts`, `totalDraftPosts`, `totalCategories`, `totalActiveShortcuts`, `totalSmartLinks`, `totalActiveSmartLinks`, plus Smart Link metrics) and recent `admin_activity_logs`.
- **Smart Link Admin Callables (Phase 6):**
  - `createSmartLink({ originalUrl, postTitle, thumbnailUrl?, campaignName?, category?, expiresAt?, active? })` — Generates a cryptographically random 12-char `linkId`, saves to `smart_links/{linkId}`, initializes stats, and returns `{ linkId, path, smartLinkUrl }`.
  - `updateSmartLink({ linkId, originalUrl, postTitle, thumbnailUrl?, campaignName?, category?, expiresAt?, active? })` — Edits Smart Link metadata safely.
  - `setSmartLinkStatus({ linkId, active?, expireNow? })` — Enables, disables, or immediately expires a Smart Link.
  - `deleteSmartLink({ linkId })` — Deletes a Smart Link record and updates stats.
  - `getSmartLinkAnalytics()` — Returns Smart Links joined with deduplicated `smart_link_stats` + `campaign_analytics`.
- **Public / Browser Smart Link Endpoints (Phase 6, zero Admin claims required):**
  - `resolveSmartLink({ linkId, source, eventToken })` (`onCall`) — Validates status (`ACTIVE`, `INVALID`, `DISABLED`, `EXPIRED`), strips Admin metadata (`createdBy`), records deduplicated `appOpens` or `deferredResolutions`, and returns safe destination metadata.
  - `smartLinkRedirect` (`onRequest` via Hosting rewrite `/s/**`) — Serves the Play Store landing page for `/s/<linkId>` (with deferred `referrer=smart_link_id=<linkId>`) and handles `/s/<linkId>/install` 302 Play Store redirect + deduplicated tracking.

---

## 4. Push Notification & Campaign Management Contract (Phase 7)

The Admin Web Panel triggers all push notifications strictly through Firebase Cloud Functions using Firebase Admin Messaging (`admin.messaging().send(...)`). Never embed Firebase Admin service-account credentials or expose raw device tokens (`fcm_device_tokens`) to web clients or Android apps.

### Phase 7 Firestore Collections

| Collection / Document | Android Browser Access | Admin Web Panel Access | Purpose |
| :--- | :--- | :--- | :--- |
| `notifications/{notificationId}` | Denied | Admin Read-Only (written by Cloud Functions) | Individual notification records, schedule status, FCM message ID, dispatch status & confirmed opens |
| `notification_campaigns/{campaignId}` | Denied | Admin Read-Only (written by Cloud Functions) | Campaign metadata (`campaignName`, `campaignDescription`, `targetTopic`, `confirmedOpens`) |
| `fcm_device_tokens/{tokenHash}` | Denied (`if false`) | Denied (`if false`) | Server-only SHA-256 hashed FCM token metadata & subscribed topics |
| `notification_dedupe/{dedupeId}` | Denied (`if false`) | Denied (`if false`) | Server-only idempotency and open-event deduplication locks |

### Supported `notificationType` & `targetTopic` Mapping

| `notificationType` | Android Channel ID | Default FCM Topic | Android Preference Group (Default) |
| :--- | :--- | :--- | :--- |
| `general_announcement` | `atlas_general` | `general` | General Updates (ON) |
| `new_browser_feature` | `atlas_general` | `general` | General Updates (ON) |
| `new_discover_post` | `atlas_discover` | `discover` | Discover Content (ON) |
| `featured_content` | `atlas_discover` | `discover` | Discover Content (ON) |
| `important_service` | `atlas_announcements` | `announcements` | General Updates (ON) |
| `smart_link_campaign` | `atlas_promotions` | `promotions` | Promotions & Campaigns (**OFF** — explicit user opt-in) |

Allowed `targetTopic` values: `general`, `discover`, `announcements`, `promotions`.

### `notifications/{notificationId}` Document Fields

- `notificationId` (`string`), `campaignId` (`string`), `campaignSlug` (`string`)
- `title` (`string`, 1..120), `message` (`string`, 1..500), `imageUrl` (`string | null`, public `http/https`)
- `notificationType` (`string`), `targetTopic` (`string`), `channelId` (`string`)
- `destinationUrl` (`string | null`, public `http/https`), `smartLinkId` (`string | null`)
- `status` (`"DRAFT" | "SCHEDULED" | "SENDING" | "SENT" | "CANCELLED" | "FAILED"`)
- `active` (`boolean`)
- `scheduledAt` (`Timestamp | null`), `sentAt` (`Timestamp | null`), `cancelledAt` (`Timestamp | null`)
- `fcmMessageId` (`string | null`, returned by FCM upon topic broadcast acceptance)
- `dispatchAccepted` (`integer`: `0` or `1`), `confirmedOpens` (`integer`, deduplicated per install/event)
- `deliveryReceiptMode`: `"TOPIC_DISPATCH_ACCEPTED_NO_DEVICE_RECEIPTS"`
- `metricsDisclaimer`: Honest analytics notice explaining that FCM topic broadcasts do not emit per-device delivery receipts.
- `createdBy` (`string`, Admin UID), `createdAt`, `updatedAt` (`Timestamp`)

### Phase 7 Cloud Functions API

- **Admin Callables (`request.auth?.token?.admin === true` required):**
  - `createNotificationCampaign({ title, message, imageUrl?, notificationType, targetTopic?, destinationUrl?, smartLinkId?, campaignName?, campaignDescription?, scheduledAt?, active?, allowDuplicate? })` — Validates inputs & active linked Smart Link, applies a 10-minute duplicate-create guard (`already-exists`), creates `notifications` + `notification_campaigns` docs (`DRAFT` or `SCHEDULED`), and returns `{ notificationId, campaignId, status, targetTopic }`.
  - `updateScheduledNotification({ notificationId, ...fields })` — Edits an existing notification **only** while `status` is `"DRAFT"` or `"SCHEDULED"`; rejects `"SENDING"`, `"SENT"`, `"CANCELLED"`, or `"FAILED"`.
  - `sendNotificationNow({ notificationId })` — Uses a Firestore transaction (`DRAFT`/`SCHEDULED` -> `SENDING`) to prevent double-sending, sends an FCM topic broadcast with both `notification` and `data` payloads (`notificationId`, `campaignId`, `notificationType`, `targetTopic`, `title`, `message`, `destinationUrl`, `smartLinkId`, `active`, `createdAtMillis`), and marks `SENT` with `fcmMessageId` + `dispatchAccepted: 1`.
  - `cancelScheduledNotification({ notificationId })` — Cancels `"DRAFT"` or `"SCHEDULED"` notifications (`status: "CANCELLED"`, `active: false`).
  - `getNotificationCampaignStats()` — Returns up to 100 recent `notifications` and `notification_campaigns` plus `metricsDisclaimer`.
- **Scheduled Cloud Function (`onSchedule("every 5 minutes")`):**
  - `dispatchDueScheduledNotifications` — Queries `notifications` where `status == "SCHEDULED"` and `scheduledAt <= now` and dispatches each active entry safely via `dispatchLockedNotificationDoc`.
- **Android Client Callables (zero Admin claim required):**
  - `registerFcmDeviceToken({ token, installNonce, topics })` — Stores SHA-256 hashed token metadata in server-only `fcm_device_tokens/{tokenHash}`.
  - `trackNotificationEvent({ notificationId?, campaignId?, smartLinkId?, eventType: "open", eventToken })` — Deduplicates open events in `notification_dedupe` and increments `confirmedOpens` on the corresponding notification and campaign documents.

