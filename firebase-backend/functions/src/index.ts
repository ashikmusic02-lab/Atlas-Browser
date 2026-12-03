import * as admin from "firebase-admin";
import * as crypto from "node:crypto";
import { onCall, onRequest, HttpsError, CallableRequest } from "firebase-functions/v2/https";
import { onDocumentWritten } from "firebase-functions/v2/firestore";
import { onSchedule } from "firebase-functions/v2/scheduler";
import {
  validateDiscoverPostInput,
  validateDiscoverCategoryInput,
  validateWebsiteShortcutInput,
  validateRemoteAppConfigInput,
  validateSmartLinkInput,
  validateNotificationInput,
  buildFcmTopicMessage,
  canEditOrCancelScheduledNotification,
  NOTIFICATION_TOPICS,
  HONEST_DELIVERY_DISCLAIMER,
  generateSmartLinkId,
  isValidSmartLinkId,
  isSafeSmartLinkDestination,
  buildPlayStoreSmartLinkUrl,
  renderSmartLinkLandingHtml,
  sanitizeText
} from "./validation.mjs";

admin.initializeApp();
const db = admin.firestore();

const DEFAULT_ANDROID_PACKAGE = "com.farhadvarietiesstore.browser";

function getConfiguredAndroidPackage(): string {
  const fromEnv = (process.env.ANDROID_PACKAGE_NAME || "").trim();
  return fromEnv || DEFAULT_ANDROID_PACKAGE;
}

function getConfiguredSmartLinkBaseUrl(): string | null {
  const fromEnv = (process.env.SMART_LINK_BASE_URL || "").trim().replace(/\/+$/, "");
  return fromEnv || null;
}

function buildPublicSmartLinkUrl(linkId: string): { path: string; smartLinkUrl: string | null } {
  const path = `/s/${linkId}`;
  const base = getConfiguredSmartLinkBaseUrl();
  return {
    path,
    smartLinkUrl: base ? `${base}${path}` : null
  };
}

function assertAdmin(request: CallableRequest<unknown>): { uid: string; email: string } {
  if (!request.auth) {
    throw new HttpsError("unauthenticated", "Authentication is required.");
  }
  if (request.auth.token?.admin !== true) {
    throw new HttpsError("permission-denied", "Verified admin permissions are required.");
  }
  return {
    uid: request.auth.uid,
    email: typeof request.auth.token.email === "string" ? request.auth.token.email : ""
  };
}

async function bumpContentRevision(): Promise<void> {
  await db.doc("app_config/public").set(
    {
      discoverEnabled: true,
      shortcutsSyncEnabled: true,
      contentRevision: admin.firestore.FieldValue.increment(1),
      updatedAt: admin.firestore.FieldValue.serverTimestamp()
    },
    { merge: true }
  );
}

async function recordAdminActivity(
  action: string,
  entityType: string,
  entityId: string,
  summary: string,
  actor: { uid: string; email: string }
): Promise<void> {
  await db.collection("admin_activity_logs").add({
    action,
    entityType,
    entityId,
    summary: summary.slice(0, 200),
    actorUid: actor.uid,
    actorEmail: actor.email,
    createdAt: admin.firestore.FieldValue.serverTimestamp()
  });
}

type SmartLinkMetric = "click" | "app_open" | "play_store_redirect" | "deferred_resolution";

async function recordDeduplicatedSmartLinkEvent(
  linkId: string,
  campaignId: string,
  metric: SmartLinkMetric,
  dedupeInput: string
): Promise<boolean> {
  const dedupeHash = crypto
    .createHash("sha256")
    .update(`${linkId}:${metric}:${dedupeInput}`)
    .digest("hex")
    .slice(0, 40);
  const dedupeRef = db.collection("smart_link_dedupe").doc(dedupeHash);

  try {
    await dedupeRef.create({
      linkId,
      metric,
      createdAt: admin.firestore.FieldValue.serverTimestamp()
    });
  } catch (err: unknown) {
    const code = (err as { code?: number | string })?.code;
    if (code === 6 || code === "already-exists") {
      return false;
    }
    throw err;
  }

  const increment = admin.firestore.FieldValue.increment(1);
  const statUpdates: Record<string, unknown> = {
    linkId,
    campaignId,
    updatedAt: admin.firestore.FieldValue.serverTimestamp(),
    lastEventAt: admin.firestore.FieldValue.serverTimestamp()
  };
  const campaignUpdates: Record<string, unknown> = {
    campaignId,
    updatedAt: admin.firestore.FieldValue.serverTimestamp(),
    lastClickAt: admin.firestore.FieldValue.serverTimestamp()
  };

  if (metric === "click") {
    statUpdates.totalClicks = increment;
    campaignUpdates.totalClicks = increment;
  } else if (metric === "app_open") {
    statUpdates.appOpens = increment;
    campaignUpdates.appOpens = increment;
  } else if (metric === "play_store_redirect") {
    statUpdates.playStoreRedirects = increment;
    campaignUpdates.playStoreRedirects = increment;
  } else if (metric === "deferred_resolution") {
    statUpdates.deferredResolutions = increment;
    campaignUpdates.deferredResolutions = increment;
  }

  await Promise.all([
    db.collection("smart_link_stats").doc(linkId).set(statUpdates, { merge: true }),
    db.collection("campaign_analytics").doc(campaignId).set(campaignUpdates, { merge: true })
  ]);

  return true;
}

