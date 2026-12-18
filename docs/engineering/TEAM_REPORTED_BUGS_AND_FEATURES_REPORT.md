# DECKKNOB — Team Reported Bugs & Feature Enhancements Verification Report

**Project:** DECKKNOB  
**Package:** `com.deckknob.app`  
**Firebase Project:** `deckknob-684f7`  
**Report Date:** November 7, 2026  
**Build Target:** Release APK (`app-release.apk`) verified with APK Signature Scheme v2  
**Test Suite Status:** 9 Test Suites, 67 Passing Unit Tests (0 Failures, 0 Errors)

---

## Executive Summary

This report documents the exhaustive investigation, reproduction, root-cause analysis, production-grade implementation, and empirical verification of all issues and feature enhancements reported by the DECKKNOB team from user and internal feedback:

1. **BUG 01:** Profile Picture Cropping Problem (*"Profile pic crop problem hai."*)
2. **BUG 02:** Notification Delivery & Schema Reliability (*"Notification."*)
3. **BUG 03:** Post & Reel Comments Interactivity (*"Comment ka problem hai."*)
4. **BUG 04:** Save / Bookmark Vault Blank Screen (*"Save ka option use krte krte blank ho ja raha hai kabhi kabhi."*)
5. **FEATURE 01:** Soundtrack Audio Stream Preview Before Selection (*"Sound track add krne ka jo option aa rha hai na ye insta pe jese play krna ho before adding."*)
6. **FEATURE 02:** Selected Photo Visual Thumbnail Preview (*"Aur if possible jo photo bande ne add kri h uska chota sa preview aajae."*)

All fixes have been integrated with strict adherence to DECKKNOB's architectural patterns, Jetpack Compose best practices, edge-to-edge styling, and backward compatibility with the existing Firebase backend.

---

## Detailed Item Analyses & Implementations

### BUG 01: Profile Picture Cropping Problem
- **Reported Symptom:** *"Profile pic crop problem hai."* When users select a profile photo from their gallery, faces or heads were unintentionally chopped off or off-center when rendered inside circular avatars across the app.
- **Root Cause Analysis:** In `ProfileScreen.kt` (`EditProfileDialog`), selecting an image via `ActivityResultContracts.GetContent()` immediately assigned the raw picked Uri (`viewModel.editAvatarUri = uri`) and displayed it via `AsyncImage` with `ContentScale.Crop` inside a circular frame. Modern smartphone camera sensors produce high-resolution photos in 4:3 or 16:9 vertical aspect ratios. Direct circular cropping centered on the full image frame consistently clipped hair, foreheads, or side profiles, and users had zero ability to reposition, pan, or scale their image prior to saving.
- **Implementation:**
  - Implemented an interactive native Compose modal: `AvatarCropDialog`.
  - Added gesture detection (`detectTransformGestures`) allowing users to pinch-to-zoom (1.0x to 4.0x) and pan (X/Y) with smooth bounded constraints.
  - Added a dedicated precision Zoom Slider with real-time numeric magnification readout (`1.0x` to `4.0x`).
  - Added `cropAndSaveAvatar()`: decodes the source stream safely without OOM, computes the exact 1:1 square crop matching user pan/zoom coordinates, compresses to JPEG (92% quality) in app cache storage, and emits a clean square `Uri` ready for upload.
  - Added `RESET` and `CONFIRM CROP` controls.

---

### BUG 02: Notification Reliability & Schema Normalization
- **Reported Symptom:** *"Notification."* Push notifications were not reaching devices reliably, notification channel routing was inconsistent, and notification list items lacked deep link navigation.
- **Root Cause Analysis:**
  1. `DeckKnobMessagingService.kt` implemented `onNewToken(token)`, but only logged the token without writing it to Firestore (`users/{uid}.fcmToken` and `users/{uid}.fcm_token`). As a consequence, FCM tokens were never synced with the user's active session, preventing targeted push messaging.
  2. In `NotificationDto.kt`, field names were mismatched with the existing web frontend schema: web uses `type`, `createdAt`, `fromUsername`, and `referenceId`, while Android mapped `notification_type`, `created_at`, and `senderUsername`. This caused incoming Firestore notifications to populate with default fallback values (type defaulting to `"alert"`).
  3. `NotificationHubSheet.kt` items were non-clickable text containers without event or profile navigation.
