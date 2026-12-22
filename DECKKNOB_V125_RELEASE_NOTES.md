# DECKKNOB v1.0.25 — Interactive Drag-Slide Glass Nav & Story Index Fix

## What's New & Fixed

- **Interactive Touch-Hold & Drag-to-Slide Glass Navigation (Android & Web):** Hold and slide horizontally across the floating bottom glass bar to track your finger 1:1 with a dynamically expanding glass lens, haptic ticks on every tab crossing, and spring-snap navigation on release.
- **Fixed Story Query Index Failures (`FAILED_PRECONDITION`):** Removed composite `expiresAt` query dependencies in `StoryRepository.kt` so active stories, followed users' stories, and story strips load reliably on Spark Free without missing-index failures.
- **Web Story Persistence Fix:** `mapStory()` now maps `likedBy` and `isArchived` accurately on `deckknob.com`.

**Verified APK SHA-256:** `568050e7fca30bebe7a0658b22721a9cce25b377dc53320d4532d500e4ff5d85`

**Signing Certificate SHA-256:** `b41737f1211e96dc398bef54ccf3a8e02d29326c477c5d9df9eaa5146ee1094a`
