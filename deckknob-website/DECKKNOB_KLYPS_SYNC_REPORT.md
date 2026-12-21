# DECKKNOB — Klyps Cross-Platform Sync Report

## Verification Matrix
| Check | Status | Notes |
| :--- | :--- | :--- |
| Live `reels` subscription from `deckknob-684f7` | **PASS** | Loaded `13` live Android/shared Klyps (`1 / 13`, `@kumarsansankar229`, `TECHNO`). |
| Like write path (`likes/{reelId}_{uid}` + `reels.likes_count`) | **PASS** (code parity) | Matches `ReelRepository.kt` and `firestore.rules:86-93`. |
| Comments subcollection (`reels/{reelId}/comments`) | **PASS** (bug fixed) | Fixed from `posts/{id}/comments` to `reels/{id}/comments`. |
| Two-device live Android↔Web Klyps interaction | **NOT TESTED** | Clean `Pixel_9` AVD (`emulator-5556`) not running in this turn. |
| Physical iOS Safari playback | **NOT TESTED** | `playsInline` + `muted` + `loop` configured; no physical iPhone connected. |
