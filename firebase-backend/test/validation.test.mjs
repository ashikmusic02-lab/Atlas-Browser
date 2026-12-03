import test from "node:test";
import assert from "node:assert/strict";
import {
  isValidExternalHttpUrl,
  isSafeSmartLinkDestination,
  generateSmartLinkId,
  isValidSmartLinkId,
  validateSmartLinkInput,
  buildPlayStoreSmartLinkUrl,
  renderSmartLinkLandingHtml,
  validateDiscoverPostInput,
  validateDiscoverCategoryInput,
  validateWebsiteShortcutInput,
  validateRemoteAppConfigInput,
  NOTIFICATION_TYPES,
  NOTIFICATION_TOPICS,
  HONEST_DELIVERY_DISCLAIMER,
  canEditOrCancelScheduledNotification,
  validateNotificationInput,
  buildFcmTopicMessage
} from "../functions/src/validation.mjs";

test("isValidExternalHttpUrl allows only http/https with valid hostname", () => {
  assert.equal(isValidExternalHttpUrl("https://developer.android.com/jetpack"), true);
  assert.equal(isValidExternalHttpUrl("http://localhost:8080/preview"), true);
  assert.equal(isValidExternalHttpUrl("javascript:alert(1)"), false);
  assert.equal(isValidExternalHttpUrl("data:text/html,<script>alert(1)</script>"), false);
  assert.equal(isValidExternalHttpUrl("file:///etc/passwd"), false);
  assert.equal(isValidExternalHttpUrl(""), false);
});

test("validateDiscoverPostInput normalizes valid payloads and rejects script/unsafe URLs", () => {
  const valid = validateDiscoverPostInput({
    title: "  Modern Android WebView Architecture  ",
    description: "Safe browsing and state restoration notes.",
    destinationUrl: "https://developer.android.com/develop/ui/views/layout/webapps",
    thumbnailUrl: "https://developer.android.com/static/images/social.png",
    categoryId: "tech",
    categoryLabel: "Technology",
    published: true,
    featured: true
  });

  assert.equal(valid.title, "Modern Android WebView Architecture");
  assert.equal(valid.published, true);
  assert.equal(valid.featured, true);
  assert.equal(valid.sourceName, "developer.android.com");

  assert.throws(() =>
    validateDiscoverPostInput({
      title: "Bad Link",
      description: "Test",
      destinationUrl: "javascript:alert(1)",
      categoryId: "tech",
      published: true
    })
  );

  assert.throws(() =>
    validateDiscoverPostInput({
      title: "<script>alert(1)</script>",
      description: "Test",
      destinationUrl: "https://example.com",
      categoryId: "tech",
      published: true
    })
  );
});

test("validateWebsiteShortcutInput validates shortcut fields and clamps/rejects unsafe URLs", () => {
  const shortcut = validateWebsiteShortcutInput({
    name: "  MDN Web Docs ",
    destinationUrl: "https://developer.mozilla.org",
    iconUrl: "https://developer.mozilla.org/favicon-48x48.png",
    displayOrder: 2,
    active: true
  });

  assert.equal(shortcut.name, "MDN Web Docs");
  assert.equal(shortcut.displayOrder, 2);
  assert.equal(shortcut.active, true);

  assert.throws(() =>
    validateWebsiteShortcutInput({
      name: "Bad Icon",
      destinationUrl: "https://example.com",
      iconUrl: "data:image/svg+xml,<svg/>",
      displayOrder: 0,
      active: true
    })
  );
});

test("validateRemoteAppConfigInput blocks arbitrary code execution fields and bounds numeric settings", () => {
  const config = validateRemoteAppConfigInput({
    discoverEnabled: true,
    shortcutsSyncEnabled: true,
    managedShortcutsOnly: false,
    featuredSectionEnabled: true,
    homeDiscoverPreviewEnabled: true,
    maxHomeShortcuts: 99,
    maintenanceMode: false,
    announcementBanner: "  Welcome to Atlas Browser v1.0  "
  });

  assert.equal(config.maxHomeShortcuts, 16);
  assert.equal(config.announcementBanner, "Welcome to Atlas Browser v1.0");

  assert.throws(() =>
    validateRemoteAppConfigInput({
      discoverEnabled: true,
      shortcutsSyncEnabled: true,
      apkUrl: "https://evil.example.com/plugin.apk"
    })
  );
});

