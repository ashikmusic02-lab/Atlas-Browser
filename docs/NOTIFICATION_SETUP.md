# Atlas Browser — Push Notification & Campaign Setup Guide

Push notifications are powered by Firebase Cloud Messaging (FCM) and managed by authorized operators through the separate Admin Web Panel.

## Setup & Operation

1. **FCM Topics**: Users subscribe to opt-in audience topics (`general`, `discover`, `announcements`, `promotions`).
2. **Android Permissions**: Android 13+ runtime permission (`POST_NOTIFICATIONS`) is requested via settings and UI affordances.
3. **Notification Channels**: Four distinct channels (`atlas_general`, `atlas_discover`, `atlas_announcements`, `atlas_promotions`) handle categorized alerts.
4. **Token Security**: Raw FCM device tokens are never stored in Firestore; server-side `fcm_device_tokens/{tokenHash}` stores SHA-256 token hashes.