export async function recomputeDashboardStats(): Promise<Record<string, unknown>> {
  const [
    publishedPostsSnap,
    allPostsSnap,
    allCategoriesSnap,
    activeCategoriesSnap,
    activeShortcutsSnap,
    allShortcutsSnap,
    smartLinksSnap,
    activeSmartLinksSnap,
    smartLinkStatsSnap,
    notificationsSnap,
    sentNotificationsSnap,
    scheduledNotificationsSnap,
    campaignsSnap
  ] = await Promise.all([
    db.collection("discover_posts").where("published", "==", true).count().get(),
    db.collection("discover_posts").count().get(),
    db.collection("discover_categories").count().get(),
    db.collection("discover_categories").where("active", "==", true).count().get(),
    db.collection("website_shortcuts").where("active", "==", true).count().get(),
    db.collection("website_shortcuts").count().get(),
    db.collection("smart_links").count().get(),
    db.collection("smart_links").where("active", "==", true).count().get(),
    db.collection("smart_link_stats").limit(500).get(),
    db.collection("notifications").count().get(),
    db.collection("notifications").where("status", "==", "SENT").count().get(),
    db.collection("notifications").where("status", "==", "SCHEDULED").count().get(),
    db.collection("notification_campaigns").count().get()
  ]);

  let totalSmartLinkClicks = 0;
  let totalSmartLinkAppOpens = 0;
  let totalSmartLinkPlayRedirects = 0;
  let totalSmartLinkDeferredResolutions = 0;
  for (const doc of smartLinkStatsSnap.docs) {
    totalSmartLinkClicks += Number(doc.get("totalClicks") || 0);
    totalSmartLinkAppOpens += Number(doc.get("appOpens") || 0);
    totalSmartLinkPlayRedirects += Number(doc.get("playStoreRedirects") || 0);
    totalSmartLinkDeferredResolutions += Number(doc.get("deferredResolutions") || 0);
  }

  const recentNotificationsSnap = await db.collection("notifications").limit(500).get();
  let totalConfirmedNotificationOpens = 0;
  for (const doc of recentNotificationsSnap.docs) {
    totalConfirmedNotificationOpens += Number(doc.get("confirmedOpens") || 0);
  }

  const totalPosts = allPostsSnap.data().count;
  const totalPublishedPosts = publishedPostsSnap.data().count;
  const stats = {
    totalPublishedPosts,
    totalDraftPosts: Math.max(0, totalPosts - totalPublishedPosts),
    totalPosts,
    totalCategories: allCategoriesSnap.data().count,
    totalActiveCategories: activeCategoriesSnap.data().count,
    totalActiveShortcuts: activeShortcutsSnap.data().count,
    totalShortcuts: allShortcutsSnap.data().count,
    totalSmartLinks: smartLinksSnap.data().count,
    totalActiveSmartLinks: activeSmartLinksSnap.data().count,
    totalSmartLinkClicks,
    totalSmartLinkAppOpens,
    totalSmartLinkPlayRedirects,
    totalSmartLinkDeferredResolutions,
    totalNotificationsCreated: notificationsSnap.data().count,
    totalNotificationsSent: sentNotificationsSnap.data().count,
    totalScheduledNotifications: scheduledNotificationsSnap.data().count,
    totalNotificationCampaigns: campaignsSnap.data().count,
    totalConfirmedNotificationOpens,
    updatedAt: admin.firestore.FieldValue.serverTimestamp()
  };

  await db.doc("admin_dashboard/stats").set(stats, { merge: true });
  return stats;
}

export const upsertDiscoverPost = onCall(async (request) => {
  const actor = assertAdmin(request);
  const data = request.data as Record<string, unknown>;
  try {
    const postId = sanitizeText(data?.postId, 120, "postId", { required: false });
    const payload = validateDiscoverPostInput(data);
    const col = db.collection("discover_posts");
    const docRef = postId ? col.doc(postId) : col.doc();
    const existing = await docRef.get();

    const writeData: Record<string, unknown> = {
      ...payload,
      updatedAt: admin.firestore.FieldValue.serverTimestamp()
    };
    if (!existing.exists) {
      writeData.createdAt = admin.firestore.FieldValue.serverTimestamp();
    }
    if (payload.published && (!existing.exists || !existing.get("publishedAt"))) {
      writeData.publishedAt = admin.firestore.FieldValue.serverTimestamp();
    }

    await docRef.set(writeData, { merge: true });
    await bumpContentRevision();
    await recordAdminActivity(
      existing.exists ? "POST_UPDATED" : "POST_CREATED",
      "discover_post",
      docRef.id,
      `${existing.exists ? "Updated" : "Created"} post: ${payload.title}`,
      actor
    );
    await recomputeDashboardStats();
    return { postId: docRef.id, published: payload.published };
  } catch (err) {
    throw new HttpsError("invalid-argument", (err as Error).message);
  }
});

export const setDiscoverPostPublished = onCall(async (request) => {
  const actor = assertAdmin(request);
  const data = request.data as Record<string, unknown>;
  try {
    const postId = sanitizeText(data?.postId, 120, "postId")!;
    const published = Boolean(data?.published);
    const docRef = db.collection("discover_posts").doc(postId);
    const snap = await docRef.get();
    if (!snap.exists) {
      throw new HttpsError("not-found", "Discover post not found.");
    }

    const updateData: Record<string, unknown> = {
      published,
      updatedAt: admin.firestore.FieldValue.serverTimestamp()
    };
    if (published && !snap.get("publishedAt")) {
      updateData.publishedAt = admin.firestore.FieldValue.serverTimestamp();
    }

    await docRef.update(updateData);
    await bumpContentRevision();
    await recordAdminActivity(
      published ? "POST_PUBLISHED" : "POST_UNPUBLISHED",
      "discover_post",
      postId,
      `${published ? "Published" : "Unpublished"} post: ${snap.get("title") ?? postId}`,
      actor
    );
    await recomputeDashboardStats();
    return { postId, published };
  } catch (err) {
    if (err instanceof HttpsError) throw err;
    throw new HttpsError("invalid-argument", (err as Error).message);
  }
});

export const deleteDiscoverPost = onCall(async (request) => {
  const actor = assertAdmin(request);
  const data = request.data as Record<string, unknown>;
  try {
    const postId = sanitizeText(data?.postId, 120, "postId")!;
    await db.collection("discover_posts").doc(postId).delete();
    await bumpContentRevision();
    await recordAdminActivity("POST_DELETED", "discover_post", postId, `Deleted post ${postId}`, actor);
    await recomputeDashboardStats();
    return { deleted: true, postId };
  } catch (err) {
    throw new HttpsError("invalid-argument", (err as Error).message);
  }
});

export const upsertDiscoverCategory = onCall(async (request) => {
  const actor = assertAdmin(request);
  const data = request.data as Record<string, unknown>;
  try {
    const categoryId = sanitizeText(data?.categoryId, 64, "categoryId")!;
    const payload = validateDiscoverCategoryInput(data);
    await db.collection("discover_categories").doc(categoryId).set(
      {
        ...payload,
        updatedAt: admin.firestore.FieldValue.serverTimestamp()
      },
      { merge: true }
    );
    await bumpContentRevision();
    await recordAdminActivity(
      "CATEGORY_UPSERTED",
      "discover_category",
      categoryId,
      `Saved category: ${payload.label}`,
      actor
    );
    await recomputeDashboardStats();
    return { categoryId, active: payload.active };
  } catch (err) {
    throw new HttpsError("invalid-argument", (err as Error).message);
  }
});

