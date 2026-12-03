# Atlas Browser — Smart Link & Deferred Deep Linking Setup Guide (Phase 6)

This document explains how to connect your custom HTTPS domain, Digital Asset Links (`assetlinks.json`), Firebase Hosting + Cloud Functions, and Google Play Install Referrer flow.

---

## 1. Domain & App Links Configuration (When Your Domain Is Ready)

1. **Choose your Smart Link domain** (for example `links.yourdomain.com`, or your Firebase Hosting domain `<your-project-id>.web.app` until a custom domain is attached).
2. **Configure the Android build:**
   - Default `SMART_LINK_DOMAIN` is `sonarix.online` in `app/build.gradle.kts` and `.env.example` (override via `-PSMART_LINK_DOMAIN=yourdomain.com` if needed).
   - Never include `https://` or trailing slashes in `SMART_LINK_DOMAIN`.
   - `AndroidManifest.xml` uses `${SMART_LINK_DOMAIN}` with `android:autoVerify="true"` and `android:pathPrefix="/s/"`.
   - Notice: At runtime, `SmartLinkParser` automatically recognizes `BuildConfig.SMART_LINK_DOMAIN` (when configured) **and** `<projectId>.web.app` / `<projectId>.firebaseapp.com` (read dynamically from your `google-services.json` `FirebaseApp` options).

---

## 2. Publishing `/.well-known/assetlinks.json`

Use the template at `hosting-template/.well-known/assetlinks.json`:

1. **Obtain your SHA-256 certificate fingerprint(s):**
   - **Production / Google Play App Signing:** Google Play Console -> *Setup* -> *App integrity* -> *App signing* -> copy the **SHA-256 certificate fingerprint**.
   - **Local / Release keystore testing:**
     ```bash
     keytool -list -v -keystore /path/to/release-keystore.jks -alias upload
     ```
2. Replace `REPLACE_WITH_PLAY_APP_SIGNING_OR_RELEASE_SHA256_FINGERPRINT` in `hosting-template/.well-known/assetlinks.json` with your real colon-separated uppercase SHA-256 fingerprint(s).
3. Keep `"package_name": "com.farhadvarietiesstore.browser"` (matches `app/build.gradle.kts` `applicationId`).
4. Ensure `https://<SMART_LINK_DOMAIN>/.well-known/assetlinks.json`:
   - Serves over HTTPS with HTTP `200 OK` (**no** 301/302 redirects).
   - Serves `Content-Type: application/json`.
5. Verify device App Links status via ADB:
   ```bash
   adb shell pm get-app-links com.farhadvarietiesstore.browser
   ```

---

## 3. Hosting & Cloud Functions Deployment

1. Copy/merge `hosting-template/firebase.json` into your Firebase Hosting root so:
   - `/.well-known/assetlinks.json` serves directly as `application/json`.
   - `/s/**` rewrites directly to the `smartLinkRedirect` Cloud Function (`firebase-backend/functions/src/index.ts`).
2. Configure environment variables for Cloud Functions (`firebase functions:secrets:set` or `.env` in `firebase-backend/functions/`):
   - `SMART_LINK_BASE_URL=https://<SMART_LINK_DOMAIN>`
   - `ANDROID_PACKAGE_NAME=com.farhadvarietiesstore.browser`
3. Deploy:
   ```bash
   cd firebase-backend/functions && npm install && npm run build
   firebase deploy --only functions,hosting,firestore:rules,firestore:indexes
   ```

---

## 4. How Deferred Deep Linking Works (Uninstalled User Flow)

1. User clicks `https://<SMART_LINK_DOMAIN>/s/<linkId>` on a device without Atlas Browser installed.
2. Firebase Hosting routes `/s/<linkId>` to `smartLinkRedirect`:
   - Records a deduplicated click in `smart_link_stats/{linkId}` and `campaign_analytics/{campaignId}`.
   - Renders a mobile landing page with the post title, optional category/thumbnail, **"Install Atlas Browser on Google Play"** CTA (`/s/<linkId>/install`), and a direct link to the source website.
3. Clicking **Install Atlas Browser on Google Play** calls `/s/<linkId>/install`, increments deduplicated `playStoreRedirects`, and 302-redirects to:
   `https://play.google.com/store/apps/details?id=com.farhadvarietiesstore.browser&referrer=smart_link_id%3D<linkId>...`
4. User installs Atlas Browser from Google Play and opens the app for the first time.
5. `BrowserViewModel` invokes `InstallReferrerClientManager` (`com.android.installreferrer:installreferrer:2.2`), parses `smart_link_id` (enforcing expiration and format validation), marks the referrer check completed in DataStore to prevent duplicate opens, calls Cloud Function `resolveSmartLink` (`source = "install_referrer"`), increments deduplicated `deferredResolutions`, and opens `originalUrl` inside the browser WebView.
6. **Important:** Real end-to-end deferred attribution can only be verified through a Google Play Store install (Internal App Sharing or Internal Testing track) with an active `referrer=` query parameter.
