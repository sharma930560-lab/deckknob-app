# DECKKNOB — Christmas Visual QA

**Date:** 2026-12-22

| Check | Status | Evidence |
|---|---|---|
| Bespoke Hero artwork (`christmas-hero.jpg`) | `PASS` | Visually inspected via `read_file` — zero text/logos/watermarks |
| Bespoke Studio artwork (`christmas-studio-bg.jpg`) | `PASS` | Visually inspected via `read_file` — zero text/logos/watermarks |
| Bespoke Events artwork (`christmas-events-bg.jpg`) | `PASS` | Visually inspected via `read_file` — zero text/logos/watermarks |
| Background-only snowfall (`z-0` web, behind `NavHost` Android) | `PASS` | Verified in `AppShell.tsx` & `MainScreen.kt` |
| ON/OFF holiday toggle removed | `PASS` | Removed from `AppShell.tsx` |
| `prefers-reduced-motion` support | `PASS` | Verified in `src/styles/index.css` |
| Local Website/Android rendered screenshots after latest pass | `NOT TESTED` | Local build-only pass completed; no production deploy performed |
