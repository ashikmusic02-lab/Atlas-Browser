# Atlas Browser — Privacy & Data Safety Checklist

## Data Collection & Privacy Disclosures for Google Play

1. **Browsing History & Data**: Local history and bookmarks are stored securely on-device in Room Database and are never collected or transmitted to external servers. Incognito mode leaves zero local history or cache traces.
2. **Authentication & Sync**: Google Sign-In and cloud sync are user-initiated and scoped strictly to the owning user profile (`users/{uid}`).
3. **Analytics & Advertising**: Firebase Analytics and Google AdMob collect standard diagnostic and ad telemetry data in compliance with Google Play Developer Policies and UMP consent standards.
4. **Permissions**:
   - `INTERNET` & `ACCESS_NETWORK_STATE`: Normal permissions for web browsing and backend connectivity.
   - `POST_NOTIFICATIONS`: Runtime permission (Android 13+) for optional push notification alerts.
   - `CAMERA` / `RECORD_AUDIO`: Optional runtime permissions requested only when web pages invoke media capture inputs.