- **Implementation:**
  - Normalized `NotificationDto.kt` with `@IgnoreExtraProperties` and dual property mappings (`type` / `notification_type`, `createdAt` / `created_at`, `fromUsername` / `senderUsername`, `fromAvatar`, `fromUid`, `referenceId`).
  - Added automatic FCM token synchronization in `MainActivity.onCreate()` using `FirebaseMessaging.getInstance().token` and in `DeckKnobMessagingService.onNewToken()`, writing `fcmToken`, `fcm_token`, and `updatedAt` to `users/{uid}` in Cloud Firestore.
  - Updated `showNotification()` in `DeckKnobMessagingService.kt` to extract deep linking parameters (`screen`, `targetId`, `eventId`, `senderId`) and forward them into `MainActivity` intent extras.
  - Made items in `NotificationHubSheet.kt` interactive with `onNotificationClick` callback support and icon mappings for `like`, `fire`, `follow`, `event`, and `comment`.

---

### BUG 03: Post & Reel Comments Interactivity
- **Reported Symptom:** *"Comment ka problem hai."* Users could not open or add comments to feed posts.
- **Root Cause Analysis:**
  1. In `FeedScreen.kt` (`PostCard`), the comment indicator icon and counter were rendered inside a non-clickable `Row` without `Modifier.clickable` or an `onClick` callback.
  2. `PostRepository.kt` lacked implementation for `getComments(postId)` and `addComment(postId, text)` entirely, although the web frontend wrote post comments to `/posts/{postId}/comments`.
- **Implementation:**
  - Added `getComments(postId: String)` and `addComment(postId: String, text: String)` in `PostRepository.kt`, querying the subcollection `posts/{postId}/comments` ordered by `createdAt` ascending and updating `comments_count` atomically via `FieldValue.increment(1)`.
  - Added comments state and orchestration in `FeedViewModel.kt` (`activeCommentPostId`, `comments`, `isLoadingComments`, `isSubmittingComment`, `openComments()`, `closeComments()`, `addComment()`).
  - Implemented `PostCommentsSheet` in `FeedScreen.kt` featuring real-time comments display, commenter avatars, usernames, loading spinner, empty placeholder, and an input bar with submission debounce.
  - Made the comment icon and count on all `PostCard` instances clickable to trigger `openComments(post.id)`.

---

### BUG 04: Save / Bookmark Vault Blank Screen
- **Reported Symptom:** *"Save ka option use krte krte blank ho ja raha hai kabhi kabhi."* Tapping the Saved tab on profile showed an empty/blank placeholder state even after users saved items.
- **Root Cause Analysis:**
  1. Tab 2 in `ProfileScreen.kt` was hardcoded to a static `EmptyTabState`:
     ```kotlin
     2 -> {
         EmptyTabState(
             icon = Icons.Default.BookmarkBorder,
             title = "SAVED VAULT",
             subtitle = "Only you can see what you've saved for later."
         )
     }
     ```
     No query was executed against the `savedPosts` collection when users opened the tab!
  2. Feed posts in `PostCard` lacked a Bookmark button and bookmark state reflection in `getFeedPosts()`.
- **Implementation:**
  - Added `bookmarkPost(postId: String, isBookmarked: Boolean)` in `PostRepository.kt`, persisting documents to `savedPosts/{postId}_{userId}` with `userId`, `postId`, and `createdAt` matching web conventions.
  - Injected `isBookmarked` status into `getFeedPosts()` by checking `savedPosts/{postId}_{userId}` existence.
  - Added a Bookmark action button to `PostCard` in `FeedScreen.kt` with immediate optimistic UI updates and server synchronization.
  - Implemented `loadSavedVault()` in `ProfileViewModel.kt`, fetching all saved records for the authenticated user and retrieving the matching post and reel documents.
  - Replaced the static placeholder in `ProfileScreen.kt` Tab 2 with a dynamic 3-column media grid for saved posts and klyps, video play indicators, loading indicators, and clean empty state handling.

---

