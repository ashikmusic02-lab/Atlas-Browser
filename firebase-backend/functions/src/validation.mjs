// Pure validation and Smart Link helpers shared by Cloud Functions and tested directly via Node.
import crypto from "node:crypto";

const BLOCKED_SCRIPT_PATTERN = /<\s*\/?\s*script|javascript:|data:|vbscript:/i;
const SMART_LINK_ID_PATTERN = /^[A-Za-z0-9_-]{6,64}$/;
const CAMPAIGN_ID_PATTERN = /^[a-z0-9_-]{1,64}$/;

export function isValidExternalHttpUrl(rawUrl) {
  if (typeof rawUrl !== "string") return false;
  const trimmed = rawUrl.trim();
  if (trimmed.length < 8 || trimmed.length > 2048) return false;
  try {
    const parsed = new URL(trimmed);
    const protocol = parsed.protocol.toLowerCase();
    return (protocol === "https:" || protocol === "http:") && Boolean(parsed.hostname);
  } catch {
    return false;
  }
}

function isPrivateOrLoopbackHost(hostname) {
  const host = String(hostname || "").toLowerCase().replace(/^\[|\]$/g, "");
  if (
    host === "localhost" ||
    host === "::1" ||
    host === "0.0.0.0" ||
    host.endsWith(".local") ||
    host.endsWith(".internal")
  ) {
    return true;
  }
  const ipv4Parts = host.match(/^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$/);
  if (!ipv4Parts) return false;
  const a = Number(ipv4Parts[1]);
  const b = Number(ipv4Parts[2]);
  if (a === 127 || a === 10 || a === 0) return true;
  if (a === 169 && b === 254) return true;
  if (a === 172 && b >= 16 && b <= 31) return true;
  if (a === 192 && b === 168) return true;
  return false;
}

export function isSafeSmartLinkDestination(rawUrl, disallowedHost = null) {
  if (!isValidExternalHttpUrl(rawUrl)) return false;
  try {
    const parsed = new URL(rawUrl.trim());
    if (isPrivateOrLoopbackHost(parsed.hostname)) return false;
    if (
      disallowedHost &&
      parsed.hostname.toLowerCase() === String(disallowedHost).toLowerCase() &&
      parsed.pathname.startsWith("/s/")
    ) {
      return false;
    }
    return true;
  } catch {
    return false;
  }
}

export function isValidSmartLinkId(value) {
  return typeof value === "string" && SMART_LINK_ID_PATTERN.test(value.trim());
}

export function generateSmartLinkId() {
  // 9 random bytes = 72 bits of entropy -> 12 URL-safe base64url characters, non-guessable.
  return crypto.randomBytes(9).toString("base64url");
}

export function normalizeCampaignId(campaignName, explicitCampaignId = null) {
  if (typeof explicitCampaignId === "string" && CAMPAIGN_ID_PATTERN.test(explicitCampaignId.trim())) {
    return explicitCampaignId.trim();
  }
  if (typeof campaignName !== "string" || !campaignName.trim()) {
    return "organic";
  }
  const normalized = campaignName
    .trim()
    .toLowerCase()
    .replace(/[^a-z0-9]+/g, "-")
    .replace(/^-+|-+$/g, "")
    .slice(0, 64);
  return normalized || "organic";
}

export function sanitizeText(value, maxLen, fieldName, { required = true } = {}) {
  if (value === undefined || value === null) {
    if (required) throw new Error(`${fieldName} is required.`);
    return null;
  }
  if (typeof value !== "string") {
    throw new Error(`${fieldName} must be a string.`);
  }
  const trimmed = value.trim();
  if (required && trimmed.length === 0) {
    throw new Error(`${fieldName} must not be blank.`);
  }
  if (trimmed.length > maxLen) {
    throw new Error(`${fieldName} exceeds maximum length of ${maxLen}.`);
  }
  if (BLOCKED_SCRIPT_PATTERN.test(trimmed)) {
    throw new Error(`${fieldName} contains disallowed script content.`);
  }
  return trimmed.length === 0 ? null : trimmed;
}

