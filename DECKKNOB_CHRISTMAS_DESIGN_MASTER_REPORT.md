# DECKKNOB — Christmas Design Master Report

**Date:** 2026-12-22  
**Mode:** Design-Only Transformation (**Local Implementation Only — NO Production Deployment**)  
**Direction:** Christmas Wonderland × Underground DJ Culture × Cinematic Winter Music Festival

## Summary
- Shared design-token system implemented across **both Website (`deckknob-website`) and Android (`android`)** preserving DECKKNOB's dark identity and `#DFE104` acid-yellow brand accent.
- **3 bespoke 16:9 editorial festival photographs** generated and integrated (zero text, logos, or watermarks).
- **Strictly background-only (`z-0`)** 3D parallax crystal snowfall & winter aurora washes so photos, posts, and text are never obscured.
- **No backend, API, Firebase, Firestore rules, Storage rules, auth, signing, or billing changes.**
- **No production deploy performed** in this task.

## Shared Color Palette
| Token | Hex | Usage |
|---|---|---|
| Midnight Black | `#08090D` | Main backgrounds |
| Deep Red | `#8B1025` | Ambient festival wash |
| Velvet Red | `#C32135` | Story ring & festive highlights |
| Emerald Green | `#087653` | Pine accents & control room glow |
| Deep Pine | `#063F32` | Gradient depth surfaces |
| Champagne Gold | `#D8B46A` | Borders, eyebrows, premium highlights |
| Warm White | `#FFF8EE` | Primary festive typography |
| Ice Blue | `#BDEBFF` | Snow & secondary glow |
| DECKKNOB Yellow | `#DFE104` | Signature brand identity & active states |

## Key Modified / Created Files
- Website: `src/styles/index.css`, `src/components/ChristmasThemeOverlay.tsx`, `src/components/FlameLikeButton.tsx`, `src/components/StoryViewerModal.tsx`, `src/layouts/AppShell.tsx`, `src/pages/FeedPage.tsx`, `src/pages/MusicStudioPage.tsx`, `src/pages/EventsPage.tsx`, `src/pages/ExplorePage.tsx`, `src/pages/MessagesPage.tsx`, `src/pages/NotificationsPage.tsx`, `src/pages/SettingsPage.tsx`
- Android: `ui/components/ChristmasTheme.kt`, `ui/components/ChristmasOverlay.kt`, `ui/main/MainScreen.kt`, `ui/feed/FeedScreen.kt`
- Assets: `christmas-hero.jpg`, `christmas-studio-bg.jpg`, `christmas-events-bg.jpg` (mirrored to both `deckknob-website/public/assets/` and `android/app/src/main/res/drawable-nodpi/`)