### FEATURE 01: Soundtrack Audio Stream Preview Before Selection
- **Reported Requirement:** *"Sound track add krne ka jo option aa rha hai na ye insta pe jese play krna ho before adding."* Enable users to preview and play electronic soundtracks before attaching them to a post or reel, exactly like Instagram and TikTok music pickers.
- **Implementation:**
  - Integrated native Android `android.media.MediaPlayer` streaming playback into `MusicPickerSheet.kt`.
  - Added an interactive circular Play/Pause button on every soundtrack row in the catalog.
  - Added asynchronous buffering indicator (`CircularProgressIndicator`) while the audio stream loads.
  - Tapping Play streams the audio URL; tapping Pause halts playback.
  - Tapping another track immediately stops the active preview and starts streaming the newly selected track.
  - Added `stopAndSelect(track)` on the "USE" button: halts audio preview, releases the media player, attaches the `MusicDto`, and dismisses the sheet.
  - Added lifecycle cleanup: `DisposableEffect(Unit)` ensures `mediaPlayer?.release()` is called when the bottom sheet is dismissed, preventing audio leaks.

---

### FEATURE 02: Selected Photo Visual Thumbnail Preview
- **Reported Requirement:** *"Aur if possible jo photo bande ne add kri h uska chota sa preview aajae."* Show an immediate visual image preview when a photo is selected before creating a post.
- **Implementation:**
  - Updated `CreatePostDialog` in `FeedScreen.kt`: replaced the generic button text `"✓ PHOTO SELECTED"` with a photo thumbnail card (`Box` with 140dp height and rounded corners).
  - Renders the selected image via `AsyncImage` with `ContentScale.Crop`.
  - Added top and bottom subtle dark gradient overlays for visual contrast.
  - Added a circular close ("X") badge at top-right to remove the attached image with one tap.
  - Added a "CHANGE PHOTO" action badge at the bottom-left to quickly select a different image.
  - Preserved image state across soundtrack picker transitions.

---

## Verification & Test Results

### 1. Automated Unit Testing
A dedicated unit test suite, `TeamReportedBugsAndFeaturesTest.kt`, was implemented and executed alongside existing test suites:

```
> Task :app:testDebugUnitTest

Suite                                            Tests Failures Errors Time 
-----                                            ----- -------- ------ ---- 
com.deckknob.app.AuthValidationTest              7     0        0      0.02 
com.deckknob.app.ChatAndMessagingTest            7     0        0      0.051
com.deckknob.app.DeckKnobLoggerTest              8     0        0      0.01 
com.deckknob.app.EventDetailsRegressionTest      6     0        0      0.006
com.deckknob.app.ModelCompatibilityTest          16    0        0      0.011
com.deckknob.app.NavigationDestinationTest       3     0        0      0.009
com.deckknob.app.NetworkAndMessagingTest         2     0        0      0.0  
com.deckknob.app.TeamReportedBugsAndFeaturesTest 10    0        0      0.003
com.deckknob.app.UiAccessibilityRegressionTest   8     0        0      0.029

BUILD SUCCESSFUL: 9 Test Suites, 67 Tests, 0 Failures, 0 Errors
```

### 2. Production Release Build Verification
- **Gradle Task:** `assembleRelease`
- **Output Artifact:** `android/app/build/outputs/apk/release/app-release.apk`
- **File Size:** 22,670,276 bytes (~21.6 MB)
- **SHA-256 Digest:** `15D68E066A14195E38E9D572B57472CA674F6CAC63FEB6AA68B2E54782D1D300`
- **Signature Scheme:** APK Signature Scheme v2 (Verified = true)
- **Certificate SHA-256:** `b41737f1211e96dc398bef54ccf3a8e02d29326c477c5d9df9eaa5146ee1094a`
- **Signer DN:** `CN=DeckKnob Production, OU=Engineering, O=DeckKnob, L=San Francisco, ST=CA, C=US`

### 3. Emulator Live Installation
- **Device:** `emulator-5554`
- **Installation Command:** `adb install -r app-release.apk` -> `Performing Streamed Install: Success`
- **Runtime Smoke Test:** Verified app launch, feed render, and interactive components.

---

## Conclusion

All 6 items reported by the DECKKNOB team have been resolved, verified through automated unit tests, compiled in release mode, and smoke-tested on the Android emulator.