export function parseOptionalExpiryMillis(rawExpiresAt) {
  if (rawExpiresAt === undefined || rawExpiresAt === null || rawExpiresAt === "") {
    return null;
  }
  if (typeof rawExpiresAt === "number" && Number.isFinite(rawExpiresAt) && rawExpiresAt > 0) {
    return Math.floor(rawExpiresAt);
  }
  if (typeof rawExpiresAt === "string") {
    const parsed = Date.parse(rawExpiresAt);
    if (!Number.isNaN(parsed) && parsed > 0) {
      return parsed;
    }
  }
  throw new Error("expiresAt must be null, a positive epoch millisecond integer, or an ISO-8601 date string.");
}

export function validateSmartLinkInput(input, { disallowedHost = null, nowMillis = Date.now(), requireFutureExpiry = false } = {}) {
  if (!input || typeof input !== "object") {
    throw new Error("Smart Link payload must be an object.");
  }

  const originalUrl = typeof input.originalUrl === "string" ? input.originalUrl.trim() : "";
  if (!isSafeSmartLinkDestination(originalUrl, disallowedHost)) {
    throw new Error("originalUrl must be a valid public http:// or https:// URL without private/loopback or self-redirect targets.");
  }

  const postTitle = sanitizeText(input.postTitle, 180, "postTitle");

  let thumbnailUrl = null;
  if (input.thumbnailUrl !== undefined && input.thumbnailUrl !== null && String(input.thumbnailUrl).trim() !== "") {
    const candidate = String(input.thumbnailUrl).trim();
    if (!isSafeSmartLinkDestination(candidate, null)) {
      throw new Error("thumbnailUrl must be a valid public http:// or https:// URL.");
    }
    thumbnailUrl = candidate;
  }

  const campaignName = sanitizeText(input.campaignName, 80, "campaignName", { required: false });
  const campaignId = normalizeCampaignId(campaignName, input.campaignId);
  const category = sanitizeText(input.category, 64, "category", { required: false });
  const active = input.active === undefined ? true : Boolean(input.active);
  const expiresAtMillis = parseOptionalExpiryMillis(input.expiresAt);
  if (requireFutureExpiry && expiresAtMillis !== null && expiresAtMillis <= nowMillis) {
    throw new Error("expiresAt must be in the future.");
  }

  return {
    originalUrl,
    destinationUrl: originalUrl,
    postTitle,
    title: postTitle,
    thumbnailUrl,
    campaignName,
    campaignId,
    category,
    active,
    expiresAtMillis
  };
}

export function buildPlayStoreSmartLinkUrl({
  packageName,
  linkId,
  campaignId = null
}) {
  if (!packageName || typeof packageName !== "string") {
    throw new Error("packageName is required.");
  }
  if (!isValidSmartLinkId(linkId)) {
    throw new Error("Valid linkId is required.");
  }
  const referrerParams = new URLSearchParams();
  referrerParams.set("smart_link_id", linkId);
  if (campaignId && CAMPAIGN_ID_PATTERN.test(campaignId)) {
    referrerParams.set("campaign", campaignId);
  }
  const playUrl = new URL("https://play.google.com/store/apps/details");
  playUrl.searchParams.set("id", packageName);
  playUrl.searchParams.set("referrer", referrerParams.toString());
  return playUrl.toString();
}

