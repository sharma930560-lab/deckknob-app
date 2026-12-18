# Implementation Plan: In-App OTA Update Center & Smart Release Management

## 1. Objective
Implement a production-grade In-App Update System for DECKKNOB Android:
1. **Dedicated Update Center Screen** in `Profile → Settings → App Updates`.
2. **Remote Feature Updates (Over-The-Air)** using Firestore/RemoteConfig for flags, banners, visibility, and kill-switches without requiring APK installs.
3. **Secure Native APK Update Management** using GitHub Releases (`sharma930560-lab/deckknob-app`), streaming download with progress, SHA-256 checksum verification, signature compatibility check, anti-downgrade enforcement, and secure FileProvider package installation.
4. **"What's New" Dialogue & Release Notes** parser for transparent changelogs.
5. **Full Backward Compatibility & Security** preserving existing v1.0.3/v1.0.4 architecture, with comprehensive automated unit tests and live emulator verification.

---

## 2. Tasks & Action Breakdown

<task id="task-1-data-models">
<action>
Create update and remote config models:
- `AppUpdateInfo.kt`: update metadata, changelog sections, asset URLs, hashes, and update availability status.
- `RemoteAppConfig.kt`: remote feature flags, announcement banners, emergency kill-switches, and minimum supported version.
- `DownloadProgress.kt`: download progress, state, and byte tracking.
</action>
<verify>
Verify models compile without errors.
</verify>
<done>Data models created.</done>
</task>

<task id="task-2-security-and-crypto">
<action>
Implement `ApkSecurityVerifier.kt`:
- SHA-256 checksum computation and validation.
- Package name verification (`com.deckknob.app`).
- Anti-downgrade version check (`archiveVersionCode > installedVersionCode`).
- Signing certificate fingerprint verification against production certificate `b41737f1211e96dc398bef54ccf3a8e02d29326c477c5d9df9eaa5146ee1094a`.
</action>
<verify>
Run unit tests on `ApkSecurityVerifier`.
</verify>
<done>Security verification utilities implemented.</done>
</task>

<task id="task-3-repositories">
<action>
Implement repositories:
- `RemoteConfigRepository.kt`: Real-time Firestore snapshot listener on `app_config/android` with safe defaults, feature flag resolution, and DataStore caching.
- `AppUpdateRepository.kt`: GitHub Releases API client for `sharma930560-lab/deckknob-app`, release notes parser, and update availability evaluator.
- `ApkDownloadManager.kt`: OkHttp streaming downloader with byte progress flow and security verification.
- `ApkInstaller.kt`: PackageInstaller flow, `FileProvider` URI generation, unknown-sources permission handling, and Google Play fallback.
</action>
<verify>
Verify dependency injection and repository compilation.
</verify>
<done>Repositories and downloader implemented.</done>
</task>

<task id="task-4-manifest-and-fileprovider">
<action>
Configure Android resources:
- Add `REQUEST_INSTALL_PACKAGES` permission in `AndroidManifest.xml`.
- Add `androidx.core.content.FileProvider` in `AndroidManifest.xml`.
- Create `res/xml/file_paths.xml` mapping update directories.
</action>
<verify>
Verify manifest parses cleanly and builds with `compileReleaseKotlin`.
</verify>
<done>Manifest and FileProvider configured.</done>
</task>

<task id="task-5-update-center-ui">
<action>
Implement Jetpack Compose UI:
- `UpdateCenterViewModel.kt`: ViewModel managing update checks, download states, installation triggers, and remote flags.
- `UpdateCenterScreen.kt`: Dedicated Update Center UI showing installed/latest versions, check for updates, release notes, progress bar, and remote config.
- `WhatsNewDialog.kt`: What's New dialog for new updates.
- `AnnouncementBanner.kt`: Top announcement banner for Feed/MainScreen.
- Add route `Screen.UpdateCenter` to `BottomNavGraph.kt` and `MainScreen.kt`.
- Add "App Updates" entry to `SettingsScreen.kt` under "Support & Community".
</action>
<verify>
Navigate from Settings to Update Center and verify UI layout.
</verify>
<done>Update Center UI and navigation implemented.</done>
</task>

<task id="task-6-unit-tests">
<action>
Create and run unit tests:
- `AppUpdateSecurityTest.kt`: Unit test SHA-256 calculation, version comparison, release notes parser, anti-downgrade logic, and remote config evaluation.
- Run `gradlew testReleaseUnitTest` to ensure 100% test pass rate.
</action>
<verify>
All unit tests pass with zero failures.
</verify>
<done>Automated tests pass.</done>
</task>

<task id="task-7-live-emulator-verification">
<action>
Assemble signed release APK and test on `emulator-5554`:
- Navigate Profile → Settings → App Updates.
- Test "Check for Updates" action against GitHub Releases.
- Verify version cards, release notes, and remote feature flags.
- Test What's New dialog.
- Capture screenshots as empirical evidence.
</action>
<verify>
Capture screenshots and verify in UI hierarchy dump.
</verify>
<done>Live verification completed.</done>
</task>