test("validateDiscoverCategoryInput trims label and validates active flag", () => {
  const cat = validateDiscoverCategoryInput({
    label: " Science & Space ",
    sortOrder: 3,
    active: true
  });
  assert.equal(cat.label, "Science & Space");
  assert.equal(cat.sortOrder, 3);
  assert.equal(cat.active, true);
});

test("Smart Link generation creates unique non-guessable IDs and validates destinations", () => {
  const ids = new Set();
  for (let i = 0; i < 50; i++) {
    const id = generateSmartLinkId();
    assert.equal(isValidSmartLinkId(id), true);
    ids.add(id);
  }
  assert.equal(ids.size, 50);

  assert.equal(isSafeSmartLinkDestination("https://developer.android.com/guide"), true);
  assert.equal(isSafeSmartLinkDestination("http://127.0.0.1:8080/internal"), false);
  assert.equal(isSafeSmartLinkDestination("http://169.254.169.254/latest/meta-data"), false);
  assert.equal(isSafeSmartLinkDestination("javascript:alert(1)"), false);
  assert.equal(isSafeSmartLinkDestination("https://links.mydomain.invalid/s/abc123", "links.mydomain.invalid"), false);

  const valid = validateSmartLinkInput(
    {
      originalUrl: "https://developer.android.com/training/app-links",
      postTitle: "  App Links Best Practices  ",
      campaignName: "Spring Launch 2026",
      category: "Engineering",
      expiresAt: Date.now() + 60_000
    },
    { requireFutureExpiry: true }
  );
  assert.equal(valid.postTitle, "App Links Best Practices");
  assert.equal(valid.campaignId, "spring-launch-2026");
  assert.equal(valid.active, true);

  assert.throws(() =>
    validateSmartLinkInput(
      {
        originalUrl: "https://developer.android.com/training/app-links",
        postTitle: "Expired immediately",
        expiresAt: Date.now() - 10_000
      },
      { requireFutureExpiry: true }
    )
  );
});

test("buildPlayStoreSmartLinkUrl and renderSmartLinkLandingHtml encode referrer and escape HTML", () => {
  const linkId = "AbC123_xyz89";
  const playUrl = buildPlayStoreSmartLinkUrl({
    packageName: "com.farhadvarietiesstore.browser",
    linkId,
    campaignId: "launch-campaign"
  });
  const parsed = new URL(playUrl);
  assert.equal(parsed.hostname, "play.google.com");
  assert.equal(parsed.searchParams.get("id"), "com.farhadvarietiesstore.browser");
  const decodedReferrer = parsed.searchParams.get("referrer");
  assert.equal(decodedReferrer, "smart_link_id=AbC123_xyz89&campaign=launch-campaign");

  const activeHtml = renderSmartLinkLandingHtml({
    status: "ACTIVE",
    linkId,
    postTitle: `Release <img src=x onerror="alert(1)"> Guide`,
    category: "Tech",
    originalUrl: "https://developer.android.com/guide",
    playStoreUrl: playUrl,
    installPath: `/s/${linkId}/install`
  });
  assert.equal(activeHtml.includes(`<img src=x`), false);
  assert.equal(activeHtml.includes(`&lt;img src=x onerror=&quot;alert(1)&quot;&gt;`), true);
  assert.equal(activeHtml.includes(`/s/${linkId}/install`), true);
  assert.equal(activeHtml.includes("<script"), false);

  const expiredHtml = renderSmartLinkLandingHtml({ status: "EXPIRED", linkId });
  assert.equal(expiredHtml.includes("expired"), true);
});

