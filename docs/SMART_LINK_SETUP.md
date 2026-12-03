# Atlas Browser — Smart Link & App Links Setup Guide

Atlas Browser supports secure Smart Links (`/s/{linkId}`) with App Links auto-verification and deferred deep linking via Play Install Referrer.

## Configuration Steps

1. **Configure Hosting Domain**: Update your custom Smart Link domain in Firebase Hosting or manifest placeholders (`SMART_LINK_DOMAIN`).
2. **Asset Links JSON**: Publish `.well-known/assetlinks.json` on your web domain with your app's package name (`com.farhadvarietiesstore.browser`) and SHA-256 certificate fingerprint.
3. **Admin Generation**: Admins create Smart Links via the separate Admin Panel (`createSmartLink` Cloud Function), which generates cryptographically secure 12-char URL-safe identifiers.
