// Firestore Security Rules test suite aligned with Atlas Browser & Admin Web Panel schemas.
// Run against the Firebase Emulator in your local/CI environment:
//   FIRESTORE_EMULATOR_HOST="127.0.0.1:8085" node --test firestore.test.js
import test from "node:test";
import assert from "node:assert/strict";
import fs from "node:fs";
import {
  initializeTestEnvironment,
  assertSucceeds,
  assertFails
} from "@firebase/rules-unit-testing";
import {
  doc,
  getDoc,
  getDocs,
  setDoc,
  updateDoc,
  deleteDoc,
  collection,
  query,
  where,
  Timestamp
} from "firebase/firestore";

const PROJECT_ID = "atlas-browser-rules-test";
const rules = fs.readFileSync("firestore.rules", "utf8");

let testEnv;

test.before(async () => {
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: { rules }
  });
});

test.after(async () => {
  await testEnv?.cleanup();
});

test.beforeEach(async () => {
  await testEnv.clearFirestore();
});

function pastServerTime() {
  return Timestamp.fromDate(new Date(Date.now() - 1000));
}

test("Scenarios 1-6: Admin creates, edits, unpublishes post; public reads published only", async () => {
  const adminDb = testEnv.authenticatedContext("admin-1", { admin: true }).firestore();
  const publicDb = testEnv.unauthenticatedContext().firestore();

  const postRef = doc(adminDb, "discover_posts/post_1");
  await assertSucceeds(
    setDoc(postRef, {
      title: "Global Web Observatory",
      description: "Curated release notes from open web standards.",
      thumbnailUrl: "https://example.com/thumb.png",
      destinationUrl: "https://developer.mozilla.org",
      categoryId: "tech",
      categoryLabel: "Technology",
      sourceName: "MDN",
      readTimeLabel: "3 min",
      published: true,
      featured: true,
      trending: false,
      recommendedWebsite: true,
      sponsored: false,
      sortOrder: 1,
      publishedAt: pastServerTime(),
      createdAt: pastServerTime(),
      updatedAt: pastServerTime()
    })
  );

  // Android public read succeeds when published == true
  const publishedQuery = query(
    collection(publicDb, "discover_posts"),
    where("published", "==", true)
  );
  const publicSnap = await assertSucceeds(getDocs(publishedQuery));
  assert.equal(publicSnap.size, 1);
  assert.equal(publicSnap.docs[0].data().title, "Global Web Observatory");

  // Admin edits post title and unpublishes it
  await assertSucceeds(
    updateDoc(postRef, {
      title: "Global Web Observatory (Edited)",
      published: false,
      updatedAt: pastServerTime()
    })
  );

  // Public client can no longer read the unpublished post
  await assertFails(getDoc(doc(publicDb, "discover_posts/post_1")));
  const afterUnpublishSnap = await assertSucceeds(getDocs(publishedQuery));
  assert.equal(afterUnpublishSnap.size, 0);

  // Admin can still read unpublished draft
  const adminSnap = await assertSucceeds(getDoc(postRef));
  assert.equal(adminSnap.data().title, "Global Web Observatory (Edited)");
});

test("Scenarios 7-9: Admin adds, reads, and disables website shortcut; public reads active only", async () => {
  const adminDb = testEnv.authenticatedContext("admin-1", { admin: true }).firestore();
  const publicDb = testEnv.unauthenticatedContext().firestore();

  const shortcutRef = doc(adminDb, "website_shortcuts/sc_1");
  await assertSucceeds(
    setDoc(shortcutRef, {
      name: "Wikipedia",
      destinationUrl: "https://en.wikipedia.org",
      iconUrl: "https://en.wikipedia.org/favicon.ico",
      displayOrder: 0,
      active: true,
      accentColorHex: 0xFF334155,
      updatedAt: pastServerTime()
    })
  );

  const activeQuery = query(
    collection(publicDb, "website_shortcuts"),
    where("active", "==", true)
  );
  const activeSnap = await assertSucceeds(getDocs(activeQuery));
  assert.equal(activeSnap.size, 1);

  // Admin disables shortcut
  await assertSucceeds(
    updateDoc(shortcutRef, {
      active: false,
      updatedAt: pastServerTime()
    })
  );

  await assertFails(getDoc(doc(publicDb, "website_shortcuts/sc_1")));
  const afterDisableSnap = await assertSucceeds(getDocs(activeQuery));
  assert.equal(afterDisableSnap.size, 0);
});