test("Phase 7 validateNotificationInput covers all 6 types, topics, XSS/URL guards, and schedule validation", () => {
  assert.deepEqual(NOTIFICATION_TYPES, [
    "general_announcement",
    "new_discover_post",
    "featured_content",
    "new_browser_feature",
    "important_service",
    "smart_link_campaign"
  ]);
  assert.deepEqual(NOTIFICATION_TOPICS, [
    "general",
    "discover",
    "announcements",
    "promotions"
  ]);

  const discoverNotif = validateNotificationInput({
    title: "  Featured Open Web Guide  ",
    message: "Read the curated WebAssembly deep dive now.",
    notificationType: "featured_content",
    destinationUrl: "https://developer.mozilla.org/en-US/docs/WebAssembly",
    imageUrl: "https://developer.mozilla.org/mdn-social-share.png"
  });
  assert.equal(discoverNotif.targetTopic, "discover");
  assert.equal(discoverNotif.channelId, "atlas_discover");
  assert.equal(discoverNotif.title, "Featured Open Web Guide");

  const smartLinkNotif = validateNotificationInput(
    {
      title: "Partner Weekend Highlight",
      message: "Open our curated editorial spotlight.",
      notificationType: "smart_link_campaign",
      smartLinkId: "AbC123_xyz89",
      campaignName: "Weekend Spotlight",
      scheduledAt: Date.now() + 120_000
    },
    { disallowedHost: "links.mydomain.invalid", requireFutureSchedule: true }
  );
  assert.equal(smartLinkNotif.targetTopic, "promotions");
  assert.equal(smartLinkNotif.channelId, "atlas_promotions");
  assert.equal(smartLinkNotif.campaignId, "weekend-spotlight");
  assert.ok(smartLinkNotif.scheduledAtMillis > Date.now());

  // Rejects smart_link_campaign without smartLinkId or destinationUrl
  assert.throws(() =>
    validateNotificationInput({
      title: "Incomplete Promo",
      message: "Missing destination",
      notificationType: "smart_link_campaign"
    })
  );

  // Rejects past schedule when requireFutureSchedule is enabled
  assert.throws(() =>
    validateNotificationInput(
      {
        title: "Stale Schedule",
        message: "In the past",
        notificationType: "general_announcement",
        scheduledAt: Date.now() - 60_000
      },
      { requireFutureSchedule: true }
    )
  );

  // Rejects script injection and unsafe URLs
  assert.throws(() =>
    validateNotificationInput({
      title: "<script>alert(1)</script>",
      message: "Bad title",
      notificationType: "general_announcement"
    })
  );
  assert.throws(() =>
    validateNotificationInput({
      title: "Unsafe Link",
      message: "Blocked",
      notificationType: "general_announcement",
      destinationUrl: "javascript:alert(1)"
    })
  );
});

test("Phase 7 lifecycle helpers enforce DRAFT/SCHEDULED edit rules and build safe FCM payloads", () => {
  assert.equal(canEditOrCancelScheduledNotification("DRAFT"), true);
  assert.equal(canEditOrCancelScheduledNotification("SCHEDULED"), true);
  assert.equal(canEditOrCancelScheduledNotification("SENDING"), false);
  assert.equal(canEditOrCancelScheduledNotification("SENT"), false);
  assert.equal(canEditOrCancelScheduledNotification("CANCELLED"), false);
  assert.equal(canEditOrCancelScheduledNotification("FAILED"), false);

  assert.equal(HONEST_DELIVERY_DISCLAIMER.includes("per-device delivery receipts"), true);

  const payload = validateNotificationInput({
    title: "Critical Security Patch",
    message: "Restart Atlas Browser to apply safe-browsing protections.",
    notificationType: "important_service",
    destinationUrl: "https://example.org/security-notes"
  });
  const fcm = buildFcmTopicMessage({
    notificationId: "notif_sec_01",
    campaignId: "camp_sec_01",
    payload,
    nowMillis: 1_780_000_000_000
  });

  assert.equal(fcm.topic, "announcements");
  assert.equal(fcm.android.priority, "high");
  assert.equal(fcm.android.notification.channelId, "atlas_announcements");
  assert.equal(fcm.data.notificationId, "notif_sec_01");
  assert.equal(fcm.data.campaignId, "camp_sec_01");
  assert.equal(fcm.data.notificationType, "important_service");
  assert.equal(fcm.data.destinationUrl, "https://example.org/security-notes");
  assert.equal(fcm.data.active, "true");
});


