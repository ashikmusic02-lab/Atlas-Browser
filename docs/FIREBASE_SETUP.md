# Atlas Browser — Firebase Setup Guide

Atlas Browser connects to a shared Firebase project for Google Authentication, Firestore content synchronization, Cloud Functions, and FCM push notifications.

## Steps to Configure Firebase

1. **Create a Firebase Project**: Go to the [Firebase Console](https://console.firebase.google.com/) and create a new project.
2. **Enable Services**:
   - **Authentication**: Enable Google Sign-In.
   - **Firestore Database**: Provision Firestore in your preferred cloud region.
   - **Cloud Functions**: Deploy the functions in `/firebase-backend/functions`.
   - **Cloud Messaging (FCM)**: Enable FCM for push notifications.
3. **Download Configuration**:
   - Download `google-services.json` from your Firebase project settings and place it in the `/app/` directory (`/app/google-services.json`).
4. **Deploy Security Rules**:
   - Deploy `firestore.rules` and indexes using the Firebase CLI:
     ```bash
     firebase deploy --only firestore:rules,firestore:indexes
     ```