test("Scenario 10: Unauthorized and ordinary Android users cannot modify managed content or escalate roles", async () => {
  const userDb = testEnv.authenticatedContext("android-user-1").firestore();
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const adminDb = testEnv.authenticatedContext("admin-1", { admin: true }).firestore();

  // Ordinary Android user cannot create Discover posts, shortcuts, categories, or app_config
  await assertFails(
    setDoc(doc(userDb, "discover_posts/evil"), {
      title: "Injected",
      description: "Malicious",
      destinationUrl: "https://example.com",
      categoryId: "tech",
      published: true,
      updatedAt: pastServerTime()
    })
  );
  await assertFails(
    setDoc(doc(userDb, "website_shortcuts/evil"), {
      name: "Evil",
      destinationUrl: "https://example.com",
      displayOrder: 0,
      active: true,
      updatedAt: pastServerTime()
    })
  );
  await assertFails(
    setDoc(doc(userDb, "app_config/public"), {
      discoverEnabled: false,
      shortcutsSyncEnabled: false,
      updatedAt: pastServerTime()
    })
  );
  await assertFails(deleteDoc(doc(unauthDb, "discover_posts/post_1")));

  // Ordinary Android user cannot read Admin dashboard stats or activity logs
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await setDoc(doc(ctx.firestore(), "admin_dashboard/stats"), { totalPublishedPosts: 1 });
  });
  await assertFails(getDoc(doc(userDb, "admin_dashboard/stats")));
  await assertSucceeds(getDoc(doc(adminDb, "admin_dashboard/stats")));

  // Ordinary Android user cannot escalate role in users/{uid}
  await assertFails(
    setDoc(doc(userDb, "users/android-user-1"), {
      userId: "android-user-1",
      displayName: "Regular User",
      preferredTheme: "SYSTEM",
      preferredSearchEngine: "GOOGLE",
      role: "ADMIN",
      createdAt: pastServerTime(),
      updatedAt: pastServerTime()
    })
  );

  // Admin cannot write unsafe javascript: URLs either
  await assertFails(
    setDoc(doc(adminDb, "discover_posts/xss"), {
      title: "Unsafe",
      description: "Blocked URL",
      destinationUrl: "javascript:alert(1)",
      categoryId: "tech",
      published: true,
      updatedAt: pastServerTime()
    })
  );
});

test("Phase 6 Smart Links: Admin can read links & stats; ordinary/unauthenticated users cannot read or tamper", async () => {
  const adminDb = testEnv.authenticatedContext("admin-1", { admin: true }).firestore();
  const userDb = testEnv.authenticatedContext("android-user-1").firestore();
  const unauthDb = testEnv.unauthenticatedContext().firestore();

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await setDoc(doc(db, "smart_links/AbC123_xyz89"), {
      linkId: "AbC123_xyz89",
      originalUrl: "https://example.com/post",
      postTitle: "Test Post",
      active: true,
      createdBy: "admin-1"
    });
    await setDoc(doc(db, "smart_link_stats/AbC123_xyz89"), {
      linkId: "AbC123_xyz89",
      totalClicks: 5,
      appOpens: 2,
      playStoreRedirects: 2,
      deferredResolutions: 1
    });
  });

  await assertSucceeds(getDoc(doc(adminDb, "smart_links/AbC123_xyz89")));
  await assertSucceeds(getDoc(doc(adminDb, "smart_link_stats/AbC123_xyz89")));
  await assertFails(getDoc(doc(userDb, "smart_links/AbC123_xyz89")));
  await assertFails(getDoc(doc(unauthDb, "smart_links/AbC123_xyz89")));
  await assertFails(getDoc(doc(userDb, "smart_link_stats/AbC123_xyz89")));
  await assertFails(getDoc(doc(adminDb, "smart_link_dedupe/hash1")));
  await assertFails(
    setDoc(doc(userDb, "smart_links/fake"), {
      linkId: "fake",
      originalUrl: "https://evil.example.com",
      active: true
    })
  );
});

test("Phase 7 Notifications: Admin reads campaigns/history; clients cannot write or read private token/dedupe collections", async () => {
  const adminDb = testEnv.authenticatedContext("admin-1", { admin: true }).firestore();
  const userDb = testEnv.authenticatedContext("android-user-1").firestore();
  const unauthDb = testEnv.unauthenticatedContext().firestore();

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await setDoc(doc(db, "notifications/notif_1"), {
      notificationId: "notif_1",
      campaignId: "camp_1",
      title: "Browser Release Notes",
      message: "Check out new tab isolation improvements.",
      notificationType: "new_browser_feature",
      targetTopic: "general",
      status: "SCHEDULED",
      active: true
    });
    await setDoc(doc(db, "notification_campaigns/camp_1"), {
      campaignDocId: "camp_1",
      campaignName: "Release v1.1",
      notificationId: "notif_1",
      targetTopic: "general",
      status: "SCHEDULED",
      active: true
    });
    await setDoc(doc(db, "fcm_device_tokens/hash_abc123"), {
      tokenHash: "hash_abc123",
      topics: ["general"]
    });
    await setDoc(doc(db, "notification_dedupe/dedupe_1"), {
      type: "open"
    });
  });

  // Admin can read notifications & campaigns, but cannot spoof direct client writes (managed by Cloud Functions)
  await assertSucceeds(getDoc(doc(adminDb, "notifications/notif_1")));
  await assertSucceeds(getDoc(doc(adminDb, "notification_campaigns/camp_1")));
  await assertFails(
    setDoc(doc(adminDb, "notifications/notif_spoof"), { title: "Direct write blocked" })
  );

  // Ordinary & unauthenticated users cannot read notifications/campaigns or write them
  await assertFails(getDoc(doc(userDb, "notifications/notif_1")));
  await assertFails(getDoc(doc(unauthDb, "notifications/notif_1")));
  await assertFails(getDoc(doc(userDb, "notification_campaigns/camp_1")));
  await assertFails(
    setDoc(doc(userDb, "notifications/evil_notif"), {
      title: "Hijack",
      message: "Unauthorized push"
    })
  );

  // Even Admin cannot read/write server-only fcm_device_tokens or notification_dedupe collections
  await assertFails(getDoc(doc(adminDb, "fcm_device_tokens/hash_abc123")));
  await assertFails(getDoc(doc(userDb, "fcm_device_tokens/hash_abc123")));
  await assertFails(getDoc(doc(adminDb, "notification_dedupe/dedupe_1")));
  await assertFails(setDoc(doc(userDb, "notification_dedupe/dedupe_2"), { type: "open" }));
});