export const upsertWebsiteShortcut = onCall(async (request) => {
  const actor = assertAdmin(request);
  const data = request.data as Record<string, unknown>;
  try {
    const shortcutId = sanitizeText(data?.shortcutId, 120, "shortcutId", { required: false });
    const payload = validateWebsiteShortcutInput(data);
    const col = db.collection("website_shortcuts");
    const docRef = shortcutId ? col.doc(shortcutId) : col.doc();

    await docRef.set(
      {
        ...payload,
        updatedAt: admin.firestore.FieldValue.serverTimestamp()
      },
      { merge: true }
    );
    await recordAdminActivity(
      payload.active ? "SHORTCUT_UPSERTED" : "SHORTCUT_DISABLED",
      "website_shortcut",
      docRef.id,
      `${payload.active ? "Saved" : "Disabled"} shortcut: ${payload.name}`,
      actor
    );
    await recomputeDashboardStats();
    return { shortcutId: docRef.id, active: payload.active };
  } catch (err) {
    throw new HttpsError("invalid-argument", (err as Error).message);
  }
});

export const deleteWebsiteShortcut = onCall(async (request) => {
  const actor = assertAdmin(request);
  const data = request.data as Record<string, unknown>;
  try {
    const shortcutId = sanitizeText(data?.shortcutId, 120, "shortcutId")!;
    await db.collection("website_shortcuts").doc(shortcutId).delete();
    await recordAdminActivity("SHORTCUT_DELETED", "website_shortcut", shortcutId, `Deleted shortcut ${shortcutId}`, actor);
    await recomputeDashboardStats();
    return { deleted: true, shortcutId };
  } catch (err) {
    throw new HttpsError("invalid-argument", (err as Error).message);
  }
});

export const updateRemoteAppConfig = onCall(async (request) => {
  const actor = assertAdmin(request);
  try {
    const payload = validateRemoteAppConfigInput(request.data);
    await db.doc("app_config/public").set(
      {
        ...payload,
        contentRevision: admin.firestore.FieldValue.increment(1),
        updatedAt: admin.firestore.FieldValue.serverTimestamp()
      },
      { merge: true }
    );
    await recordAdminActivity("CONFIG_UPDATED", "app_config", "public", "Updated remote app configuration", actor);
    return { updated: true };
  } catch (err) {
    throw new HttpsError("invalid-argument", (err as Error).message);
  }
});

// --- Phase 6: Admin Smart Link Management Callables ---

export const createSmartLink = onCall(async (request) => {
  const actor = assertAdmin(request);
  try {
    const baseUrl = getConfiguredSmartLinkBaseUrl();
    const disallowedHost = baseUrl ? new URL(baseUrl).hostname : null;
    const validated = validateSmartLinkInput(request.data, {
      disallowedHost,
      requireFutureExpiry: true
    });

    let linkId = "";
    let created = false;
    for (let attempt = 0; attempt < 5; attempt++) {
      linkId = generateSmartLinkId();
      try {
        await db.collection("smart_links").doc(linkId).create({
          linkId,
          slug: linkId,
          originalUrl: validated.originalUrl,
          destinationUrl: validated.originalUrl,
          postTitle: validated.postTitle,
          title: validated.postTitle,
          thumbnailUrl: validated.thumbnailUrl,
          campaignName: validated.campaignName,
          campaignId: validated.campaignId,
          category: validated.category,
          active: validated.active,
          expiresAt: validated.expiresAtMillis
            ? admin.firestore.Timestamp.fromMillis(validated.expiresAtMillis)
            : null,
          createdBy: actor.uid,
          createdAt: admin.firestore.FieldValue.serverTimestamp(),
          updatedAt: admin.firestore.FieldValue.serverTimestamp()
        });
        created = true;
        break;
      } catch (err: unknown) {
        const code = (err as { code?: number | string })?.code;
        if (code !== 6 && code !== "already-exists") throw err;
      }
    }
    if (!created) {
      throw new HttpsError("internal", "Unable to allocate a unique Smart Link identifier.");
    }

    await db.collection("smart_link_stats").doc(linkId).set(
      {
        linkId,
        campaignId: validated.campaignId,
        totalClicks: 0,
        appOpens: 0,
        playStoreRedirects: 0,
        deferredResolutions: 0,
        updatedAt: admin.firestore.FieldValue.serverTimestamp()
      },
      { merge: true }
    );

    await recordAdminActivity(
      "SMART_LINK_CREATED",
      "smart_link",
      linkId,
      `Created Smart Link for: ${validated.postTitle}`,
      actor
    );
    await recomputeDashboardStats();

    const { path, smartLinkUrl } = buildPublicSmartLinkUrl(linkId);
    return {
      linkId,
      path,
      smartLinkUrl,
      campaignId: validated.campaignId,
      active: validated.active
    };
  } catch (err) {
    if (err instanceof HttpsError) throw err;
    throw new HttpsError("invalid-argument", (err as Error).message);
  }
});

export const updateSmartLink = onCall(async (request) => {
  const actor = assertAdmin(request);
  const data = request.data as Record<string, unknown>;
  try {
    const linkId = String(data?.linkId || "").trim();
    if (!isValidSmartLinkId(linkId)) {
      throw new HttpsError("invalid-argument", "A valid linkId is required.");
    }
    const docRef = db.collection("smart_links").doc(linkId);
    const snap = await docRef.get();
    if (!snap.exists) {
      throw new HttpsError("not-found", "Smart Link not found.");
    }

    const baseUrl = getConfiguredSmartLinkBaseUrl();
    const disallowedHost = baseUrl ? new URL(baseUrl).hostname : null;
    const validated = validateSmartLinkInput(data, {
      disallowedHost,
      requireFutureExpiry: false
    });

    await docRef.update({
      originalUrl: validated.originalUrl,
      destinationUrl: validated.originalUrl,
      postTitle: validated.postTitle,
      title: validated.postTitle,
      thumbnailUrl: validated.thumbnailUrl,
      campaignName: validated.campaignName,
      campaignId: validated.campaignId,
      category: validated.category,
      active: validated.active,
      expiresAt: validated.expiresAtMillis
        ? admin.firestore.Timestamp.fromMillis(validated.expiresAtMillis)
        : null,
      updatedAt: admin.firestore.FieldValue.serverTimestamp()
    });

    await recordAdminActivity(
      "SMART_LINK_UPDATED",
      "smart_link",
      linkId,
      `Updated Smart Link: ${validated.postTitle}`,
      actor
    );
    await recomputeDashboardStats();
    const { path, smartLinkUrl } = buildPublicSmartLinkUrl(linkId);
    return { linkId, path, smartLinkUrl, active: validated.active };
  } catch (err) {
    if (err instanceof HttpsError) throw err;
    throw new HttpsError("invalid-argument", (err as Error).message);
  }
});

