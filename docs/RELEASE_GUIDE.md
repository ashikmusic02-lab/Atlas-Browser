# Atlas Browser — Google Play Store Release Guide

## Pre-Release Checklist

1. **Package ID & Metadata**: Verify `applicationId` (`com.farhadvarietiesstore.browser`) and app name in `strings.xml`.
2. **Signing Keystore**: Ensure release signing configuration is set up securely via environment variables (`KEYSTORE_PATH`, `STORE_PASSWORD`, `KEY_PASSWORD`).
3. **ProGuard / R8**: Verify that production release builds compile with R8 minification and ProGuard keep rules (`proguard-rules.pro`).
4. **AdMob & Firebase**: Replace test credentials with live production keys and `google-services.json`.
5. **Generate AAB**:
   ```bash
   gradle :app:bundleRelease
   ```
