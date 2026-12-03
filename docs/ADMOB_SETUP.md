# Atlas Browser — AdMob Monetization & UMP Setup Guide

Atlas Browser integrates Google Mobile Ads SDK v23.6.0 and Google UMP consent SDK for regional privacy compliance.

## Setup & Production Configuration

1. **AdMob Application ID**: Configure your production AdMob App ID in `AndroidManifest.xml` under `com.google.android.gms.ads.APPLICATION_ID`.
2. **Ad Unit IDs**: Update banner, interstitial, and rewarded ad unit IDs in production configuration or Firestore `app_config/public`.
3. **UMP Consent**: Google UMP consent request runs on app startup to comply with EEA and regional advertising policies.