export const setSmartLinkStatus = onCall(async (request) => {
  const actor = assertAdmin(request);
  const data = request.data as Record<string, unknown>;
  try {
    const linkId = String(data?.linkId || "").trim();
    if (!isValidSmartLinkId(linkId)) {
      throw new HttpsError("invalid-argument", "A valid linkId is required.");
    }
    const docRef = db.collection("smart_links").doc(linkId);
    const snap = await docRef.get();
    if (!snap.exists) {
      throw new HttpsError("not-found", "Smart Link not found.");
    }

    const expireNow = Boolean(data?.expireNow);
    const active = expireNow ? false : Boolean(data?.active);
    const updatePayload: Record<string, unknown> = {
      active,
      updatedAt: admin.firestore.FieldValue.serverTimestamp()
    };
    if (expireNow) {
      updatePayload.expiresAt = admin.firestore.Timestamp.now();
    }

    await docRef.update(updatePayload);
    await recordAdminActivity(
      expireNow ? "SMART_LINK_EXPIRED" : active ? "SMART_LINK_ENABLED" : "SMART_LINK_DISABLED",
      "smart_link",
      linkId,
      `${expireNow ? "Expired" : active ? "Enabled" : "Disabled"} Smart Link ${linkId}`,
      actor
    );
    await recomputeDashboardStats();
    return { linkId, active, expired: expireNow };
  } catch (err) {
    if (err instanceof HttpsError) throw err;
    throw new HttpsError("invalid-argument", (err as Error).message);
  }
});

export const deleteSmartLink = onCall(async (request) => {
  const actor = assertAdmin(request);
  const data = request.data as Record<string, unknown>;
  try {
    const linkId = String(data?.linkId || "").trim();
    if (!isValidSmartLinkId(linkId)) {
      throw new HttpsError("invalid-argument", "A valid linkId is required.");
    }
    await db.collection("smart_links").doc(linkId).delete();
    await recordAdminActivity("SMART_LINK_DELETED", "smart_link", linkId, `Deleted Smart Link ${linkId}`, actor);
    await recomputeDashboardStats();
    return { deleted: true, linkId };
  } catch (err) {
    if (err instanceof HttpsError) throw err;
    throw new HttpsError("invalid-argument", (err as Error).message);
  }
});

export const getSmartLinkAnalytics = onCall(async (request) => {
  assertAdmin(request);
  const [linksSnap, statsSnap, campaignsSnap] = await Promise.all([
    db.collection("smart_links").orderBy("createdAt", "desc").limit(200).get(),
    db.collection("smart_link_stats").limit(200).get(),
    db.collection("campaign_analytics").limit(100).get()
  ]);

  const statsByLinkId = new Map<string, Record<string, unknown>>();
  for (const doc of statsSnap.docs) {
    statsByLinkId.set(doc.id, doc.data());
  }

  const links = linksSnap.docs.map((doc) => {
    const linkData = doc.data();
    const linkStats = statsByLinkId.get(doc.id) || {};
    const { path, smartLinkUrl } = buildPublicSmartLinkUrl(doc.id);
    return {
      linkId: doc.id,
      path,
      smartLinkUrl,
      originalUrl: linkData.originalUrl,
      postTitle: linkData.postTitle,
      thumbnailUrl: linkData.thumbnailUrl ?? null,
      campaignName: linkData.campaignName ?? null,
      campaignId: linkData.campaignId ?? "organic",
      category: linkData.category ?? null,
      active: Boolean(linkData.active),
      expiresAtMillis: linkData.expiresAt?.toMillis?.() ?? null,
      createdAtMillis: linkData.createdAt?.toMillis?.() ?? null,
      totalClicks: Number(linkStats.totalClicks || 0),
      appOpens: Number(linkStats.appOpens || 0),
      playStoreRedirects: Number(linkStats.playStoreRedirects || 0),
      deferredResolutions: Number(linkStats.deferredResolutions || 0)
    };
  });

  const campaigns = campaignsSnap.docs.map((doc) => ({
    campaignId: doc.id,
    ...doc.data()
  }));

  return { links, campaigns };
});

// --- Phase 6: Public / Android Smart Link Resolution & Web Redirect Handler ---

function evaluateSmartLinkDoc(
  linkId: string,
  snap: admin.firestore.DocumentSnapshot
): {
  status: "ACTIVE" | "INVALID" | "DISABLED" | "EXPIRED";
  originalUrl: string | null;
  postTitle: string | null;
  thumbnailUrl: string | null;
  campaignName: string | null;
  campaignId: string;
  category: string | null;
} {
  if (!snap.exists) {
    return {
      status: "INVALID",
      originalUrl: null,
      postTitle: null,
      thumbnailUrl: null,
      campaignName: null,
      campaignId: "organic",
      category: null
    };
  }
  const data = snap.data() || {};
  const expiresAt = data.expiresAt as admin.firestore.Timestamp | null | undefined;
  const expired = Boolean(expiresAt && typeof expiresAt.toMillis === "function" && expiresAt.toMillis() <= Date.now());
  const originalUrl = String(data.originalUrl || "").trim();

  if (expired) {
    return {
      status: "EXPIRED",
      originalUrl: null,
      postTitle: typeof data.postTitle === "string" ? data.postTitle : null,
      thumbnailUrl: null,
      campaignName: typeof data.campaignName === "string" ? data.campaignName : null,
      campaignId: String(data.campaignId || "organic"),
      category: typeof data.category === "string" ? data.category : null
    };
  }

  if (data.active !== true) {
    return {
      status: "DISABLED",
      originalUrl: null,
      postTitle: typeof data.postTitle === "string" ? data.postTitle : null,
      thumbnailUrl: null,
      campaignName: typeof data.campaignName === "string" ? data.campaignName : null,
      campaignId: String(data.campaignId || "organic"),
      category: typeof data.category === "string" ? data.category : null
    };
  }

  const baseUrl = getConfiguredSmartLinkBaseUrl();
  const disallowedHost = baseUrl ? new URL(baseUrl).hostname : null;
  if (!isSafeSmartLinkDestination(originalUrl, disallowedHost)) {
    return {
      status: "INVALID",
      originalUrl: null,
      postTitle: null,
      thumbnailUrl: null,
      campaignName: null,
      campaignId: "organic",
      category: null
    };
  }

  return {
    status: "ACTIVE",
    originalUrl,
    postTitle: typeof data.postTitle === "string" ? data.postTitle : null,
    thumbnailUrl: typeof data.thumbnailUrl === "string" && isSafeSmartLinkDestination(data.thumbnailUrl)
      ? data.thumbnailUrl
      : null,
    campaignName: typeof data.campaignName === "string" ? data.campaignName : null,
    campaignId: String(data.campaignId || "organic"),
    category: typeof data.category === "string" ? data.category : null
  };
}

