# Atlas Browser — Android Open Web Browser

Atlas Browser is a modern, privacy-focused, feature-rich Android web browser built with Kotlin, Jetpack Compose, and Material Design 3. It supports multi-tab browsing, secure Incognito sessions, Smart Omnibox URL/search classification, Quick Access shortcuts, a curated Discover feed, Smart Links & deferred deep linking, FCM push notifications, AdMob monetization, and UMP consent management, connected to a shared Firebase backend and a separate Admin Web Panel.

---

## Key Features

1. **Smart Omnibox & Secure WebView Engine**: Multi-tab browsing, state restoration, back/forward history, downloads handling, and HTTPS enforcement.
2. **Incognito & Privacy**: Zero-trace incognito tabs, cookie isolation, Do Not Track support, and disabled analytics during incognito browsing.
3. **Discover Editorial Feed**: Curated articles, categories, trending topics, and recommendation feeds synchronized via Firebase Firestore.
4. **Smart Links & Deferred Deep Linking**: Cryptographically secure short links (`/s/{linkId}`) with App Links verification and Play Install Referrer resolution.
5. **Push Notifications (FCM)**: Opt-in audience topics (`general`, `discover`, `announcements`, `promotions`), Android 13+ permission handling, and tap-to-navigate telemetry.
6. **AdMob Monetization & UMP**: Adaptive banner ads, interstitial frequency capping, rewarded ads, and Google UMP consent compliance.
7. **Separate Admin Web Panel Integration**: Synchronizes Discover posts, shortcuts, categories, app config flags, and campaign telemetry through Firestore and Cloud Functions.

---

## Documentation Index

- [Build Guide](BUILD_GUIDE.md)
- [Feature Status](FEATURE_STATUS.md)
- [Firebase Setup](FIREBASE_SETUP.md)
- [Smart Link Setup](SMART_LINK_SETUP.md)
- [Push Notification Setup](NOTIFICATION_SETUP.md)
- [AdMob Setup](ADMOB_SETUP.md)
- [Release Guide](RELEASE_GUIDE.md)
- [Admin Backend Contract](ADMIN_BACKEND_CONTRACT.md)
