# Add Firebase Push Notifications to WallApp

Integrate Firebase Cloud Messaging (FCM) into the existing Android architecture to allow server-to-client push notifications, including proper notification permission handling for Android 13+.

## User Review Required
> [!IMPORTANT]
> **Permission Request Strategy:** Android 13+ requires explicit user consent (`POST_NOTIFICATIONS`) to show notifications.
> The proposed plan requests this permission gracefully when the user first launches the app. Please let me know if you prefer a different trigger (e.g., only requesting it in a Settings menu).

## Proposed Changes

### Configuration
#### [MODIFY] [AndroidManifest.xml](file:///Users/shubhamy/Developer/hobby_projects/WallApp/app/src/main/AndroidManifest.xml)
- Add `<uses-permission android:name="android.permission.POST_NOTIFICATIONS" />`.
- Register the `FirebaseMessagingService` with the `com.google.firebase.MESSAGING_EVENT` intent filter.
- Optional: Add default notification icon and color metadata.

---

### UI & Logic Updates
#### [MODIFY] [MainActivity.kt](file:///Users/shubhamy/Developer/hobby_projects/WallApp/app/src/main/java/com/sky/wallapp/MainActivity.kt)
- Add the `ActivityResultContracts.RequestPermission()` to handle the `POST_NOTIFICATIONS` prompt for Android 13+ (API 33+).
- Check and request permission during `onCreate()`.
- Add code to log the initial FCM token (useful for debugging test messages).

#### [NEW] [WallAppMessagingService.kt](file:///Users/shubhamy/Developer/hobby_projects/WallApp/app/src/main/java/com/sky/wallapp/service/WallAppMessagingService.kt)
- Extend `FirebaseMessagingService`.
- Override `onNewToken()` to handle token refreshes.
- Override `onMessageReceived()` to intercept incoming data payloads and display customized local notifications when the app is in the foreground.
- Implement a helper method to create the required Android 8.0 (API 26+) Notification Channel (`WallApp Channel`).

#### [MODIFY] [WallAppApplication.kt](file:///Users/shubhamy/Developer/hobby_projects/WallApp/app/src/main/java/com/sky/wallapp/WallAppApplication.kt)
- Create the default Notification Channel during the `Application.onCreate()` phase to ensure it's registered before any notifications arrive in the background.

## Verification Plan

### Manual Verification
1. Run `./gradlew assembleDebug` and install the app.
2. Launch the app and observe the "Allow Notifications" system prompt (if on Android 13+).
3. Accept the permission.
4. Open the Firebase Console -> Engage -> Messaging.
5. Send a test push notification.
6. Verify the notification appears when the app is in the background.
7. Verify the notification appears when the app is actively running (foreground).