export const resolveSmartLink = onCall(async (request) => {
  const data = (request.data || {}) as Record<string, unknown>;
  const linkId = String(data.linkId || "").trim();
  if (!isValidSmartLinkId(linkId)) {
    return { valid: false, status: "INVALID", linkId };
  }

  const snap = await db.collection("smart_links").doc(linkId).get();
  const evaluated = evaluateSmartLinkDoc(linkId, snap);
  if (evaluated.status !== "ACTIVE" || !evaluated.originalUrl) {
    return {
      valid: false,
      status: evaluated.status,
      linkId
    };
  }

  const source = String(data.source || "app_link");
  const eventToken = typeof data.eventToken === "string"
    ? data.eventToken.trim().slice(0, 96)
    : "";

  if (eventToken.length >= 8) {
    if (source === "install_referrer") {
      await recordDeduplicatedSmartLinkEvent(linkId, evaluated.campaignId, "deferred_resolution", eventToken);
    } else {
      await recordDeduplicatedSmartLinkEvent(linkId, evaluated.campaignId, "app_open", eventToken);
      await recordDeduplicatedSmartLinkEvent(linkId, evaluated.campaignId, "click", `app:${eventToken}`);
    }
  }

  return {
    valid: true,
    status: "ACTIVE",
    linkId,
    originalUrl: evaluated.originalUrl,
    postTitle: evaluated.postTitle,
    thumbnailUrl: evaluated.thumbnailUrl,
    campaignName: evaluated.campaignName,
    category: evaluated.category
  };
});

export const smartLinkRedirect = onRequest(async (req, res) => {
  res.setHeader("Cache-Control", "no-store, max-age=0");
  res.setHeader("X-Content-Type-Options", "nosniff");
  res.setHeader(
    "Content-Security-Policy",
    "default-src 'none'; img-src https: http:; style-src 'unsafe-inline'; base-uri 'none'; form-action 'none'"
  );

  // Supports /s/<linkId> and /s/<linkId>/install
  const match = (req.path || "").match(/^\/s\/([A-Za-z0-9_-]{6,64})(?:\/(install))?\/?$/);
  if (!match) {
    res.status(404).type("html").send(
      renderSmartLinkLandingHtml({ status: "INVALID" })
    );
    return;
  }

  const linkId = match[1];
  const isInstallAction = match[2] === "install";
  const snap = await db.collection("smart_links").doc(linkId).get();
  const evaluated = evaluateSmartLinkDoc(linkId, snap);

  if (evaluated.status !== "ACTIVE" || !evaluated.originalUrl) {
    const httpCode = evaluated.status === "INVALID" ? 404 : 410;
    res.status(httpCode).type("html").send(
      renderSmartLinkLandingHtml({ status: evaluated.status, linkId })
    );
    return;
  }

  // Coarse 60-second privacy-preserving dedupe key using hashed request metadata (no PII saved).
  const minuteBucket = Math.floor(Date.now() / 60000);
  const coarseSource = `${req.headers["user-agent"] || ""}|${req.ip || ""}|${minuteBucket}`;
  const playStoreUrl = buildPlayStoreSmartLinkUrl({
    packageName: getConfiguredAndroidPackage(),
    linkId,
    campaignId: evaluated.campaignId
  });

  if (isInstallAction) {
    await recordDeduplicatedSmartLinkEvent(linkId, evaluated.campaignId, "play_store_redirect", coarseSource);
    res.redirect(302, playStoreUrl);
    return;
  }

  await recordDeduplicatedSmartLinkEvent(linkId, evaluated.campaignId, "click", coarseSource);
  const { smartLinkUrl } = buildPublicSmartLinkUrl(linkId);
  const html = renderSmartLinkLandingHtml({
    status: "ACTIVE",
    linkId,
    postTitle: evaluated.postTitle || "Open in Atlas Browser",
    thumbnailUrl: evaluated.thumbnailUrl,
    category: evaluated.category,
    originalUrl: evaluated.originalUrl,
    playStoreUrl,
    installPath: `/s/${linkId}/install`,
    appUrl: smartLinkUrl
  });
  res.status(200).type("html").send(html);
});

export const getAdminDashboardStats = onCall(async (request) => {
  assertAdmin(request);
  const stats = await recomputeDashboardStats();
  const recentSnap = await db
    .collection("admin_activity_logs")
    .orderBy("createdAt", "desc")
    .limit(15)
    .get();
  const recentActivity = recentSnap.docs.map((doc) => ({ id: doc.id, ...doc.data() }));
  return { stats, recentActivity };
});

export const syncStatsOnPostWrite = onDocumentWritten("discover_posts/{postId}", async () => {
  await recomputeDashboardStats();
});

export const syncStatsOnCategoryWrite = onDocumentWritten("discover_categories/{categoryId}", async () => {
  await recomputeDashboardStats();
});

export const syncStatsOnShortcutWrite = onDocumentWritten("website_shortcuts/{shortcutId}", async () => {
  await recomputeDashboardStats();
});

export const syncStatsOnSmartLinkWrite = onDocumentWritten("smart_links/{linkId}", async () => {
  await recomputeDashboardStats();
});

// --- Phase 7: Push Notification & Campaign Management Cloud Functions ---