export function escapeHtml(value) {
  return String(value ?? "")
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;")
    .replace(/'/g, "&#39;");
}

export function renderSmartLinkLandingHtml({
  status,
  linkId = "",
  postTitle = "Atlas Browser Smart Link",
  thumbnailUrl = null,
  category = null,
  originalUrl = null,
  playStoreUrl = null,
  installPath = null,
  appUrl = null
}) {
  const safeTitle = escapeHtml(postTitle);
  const safeCategory = category ? `<span class="badge">${escapeHtml(category)}</span>` : "";
  const safeThumb = thumbnailUrl && isSafeSmartLinkDestination(thumbnailUrl)
    ? `<img class="hero-img" src="${escapeHtml(thumbnailUrl)}" alt="Post preview image" />`
    : "";

  if (status !== "ACTIVE" || !originalUrl || !playStoreUrl) {
    const reasonText = status === "EXPIRED"
      ? "This Smart Link has expired and is no longer active."
      : status === "DISABLED"
        ? "This Smart Link has been paused by the publisher."
        : "This Smart Link could not be found or is invalid.";
    return `<!doctype html>
<html lang="en">
<head>
  <meta charset="utf-8" />
  <meta name="viewport" content="width=device-width,initial-scale=1" />
  <title>Link Unavailable — Atlas Browser</title>
  <style>
    body { font-family: system-ui, -apple-system, sans-serif; margin: 0; background: #0f172a; color: #f8fafc; display: grid; place-items: center; min-height: 100vh; padding: 24px; }
    .card { max-width: 440px; width: 100%; background: #1e293b; border: 1px solid #334155; border-radius: 20px; padding: 28px; box-sizing: border-box; text-align: center; }
    h1 { font-size: 1.25rem; margin: 0 0 10px; }
    p { color: #cbd5e1; font-size: 0.95rem; line-height: 1.5; margin: 0; }
  </style>
</head>
<body>
  <main class="card">
    <h1>Smart Link Unavailable</h1>
    <p>${escapeHtml(reasonText)}</p>
  </main>
</body>
</html>`;
  }

  const safePlayHref = escapeHtml(installPath || playStoreUrl);
  const safeOriginalHref = escapeHtml(originalUrl);
  const safeAppHref = appUrl && isValidExternalHttpUrl(appUrl) ? escapeHtml(appUrl) : "";
  const safeLinkIdAttr = escapeHtml(linkId);

  return `<!doctype html>
<html lang="en">
<head>
  <meta charset="utf-8" />
  <meta name="viewport" content="width=device-width,initial-scale=1" />
  <title>${safeTitle} — Atlas Browser</title>
  <style>
    body { font-family: system-ui, -apple-system, sans-serif; margin: 0; background: #0b1220; color: #f8fafc; display: grid; place-items: center; min-height: 100vh; padding: 20px; }
    .card { max-width: 480px; width: 100%; background: #162033; border: 1px solid #2b3b55; border-radius: 22px; overflow: hidden; box-shadow: 0 20px 50px rgba(0,0,0,0.45); }
    .hero-img { width: 100%; height: 210px; object-fit: cover; display: block; background: #1e293b; }
    .content { padding: 24px; }
    .badge { display: inline-block; padding: 4px 10px; border-radius: 999px; font-size: 0.75rem; font-weight: 600; background: #1d4ed8; color: #dbeafe; margin-bottom: 10px; }
    h1 { font-size: 1.25rem; line-height: 1.35; margin: 0 0 10px; }
    p { font-size: 0.92rem; line-height: 1.5; color: #cbd5e1; margin: 0 0 20px; }
    .btn { display: block; text-align: center; text-decoration: none; border-radius: 14px; padding: 14px 18px; font-weight: 600; font-size: 0.98rem; margin-bottom: 10px; }
    .btn-primary { background: #3b82f6; color: #ffffff; }
    .btn-secondary { background: #23324d; color: #e2e8f0; border: 1px solid #384d70; }
    .meta-link { display: block; text-align: center; margin-top: 12px; color: #93c5fd; font-size: 0.85rem; text-decoration: none; word-break: break-all; }
  </style>
</head>
<body>
  <main class="card" data-link-id="${safeLinkIdAttr}">
    ${safeThumb}
    <div class="content">
      ${safeCategory}
      <h1>${safeTitle}</h1>
      <p>Install Atlas Browser on Google Play to open this article directly inside the browser on first launch.</p>
      <a class="btn btn-primary" href="${safePlayHref}" rel="noopener noreferrer">Install Atlas Browser on Google Play</a>
      ${safeAppHref ? `<a class="btn btn-secondary" href="${safeAppHref}" rel="noopener noreferrer">Open in Atlas Browser</a>` : ""}
      <a class="meta-link" href="${safeOriginalHref}" rel="noopener noreferrer">Continue to source webpage</a>
    </div>
  </main>
</body>
</html>`;
}

export function validateDiscoverPostInput(input) {
  if (!input || typeof input !== "object") {
    throw new Error("Post payload must be an object.");
  }
  const title = sanitizeText(input.title, 180, "title");
  const description = sanitizeText(input.description, 1000, "description");
  const destinationUrl = typeof input.destinationUrl === "string" ? input.destinationUrl.trim() : "";
  if (!isValidExternalHttpUrl(destinationUrl)) {
    throw new Error("destinationUrl must be a valid http:// or https:// URL.");
  }

  let thumbnailUrl = null;
  if (input.thumbnailUrl !== undefined && input.thumbnailUrl !== null && String(input.thumbnailUrl).trim() !== "") {
    const candidate = String(input.thumbnailUrl).trim();
    if (!isValidExternalHttpUrl(candidate)) {
      throw new Error("thumbnailUrl must be a valid http:// or https:// URL.");
    }
    thumbnailUrl = candidate;
  }

  const categoryId = sanitizeText(input.categoryId, 64, "categoryId");
  const categoryLabel = sanitizeText(input.categoryLabel, 64, "categoryLabel", { required: false }) || categoryId;
  const sourceName = sanitizeText(input.sourceName, 80, "sourceName", { required: false }) || new URL(destinationUrl).hostname.replace(/^www\./, "");
  const readTimeLabel = sanitizeText(input.readTimeLabel, 40, "readTimeLabel", { required: false }) || "Web";

  return {
    title,
    description,
    thumbnailUrl,
    destinationUrl,
    categoryId,
    categoryLabel,
    sourceName,
    readTimeLabel,
    published: Boolean(input.published),
    featured: Boolean(input.featured),
    trending: Boolean(input.trending),
    recommendedWebsite: Boolean(input.recommendedWebsite),
    sponsored: Boolean(input.sponsored),
    sortOrder: Number.isInteger(input.sortOrder) ? input.sortOrder : 0
  };
}

export function validateDiscoverCategoryInput(input) {
  if (!input || typeof input !== "object") {
    throw new Error("Category payload must be an object.");
  }
  const label = sanitizeText(input.label, 64, "label");
  const sortOrder = Number.isInteger(input.sortOrder) ? input.sortOrder : 0;
  const active = input.active === undefined ? true : Boolean(input.active);
  return { label, sortOrder, active };
}

export function validateWebsiteShortcutInput(input) {
  if (!input || typeof input !== "object") {
    throw new Error("Shortcut payload must be an object.");
  }
  const name = sanitizeText(input.name, 40, "name");
  const destinationUrl = typeof input.destinationUrl === "string" ? input.destinationUrl.trim() : "";
  if (!isValidExternalHttpUrl(destinationUrl)) {
    throw new Error("destinationUrl must be a valid http:// or https:// URL.");
  }

  let iconUrl = null;
  if (input.iconUrl !== undefined && input.iconUrl !== null && String(input.iconUrl).trim() !== "") {
    const candidate = String(input.iconUrl).trim();
    if (!isValidExternalHttpUrl(candidate)) {
      throw new Error("iconUrl must be a valid http:// or https:// URL.");
    }
    iconUrl = candidate;
  }

  const displayOrder = Number.isInteger(input.displayOrder) ? input.displayOrder : 0;
  const active = input.active === undefined ? true : Boolean(input.active);
  const accentColorHex = Number.isSafeInteger(input.accentColorHex) ? input.accentColorHex : 0xFF2563EB;

  return { name, destinationUrl, iconUrl, displayOrder, active, accentColorHex };
}

export function validateRemoteAppConfigInput(input) {
  if (!input || typeof input !== "object") {
    throw new Error("Config payload must be an object.");
  }
  const forbiddenKeys = ["scriptUrl", "dexUrl", "apkUrl", "executableUrl", "evalCode"];
  for (const key of forbiddenKeys) {
    if (key in input) {
      throw new Error(`Unsupported or unsafe remote config key: ${key}`);
    }
  }
  const maxHomeShortcutsRaw = Number.isInteger(input.maxHomeShortcuts) ? input.maxHomeShortcuts : 8;
  const maxHomeShortcuts = Math.max(1, Math.min(16, maxHomeShortcutsRaw));
  const minSupportedVersionCode = Number.isInteger(input.minSupportedVersionCode) && input.minSupportedVersionCode >= 1
    ? input.minSupportedVersionCode
    : 1;
  const defaultSearchEngine = sanitizeText(input.defaultSearchEngine || "GOOGLE", 24, "defaultSearchEngine");
  const announcementBanner = sanitizeText(input.announcementBanner, 240, "announcementBanner", { required: false });

  const interstitialFrequency = Number.isInteger(input.interstitialFrequency) && input.interstitialFrequency >= 1
    ? input.interstitialFrequency
    : 3;
  const minimumInterstitialInterval = Number.isInteger(input.minimumInterstitialInterval) && input.minimumInterstitialInterval >= 0
    ? input.minimumInterstitialInterval
    : 60;

  return {
    discoverEnabled: input.discoverEnabled === undefined ? true : Boolean(input.discoverEnabled),
    shortcutsSyncEnabled: input.shortcutsSyncEnabled === undefined ? true : Boolean(input.shortcutsSyncEnabled),
    managedShortcutsOnly: Boolean(input.managedShortcutsOnly),
    featuredSectionEnabled: input.featuredSectionEnabled === undefined ? true : Boolean(input.featuredSectionEnabled),
    homeDiscoverPreviewEnabled: input.homeDiscoverPreviewEnabled === undefined ? true : Boolean(input.homeDiscoverPreviewEnabled),
    maxHomeShortcuts,
    defaultSearchEngine,
    maintenanceMode: Boolean(input.maintenanceMode),
    minSupportedVersionCode,
    announcementBanner,
    adsEnabled: input.adsEnabled === undefined ? true : Boolean(input.adsEnabled),
    bannerEnabled: input.bannerEnabled === undefined ? true : Boolean(input.bannerEnabled),
    interstitialEnabled: input.interstitialEnabled === undefined ? true : Boolean(input.interstitialEnabled),
    rewardedEnabled: input.rewardedEnabled === undefined ? true : Boolean(input.rewardedEnabled),
    homeBannerEnabled: input.homeBannerEnabled === undefined ? true : Boolean(input.homeBannerEnabled),
    discoverBannerEnabled: input.discoverBannerEnabled === undefined ? true : Boolean(input.discoverBannerEnabled),
    interstitialFrequency,
    minimumInterstitialInterval
  };
}

// --- Phase 7: Push Notification & Campaign Validation Helpers ---

export const NOTIFICATION_TYPES = Object.freeze([
  "general_announcement",
  "new_discover_post",
  "featured_content",
  "new_browser_feature",
  "important_service",
  "smart_link_campaign"
]);

export const NOTIFICATION_TOPICS = Object.freeze([
  "general",
  "discover",
  "announcements",
  "promotions"
]);

export const NOTIFICATION_CHANNEL_BY_TYPE = Object.freeze({
  general_announcement: "atlas_general",
  new_discover_post: "atlas_discover",
  featured_content: "atlas_discover",
  new_browser_feature: "atlas_general",
  important_service: "atlas_announcements",
  smart_link_campaign: "atlas_promotions"
});

export const DEFAULT_TOPIC_BY_TYPE = Object.freeze({
  general_announcement: "general",
  new_discover_post: "discover",
  featured_content: "discover",
  new_browser_feature: "general",
  important_service: "announcements",
  smart_link_campaign: "promotions"
});

export const HONEST_DELIVERY_DISCLAIMER =
  "FCM topic dispatch confirms acceptance by Firebase Cloud Messaging only; FCM does not return per-device delivery receipts for topic broadcasts. Confirmed counts reflect deduplicated client notification open events only.";

export function canEditOrCancelScheduledNotification(status) {
  return status === "DRAFT" || status === "SCHEDULED";
}

export function validateNotificationInput(
  input,
  {
    disallowedHost = null,
    nowMillis = Date.now(),
    requireFutureSchedule = false
  } = {}
) {
  if (!input || typeof input !== "object") {
    throw new Error("Notification payload must be an object.");
  }

  const title = sanitizeText(input.title, 120, "title");
  const message = sanitizeText(input.message, 500, "message");
  const rawType = sanitizeText(input.notificationType || input.type || "general_announcement", 40, "notificationType");
  const notificationType = rawType.toLowerCase();
  if (!NOTIFICATION_TYPES.includes(notificationType)) {
    throw new Error(`Unsupported notificationType: ${notificationType}`);
  }

  const rawTopic = sanitizeText(
    input.targetTopic || input.topic || DEFAULT_TOPIC_BY_TYPE[notificationType],
    32,
    "targetTopic"
  ).toLowerCase();
  if (!NOTIFICATION_TOPICS.includes(rawTopic)) {
    throw new Error(`Unsupported targetTopic: ${rawTopic}`);
  }

  let imageUrl = null;
  if (input.imageUrl !== undefined && input.imageUrl !== null && String(input.imageUrl).trim() !== "") {
    const candidate = String(input.imageUrl).trim();
    if (!isSafeSmartLinkDestination(candidate, null)) {
      throw new Error("imageUrl must be a valid public http:// or https:// URL.");
    }
    imageUrl = candidate;
  }

  let destinationUrl = null;
  if (input.destinationUrl !== undefined && input.destinationUrl !== null && String(input.destinationUrl).trim() !== "") {
    const candidate = String(input.destinationUrl).trim();
    if (!isSafeSmartLinkDestination(candidate, disallowedHost)) {
      throw new Error("destinationUrl must be a valid public http:// or https:// URL.");
    }
    destinationUrl = candidate;
  }

  let smartLinkId = null;
  if (input.smartLinkId !== undefined && input.smartLinkId !== null && String(input.smartLinkId).trim() !== "") {
    const candidate = String(input.smartLinkId).trim();
    if (!isValidSmartLinkId(candidate)) {
      throw new Error("smartLinkId must be a valid Smart Link ID.");
    }
    smartLinkId = candidate;
  }

  if (notificationType === "smart_link_campaign" && !smartLinkId && !destinationUrl) {
    throw new Error("smart_link_campaign notifications require a valid smartLinkId or destinationUrl.");
  }

  const campaignName = sanitizeText(input.campaignName, 80, "campaignName", { required: false }) || title;
  const campaignDescription = sanitizeText(input.campaignDescription, 400, "campaignDescription", { required: false });
  const campaignId = normalizeCampaignId(campaignName, input.campaignId);
  const active = input.active === undefined ? true : Boolean(input.active);
  const scheduledAtMillis = parseOptionalExpiryMillis(input.scheduledAt);
  if (requireFutureSchedule && scheduledAtMillis !== null && scheduledAtMillis <= nowMillis) {
    throw new Error("scheduledAt must be in the future.");
  }

  return {
    title,
    message,
    imageUrl,
    notificationType,
    targetTopic: rawTopic,
    channelId: NOTIFICATION_CHANNEL_BY_TYPE[notificationType] || "atlas_general",
    destinationUrl,
    smartLinkId,
    campaignName,
    campaignDescription,
    campaignId,
    active,
    scheduledAtMillis
  };
}

export function buildFcmTopicMessage({
  notificationId,
  campaignId,
  payload,
  nowMillis = Date.now()
}) {
  if (!notificationId || typeof notificationId !== "string") {
    throw new Error("notificationId is required.");
  }
  if (!payload || !NOTIFICATION_TOPICS.includes(payload.targetTopic)) {
    throw new Error("Valid notification payload and targetTopic are required.");
  }

  const data = {
    notificationId: String(notificationId),
    campaignId: String(campaignId || payload.campaignId || "organic"),
    notificationType: String(payload.notificationType),
    targetTopic: String(payload.targetTopic),
    title: String(payload.title),
    message: String(payload.message),
    active: String(Boolean(payload.active)),
    createdAtMillis: String(nowMillis)
  };
  if (payload.imageUrl) data.imageUrl = String(payload.imageUrl);
  if (payload.destinationUrl) data.destinationUrl = String(payload.destinationUrl);
  if (payload.smartLinkId) data.smartLinkId = String(payload.smartLinkId);
  if (payload.scheduledAtMillis) data.scheduledAtMillis = String(payload.scheduledAtMillis);

  const notification = {
    title: payload.title,
    body: payload.message
  };
  if (payload.imageUrl) {
    notification.imageUrl = payload.imageUrl;
  }

  return {
    topic: payload.targetTopic,
    notification,
    android: {
      priority: payload.notificationType === "important_service" ? "high" : "normal",
      notification: {
        channelId: payload.channelId || "atlas_general"
      }
    },
    data
  };
}

