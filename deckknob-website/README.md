# DECKKNOB Cross-Platform Website

Parallel web client for **DECKKNOB** (iPhone, iPad, Android browsers, Windows, macOS) sharing the same Django backend (`../backend`), PostgreSQL database, media pipeline, and Firebase project (`deckknob-684f7`) as the existing Android app (`../android`).

## Setup

```bash
cd D:\DECKKNOB\deckknob-website
copy .env.example .env
# Fill VITE_FIREBASE_* keys from deckknob-684f7 and set VITE_API_URL
npm install
```

## Development, Build & Tests

```bash
npm run dev        # Starts Vite dev server on http://localhost:5173
npm run typecheck  # TypeScript strict check
npm run test       # Vitest unit & component tests
npm run build      # Production build (dist/)
npm run preview    # Preview built dist/ locally
```

## Running Simultaneously with Android

1. **Shared Django Backend:** `cd D:\DECKKNOB\backend && D:\DECKKNOB\venv\Scripts\python.exe manage.py runserver 0.0.0.0:8000`
2. **Website:** `cd D:\DECKKNOB\deckknob-website && npm run dev` (http://localhost:5173)
3. **Android:** Open `D:\DECKKNOB\android` in Android Studio and run on emulator (`http://10.0.2.2:8000/`) or device.

## iOS Safari / PWA Notes

- Supports `viewport-fit=cover`, `env(safe-area-inset-*)`, `100dvh`, `16px` input text (prevents auto-zoom), `playsinline` video, and safe static-shell service worker caching (`public/sw.js`).
- iOS Safari limitations: background audio/execution is restricted, Web Push requires iOS 16.4+ installed as a Home Screen PWA, and private API responses are intentionally never cached.
