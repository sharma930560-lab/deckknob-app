# DECKKNOB v1.0.21 — Song Upload & Pro Animations Fix

## What's Fixed & New

- **Fixed DJ Demo & Song Upload (Critical):** Cleared stale build-cache URL so all DJ track uploads (`POST /api/users/dj-tracks/`) connect directly to `https://deckknob-backend.onrender.com/` and persist across restarts.
- **Upload Error Visibility:** `UploadDemoDialog` now displays upload/validation errors directly inside the dialog.
- **Smooth Pro Animations & Transitions:** Fluid `FastOutSlowInEasing` screen transitions across Feed, Klyps, Events, Profile, Messages, and Music Studio.
- **Music Studio Timeout Fix:** Startup backend warm-up + automatic retry for cold starts.

**Verified APK SHA-256:** `b1091b21ac305269461bbbb5e0d5b042e4da4b7d806323626762b41a23c27967`

**Signing Certificate SHA-256:** `b41737f1211e96dc398bef54ccf3a8e02d29326c477c5d9df9eaa5146ee1094a`