async function assertLinkedSmartLinkActiveIfPresent(smartLinkId: string | null): Promise<void> {
  if (!smartLinkId) return;
  const snap = await db.collection("smart_links").doc(smartLinkId).get();
  const evaluated = evaluateSmartLinkDoc(smartLinkId, snap);
  if (evaluated.status !== "ACTIVE") {
    throw new HttpsError(
      "failed-precondition",
      `Linked Smart Link (${smartLinkId}) is ${evaluated.status.toLowerCase()} and cannot be dispatched.`
    );
  }
}

async function dispatchLockedNotificationDoc(notificationId: string): Promise<{
  sent: boolean;
  fcmMessageId: string | null;
  errorMessage?: string;
}> {
  const notifRef = db.collection("notifications").doc(notificationId);
  let lockedData: FirebaseFirestore.DocumentData | null = null;

  await db.runTransaction(async (tx) => {
    const snap = await tx.get(notifRef);
    if (!snap.exists) {
      throw new HttpsError("not-found", "Notification not found.");
    }
    const data = snap.data() || {};
    if (data.active !== true) {
      throw new HttpsError("failed-precondition", "Notification is inactive.");
    }
    if (!canEditOrCancelScheduledNotification(String(data.status || ""))) {
      throw new HttpsError(
        "failed-precondition",
        `Notification is already in status ${data.status || "UNKNOWN"} and cannot be re-sent.`
      );
    }
    lockedData = data;
    tx.update(notifRef, {
      status: "SENDING",
      updatedAt: admin.firestore.FieldValue.serverTimestamp()
    });
  });

  const data = lockedData!;
  const campaignId = typeof data.campaignId === "string" ? data.campaignId : null;
  const campaignRef = campaignId ? db.collection("notification_campaigns").doc(campaignId) : null;

  try {
    if (typeof data.smartLinkId === "string" && data.smartLinkId) {
      await assertLinkedSmartLinkActiveIfPresent(data.smartLinkId);
    }
    const fcmMessage = buildFcmTopicMessage({
      notificationId,
      campaignId: campaignId || "organic",
      payload: {
        title: String(data.title || ""),
        message: String(data.message || ""),
        imageUrl: typeof data.imageUrl === "string" ? data.imageUrl : null,
        notificationType: String(data.notificationType || "general_announcement"),
        targetTopic: String(data.targetTopic || "general"),
        channelId: String(data.channelId || "atlas_general"),
        destinationUrl: typeof data.destinationUrl === "string" ? data.destinationUrl : null,
        smartLinkId: typeof data.smartLinkId === "string" ? data.smartLinkId : null,
        active: Boolean(data.active),
        scheduledAtMillis: data.scheduledAt?.toMillis?.() ?? null
      }
    });

    const fcmMessageId = await admin.messaging().send(fcmMessage);
    await notifRef.set(
      {
        status: "SENT",
        fcmMessageId,
        dispatchAccepted: 1,
        deliveryReceiptMode: "TOPIC_DISPATCH_ACCEPTED_NO_DEVICE_RECEIPTS",
        metricsDisclaimer: HONEST_DELIVERY_DISCLAIMER,
        sentAt: admin.firestore.FieldValue.serverTimestamp(),
        updatedAt: admin.firestore.FieldValue.serverTimestamp()
      },
      { merge: true }
    );
    if (campaignRef) {
      await campaignRef.set(
        {
          status: "SENT",
          fcmMessageId,
          sentAt: admin.firestore.FieldValue.serverTimestamp(),
          updatedAt: admin.firestore.FieldValue.serverTimestamp()
        },
        { merge: true }
      );
    }
    return { sent: true, fcmMessageId };
  } catch (err: unknown) {
    const reason = (err as Error)?.message || "FCM dispatch failed.";
    await notifRef.set(
      {
        status: "FAILED",
        failureReason: reason.slice(0, 300),
        updatedAt: admin.firestore.FieldValue.serverTimestamp()
      },
      { merge: true }
    );
    if (campaignRef) {
      await campaignRef.set(
        {
          status: "FAILED",
          failureReason: reason.slice(0, 300),
          updatedAt: admin.firestore.FieldValue.serverTimestamp()
        },
        { merge: true }
      );
    }
    return { sent: false, fcmMessageId: null, errorMessage: reason };
  }
}

