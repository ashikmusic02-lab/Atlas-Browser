# Atlas Browser — Final Build Guide

This guide details how to build Atlas Browser for local development, testing, and production distribution.

## Build Requirements
- **JDK**: 17
- **Android Gradle Plugin**: 9.1.1
- **Kotlin**: 2.4.21
- **Compile SDK**: 36
- **Target SDK**: 36
- **Min SDK**: 24

## Executing Builds via Gradle CLI
> **Important**: Always use `gradle` (never `gradlew`) in this environment.

1. **Clean & Run Unit Tests**:
   ```bash
   gradle :app:testDebugUnitTest
   ```
2. **Build Debug APK**:
   ```bash
   gradle :app:assembleDebug
   ```
   *Output path*: `app/build/outputs/apk/debug/app-debug.apk` (`browser-debug.apk`)
3. **Build Release Bundle (AAB)**:
   ```bash
   gradle :app:bundleRelease
   ```
   *Output path*: `app/build/outputs/bundle/release/app-release.aab` (`browser-release.aab`)
