# Atlas Browser — Build & Development Guide

## Prerequisites

- **Android Studio** (Koala or newer recommended)
- **JDK 17** or higher
- **Android SDK** (Compile SDK 36, Min SDK 24)
- **Gradle** (via Gradle CLI or Android Studio)

> **Important**: Always use `gradle` (never `gradlew`) when executing commands in this build environment.

---

## Building and Testing

### 1. Build Debug APK
```bash
gradle :app:assembleDebug
```

### 2. Run JVM Unit Tests
```bash
gradle :app:testDebugUnitTest
```

### 3. Run Backend Validation Tests (Node)
```bash
node --test firebase-backend/test/validation.test.mjs
```

### 4. Build Release Bundle (AAB)
```bash
gradle :app:bundleRelease
```
*(Requires `KEYSTORE_PATH`, `STORE_PASSWORD`, and `KEY_PASSWORD` environment variables or signing configuration).*
