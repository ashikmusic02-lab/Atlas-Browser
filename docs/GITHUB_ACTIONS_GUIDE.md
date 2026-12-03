# Atlas Browser — GitHub Actions CI/CD Guide

The GitHub Actions workflow (`.github/workflows/android-ci.yml`) automates building, testing, and packaging Atlas Browser.

## Workflow Triggers
- **Push / Pull Request**: Automatically runs unit tests and builds the debug APK on `main` or `master` branches.
- **Workflow Dispatch**: Can be triggered manually from the GitHub Actions tab with an optional `build_release` toggle.

## Generated Artifacts
- `browser-debug`: Debug APK for testing.
- `browser-release-apk`: Signed release APK (when release signing secrets are present).
- `browser-release-aab`: Google Play App Bundle for Google Play Console submission.
