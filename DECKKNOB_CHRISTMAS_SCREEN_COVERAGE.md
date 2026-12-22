# DECKKNOB — Christmas Screen Coverage Matrix

**Date:** 2026-12-22  
Statuses use strictly: `PASS` / `FAIL` / `BLOCKED` / `NOT TESTED`.

## Website (`deckknob-website`)
| Screen / Component | Visual Treatment | Code & Build Status | Runtime Screenshot Status |
|---|---|---|---|
| `AppShell` (Fixed Sidebar + Top Garland + Santa Hat) | `md:fixed` sidebar, background `z-0` snowfall, top bezel fairy lights | `PASS` | `NOT TESTED` (local build only) |
| `FeedPage` | Winter Festival Hero (`christmas-hero.jpg`), conic Christmas Story rings, `Winter Feed` gold divider, frosted `dk-xmas-card` posts | `PASS` | `NOT TESTED` |
| `FlameLikeButton` | Preserved Flame icon + golden/ice/crimson sparkle burst | `PASS` | `NOT TESTED` |
| `StoryViewerModal` | Winter radial backdrop aura + gold border + click-outside-to-close | `PASS` | `NOT TESTED` |
| `MusicStudioPage` | `Christmas DJ Control Room` header with `christmas-studio-bg.jpg` + live equalizer | `PASS` | `NOT TESTED` |
| `EventsPage` | `Winter Festival Season` header with `christmas-events-bg.jpg` | `PASS` | `NOT TESTED` |
| `ExplorePage` | `Winter Festival Discovery` header + gold-trimmed search input | `PASS` | `NOT TESTED` |
| `MessagesPage` | `Winter Direct` frosted inbox header & crimson/emerald gradient bar | `PASS` | `NOT TESTED` |
| `NotificationsPage` | `Winter Activity` header + frosted action buttons | `PASS` | `NOT TESTED` |
| `SettingsPage` | `Holiday Edition` header + `dk-xmas-card` sections | `PASS` | `NOT TESTED` |
| `ProfilePage` / `KlypsPage` / `AuthPage` / `AdminPage` | Global background snowfall & aurora inherited | `NOT TESTED` (dedicated header redesign pending) | `NOT TESTED` |

## Android (`android`)
| Screen / Component | Visual Treatment | Compile Status | Emulator Screenshot Status |
|---|---|---|---|
| `MainScreen` (`ChristmasOverlay`) | Background-only snowfall + aurora + top garland behind `NavHost` | `PASS` | `NOT TESTED` (local compile only) |
| `FeedScreen` (`ChristmasHeroCard`) | Bespoke `christmas_festival_hero.jpg`, sweeping spotlight, live 5-bar equalizer | `PASS` | `NOT TESTED` |
| `MusicStudioScreen` / `EventsScreen` / `ProfileScreen` / `InboxScreen` / `SearchScreen` / `SettingsScreen` | Inherit global `ChristmasOverlay` & assets copied to `drawable-nodpi` | `NOT TESTED` (dedicated screen headers pending) | `NOT TESTED` |
