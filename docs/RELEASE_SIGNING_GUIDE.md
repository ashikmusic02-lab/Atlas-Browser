# Atlas Browser — Release Signing & Keystore Guide

Production releases on Google Play require cryptographically signing your App Bundle (AAB) with your release keystore.

## 1. Generating a Release Keystore
Run the Java `keytool` utility to generate a secure production keystore:
```bash
keytool -genkey -v -keystore my-upload-key.jks -keyalg RSA -keysize 2048 -validity 10000 -alias upload
```
> **CRITICAL BACKUP WARNING**: Back up `my-upload-key.jks` and record your keystore password and key password securely. If you lose this keystore, you will **never** be able to publish app updates to Google Play for this package ID.

## 2. Configuring GitHub Actions Secrets
To enable automated release signing in GitHub Actions, add the following repository secrets under **Settings > Secrets and variables > Actions**:
- `ANDROID_KEYSTORE_BASE64`: Base64-encoded string of your `my-upload-key.jks` (`base64 -w 0 my-upload-key.jks`)
- `ANDROID_KEYSTORE_PASSWORD`: Password for the keystore
- `ANDROID_KEY_ALIAS`: Key alias (e.g. `upload`)
- `ANDROID_KEY_PASSWORD`: Password for the key