export const createNotificationCampaign = onCall(async (request) => {
  const actor = assertAdmin(request);
  const data = (request.data || {}) as Record<string, unknown>;
  try {
    const baseUrl = getConfiguredSmartLinkBaseUrl();
    const disallowedHost = baseUrl ? new URL(baseUrl).hostname : null;
    const validated = validateNotificationInput(data, {
      disallowedHost,
      requireFutureSchedule: true
    });
    await assertLinkedSmartLinkActiveIfPresent(validated.smartLinkId);

    const bucket10Min = Math.floor(Date.now() / (10 * 60 * 1000));
    const idempotencySource = `${validated.notificationType}|${validated.targetTopic}|${validated.title}|${validated.message}|${validated.smartLinkId || ""}|${validated.destinationUrl || ""}|${bucket10Min}`;
    const dedupeHash = crypto.createHash("sha256").update(idempotencySource).digest("hex").slice(0, 40);
    if (data.allowDuplicate !== true) {
      try {
        await db.collection("notification_dedupe").doc(`create_${dedupeHash}`).create({
          type: "campaign_create",
          createdAt: admin.firestore.FieldValue.serverTimestamp()
        });
      } catch (err: unknown) {
        const code = (err as { code?: number | string })?.code;
        if (code === 6 || code === "already-exists") {
          throw new HttpsError(
            "already-exists",
            "An identical notification campaign was just created. Wait 10 minutes or confirm duplicate intentionally."
          );
        }
        throw err;
      }
    }

    const notifRef = db.collection("notifications").doc();
    const campaignDocRef = db.collection("notification_campaigns").doc();
    const initialStatus = validated.scheduledAtMillis ? "SCHEDULED" : "DRAFT";
    const scheduledTimestamp = validated.scheduledAtMillis
      ? admin.firestore.Timestamp.fromMillis(validated.scheduledAtMillis)
      : null;

    await Promise.all([
      notifRef.set({
        notificationId: notifRef.id,
        campaignId: campaignDocRef.id,
        campaignSlug: validated.campaignId,
        title: validated.title,
        message: validated.message,
        imageUrl: validated.imageUrl,
        notificationType: validated.notificationType,
        targetTopic: validated.targetTopic,
        channelId: validated.channelId,
        destinationUrl: validated.destinationUrl,
        smartLinkId: validated.smartLinkId,
        status: initialStatus,
        active: validated.active,
        scheduledAt: scheduledTimestamp,
        sentAt: null,
        dispatchAccepted: 0,
        confirmedOpens: 0,
        deliveryReceiptMode: "TOPIC_DISPATCH_ACCEPTED_NO_DEVICE_RECEIPTS",
        metricsDisclaimer: HONEST_DELIVERY_DISCLAIMER,
        createdBy: actor.uid,
        createdAt: admin.firestore.FieldValue.serverTimestamp(),
        updatedAt: admin.firestore.FieldValue.serverTimestamp()
      }),
      campaignDocRef.set({
        campaignDocId: campaignDocRef.id,
        campaignSlug: validated.campaignId,
        campaignName: validated.campaignName,
        campaignDescription: validated.campaignDescription,
        notificationId: notifRef.id,
        targetTopic: validated.targetTopic,
        notificationType: validated.notificationType,
        smartLinkId: validated.smartLinkId,
        destinationUrl: validated.destinationUrl,
        status: initialStatus,
        active: validated.active,
        scheduledAt: scheduledTimestamp,
        sentAt: null,
        confirmedOpens: 0,
        metricsDisclaimer: HONEST_DELIVERY_DISCLAIMER,
        createdBy: actor.uid,
        createdAt: admin.firestore.FieldValue.serverTimestamp(),
        updatedAt: admin.firestore.FieldValue.serverTimestamp()
      })
    ]);

    await recordAdminActivity(
      "NOTIFICATION_CAMPAIGN_CREATED",
      "notification_campaign",
      notifRef.id,
      `Created ${initialStatus} notification (${validated.targetTopic}): ${validated.title}`,
      actor
    );
    await recomputeDashboardStats();
    return {
      notificationId: notifRef.id,
      campaignId: campaignDocRef.id,
      status: initialStatus,
      targetTopic: validated.targetTopic
    };
  } catch (err: unknown) {
    if (err instanceof HttpsError) throw err;
    throw new HttpsError("invalid-argument", (err as Error).message);
  }
});

export const updateScheduledNotification = onCall(async (request) => {
  const actor = assertAdmin(request);
  const data = (request.data || {}) as Record<string, unknown>;
  try {
    const notificationId = sanitizeText(data.notificationId, 120, "notificationId")!;
    const notifRef = db.collection("notifications").doc(notificationId);
    const existingSnap = await notifRef.get();
    if (!existingSnap.exists) {
      throw new HttpsError("not-found", "Notification not found.");
    }
    const existing = existingSnap.data() || {};
    if (!canEditOrCancelScheduledNotification(String(existing.status || ""))) {
      throw new HttpsError(
        "failed-precondition",
        `Only DRAFT or SCHEDULED notifications can be edited (current: ${existing.status}).`
      );
    }

    const baseUrl = getConfiguredSmartLinkBaseUrl();
    const disallowedHost = baseUrl ? new URL(baseUrl).hostname : null;
    const validated = validateNotificationInput(data, {
      disallowedHost,
      requireFutureSchedule: true
    });
    await assertLinkedSmartLinkActiveIfPresent(validated.smartLinkId);

    const nextStatus = validated.scheduledAtMillis ? "SCHEDULED" : "DRAFT";
    const scheduledTimestamp = validated.scheduledAtMillis
      ? admin.firestore.Timestamp.fromMillis(validated.scheduledAtMillis)
      : null;

    await notifRef.set(
      {
        title: validated.title,
        message: validated.message,
        imageUrl: validated.imageUrl,
        notificationType: validated.notificationType,
        targetTopic: validated.targetTopic,
        channelId: validated.channelId,
        destinationUrl: validated.destinationUrl,
        smartLinkId: validated.smartLinkId,
        status: nextStatus,
        active: validated.active,
        scheduledAt: scheduledTimestamp,
        updatedAt: admin.firestore.FieldValue.serverTimestamp()
      },
      { merge: true }
    );

    if (typeof existing.campaignId === "string" && existing.campaignId) {
      await db.collection("notification_campaigns").doc(existing.campaignId).set(
        {
          campaignName: validated.campaignName,
          campaignDescription: validated.campaignDescription,
          targetTopic: validated.targetTopic,
          notificationType: validated.notificationType,
          smartLinkId: validated.smartLinkId,
          destinationUrl: validated.destinationUrl,
          status: nextStatus,
          active: validated.active,
          scheduledAt: scheduledTimestamp,
          updatedAt: admin.firestore.FieldValue.serverTimestamp()
        },
        { merge: true }
      );
    }

    await recordAdminActivity(
      "NOTIFICATION_UPDATED",
      "notification_campaign",
      notificationId,
      `Updated ${nextStatus} notification: ${validated.title}`,
      actor
    );
    await recomputeDashboardStats();
    return { notificationId, status: nextStatus };
  } catch (err: unknown) {
    if (err instanceof HttpsError) throw err;
    throw new HttpsError("invalid-argument", (err as Error).message);
  }
});

export const sendNotificationNow = onCall(async (request) => {
  const actor = assertAdmin(request);
  const data = (request.data || {}) as Record<string, unknown>;
  try {
    const notificationId = sanitizeText(data.notificationId, 120, "notificationId")!;
    const result = await dispatchLockedNotificationDoc(notificationId);
    if (!result.sent) {
      throw new HttpsError("failed-precondition", result.errorMessage || "Failed to send notification.");
    }
    await recordAdminActivity(
      "NOTIFICATION_SENT",
      "notification_campaign",
      notificationId,
      `Dispatched notification ${notificationId} via FCM`,
      actor
    );
    await recomputeDashboardStats();
    return {
      sent: true,
      notificationId,
      fcmMessageId: result.fcmMessageId,
      deliveryReceiptMode: "TOPIC_DISPATCH_ACCEPTED_NO_DEVICE_RECEIPTS",
      metricsDisclaimer: HONEST_DELIVERY_DISCLAIMER
    };
  } catch (err: unknown) {
    if (err instanceof HttpsError) throw err;
    throw new HttpsError("invalid-argument", (err as Error).message);
  }
});

export const cancelScheduledNotification = onCall(async (request) => {
  const actor = assertAdmin(request);
  const data = (request.data || {}) as Record<string, unknown>;
  try {
    const notificationId = sanitizeText(data.notificationId, 120, "notificationId")!;
    const notifRef = db.collection("notifications").doc(notificationId);
    let campaignId: string | null = null;

    await db.runTransaction(async (tx) => {
      const snap = await tx.get(notifRef);
      if (!snap.exists) {
        throw new HttpsError("not-found", "Notification not found.");
      }
      const existing = snap.data() || {};
      if (!canEditOrCancelScheduledNotification(String(existing.status || ""))) {
        throw new HttpsError(
          "failed-precondition",
          `Cannot cancel notification in status ${existing.status}.`
        );
      }
      campaignId = typeof existing.campaignId === "string" ? existing.campaignId : null;
      tx.update(notifRef, {
        status: "CANCELLED",
        active: false,
        cancelledAt: admin.firestore.FieldValue.serverTimestamp(),
        updatedAt: admin.firestore.FieldValue.serverTimestamp()
      });
    });

    if (campaignId) {
      await db.collection("notification_campaigns").doc(campaignId).set(
        {
          status: "CANCELLED",
          active: false,
          updatedAt: admin.firestore.FieldValue.serverTimestamp()
        },
        { merge: true }
      );
    }

    await recordAdminActivity(
      "NOTIFICATION_CANCELLED",
      "notification_campaign",
      notificationId,
      `Cancelled scheduled notification ${notificationId}`,
      actor
    );
    await recomputeDashboardStats();
    return { cancelled: true, notificationId, status: "CANCELLED" };
  } catch (err: unknown) {
    if (err instanceof HttpsError) throw err;
    throw new HttpsError("invalid-argument", (err as Error).message);
  }
});

export const getNotificationCampaignStats = onCall(async (request) => {
  assertAdmin(request);
  const [notifsSnap, campaignsSnap] = await Promise.all([
    db.collection("notifications").orderBy("createdAt", "desc").limit(100).get(),
    db.collection("notification_campaigns").orderBy("createdAt", "desc").limit(100).get()
  ]);

  const notifications = notifsSnap.docs.map((doc) => ({
    id: doc.id,
    ...doc.data()
  }));
  const campaigns = campaignsSnap.docs.map((doc) => ({
    id: doc.id,
    ...doc.data()
  }));

  return {
    notifications,
    campaigns,
    metricsDisclaimer: HONEST_DELIVERY_DISCLAIMER
  };
});

export const dispatchDueScheduledNotifications = onSchedule("every 5 minutes", async () => {
  const nowTs = admin.firestore.Timestamp.now();
  const dueSnap = await db
    .collection("notifications")
    .where("status", "==", "SCHEDULED")
    .where("scheduledAt", "<=", nowTs)
    .limit(25)
    .get();

  if (dueSnap.empty) return;
  for (const doc of dueSnap.docs) {
    if (doc.get("active") !== true) continue;
    await dispatchLockedNotificationDoc(doc.id);
  }
  await recomputeDashboardStats();
});

// Stores hashed token metadata strictly server-side; never readable by Admin frontend or browser clients.
export const registerFcmDeviceToken = onCall(async (request) => {
  const data = (request.data || {}) as Record<string, unknown>;
  const rawToken = typeof data.token === "string" ? data.token.trim() : "";
  if (rawToken.length < 20 || rawToken.length > 4096) {
    throw new HttpsError("invalid-argument", "Invalid FCM registration token.");
  }
  const installNonce = sanitizeText(data.installNonce || "anon", 64, "installNonce", { required: false }) || "anon";
  const rawTopics = Array.isArray(data.topics) ? data.topics : [];
  const validTopics = rawTopics
    .map((t) => String(t).trim().toLowerCase())
    .filter((t) => NOTIFICATION_TOPICS.includes(t));

  const tokenHash = crypto.createHash("sha256").update(rawToken).digest("hex").slice(0, 48);
  await db.collection("fcm_device_tokens").doc(tokenHash).set(
    {
      tokenHash,
      installNonce,
      topics: Array.from(new Set(validTopics)),
      updatedAt: admin.firestore.FieldValue.serverTimestamp()
    },
    { merge: true }
  );

  return { registered: true, tokenHashPrefix: tokenHash.slice(0, 8) };
});

export const trackNotificationEvent = onCall(async (request) => {
  const data = (request.data || {}) as Record<string, unknown>;
  const notificationId = typeof data.notificationId === "string" ? data.notificationId.trim().slice(0, 120) : "";
  const campaignId = typeof data.campaignId === "string" ? data.campaignId.trim().slice(0, 120) : "";
  const eventType = String(data.eventType || "open").trim().toLowerCase();
  const eventToken = typeof data.eventToken === "string" ? data.eventToken.trim().slice(0, 96) : "";

  if (eventType !== "open" || (!notificationId && !campaignId) || eventToken.length < 8) {
    return { tracked: false };
  }

  const dedupeHash = crypto
    .createHash("sha256")
    .update(`notif_open:${notificationId}:${campaignId}:${eventToken}`)
    .digest("hex")
    .slice(0, 40);

  try {
    await db.collection("notification_dedupe").doc(dedupeHash).create({
      notificationId: notificationId || null,
      campaignId: campaignId || null,
      eventType: "open",
      createdAt: admin.firestore.FieldValue.serverTimestamp()
    });
  } catch (err: unknown) {
    const code = (err as { code?: number | string })?.code;
    if (code === 6 || code === "already-exists") {
      return { tracked: false, deduplicated: true };
    }
    throw err;
  }

  const increment = admin.firestore.FieldValue.increment(1);
  const writes: Promise<unknown>[] = [];
  if (notificationId) {
    writes.push(
      db.collection("notifications").doc(notificationId).set(
        {
          confirmedOpens: increment,
          lastOpenedAt: admin.firestore.FieldValue.serverTimestamp()
        },
        { merge: true }
      )
    );
  }
  if (campaignId) {
    writes.push(
      db.collection("notification_campaigns").doc(campaignId).set(
        {
          confirmedOpens: increment,
          lastOpenedAt: admin.firestore.FieldValue.serverTimestamp()
        },
        { merge: true }
      )
    );
  }

  await Promise.all(writes);
  await recomputeDashboardStats();
  return { tracked: true };
});

