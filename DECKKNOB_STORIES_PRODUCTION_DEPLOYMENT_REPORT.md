# DECKKNOB Stories — Final Production Verification Report

**Date:** 2026-12-22  
**Firebase Project:** `deckknob-684f7` (Spark Free — ₹0/month)  
**Active Ruleset:** `projects/deckknob-684f7/rulesets/9b091769-f5a6-4114-b9c2-04e7a61e56cb`  
**Rollback Ruleset:** `projects/deckknob-684f7/rulesets/f4883c96-dd23-4ecb-b910-0cfecea873bb`  
**Production Website:** `https://deckknob.com`  
**Published Android Release:** `v1.0.25` (untouched)  
**GitHub PR:** **PR #9 OPEN & pushed** on branch `fix/stories-public-access-projection` (NOT merged — awaiting separate approval)

## 1. Delete E2E Verification (`https://deckknob.com`)
- **Cloudinary HTTPS upload:** `PASS` (`cloudinary: true`)
- **User A deletes own story (`1HbLibEVgRlB2tCr5pWq`):** `PASS` (`userADeleted: true`)
- **Backend deletion check:** `PASS` (`DELETED_CHECK stories=404 publicStories=404`)
- **User B refresh confirms gone:** `PASS` (`userBGoneAfterDelete: true`)
- **Console warnings / JS errors:** `PASS` (`warnings: []`, `errors: []`)

## 2. PR #9 Code Review Fixes Applied
- **Realtime snapshot reconciliation:** Replaced shared `activeById` map with separate `publicById` and `ownById` maps; each snapshot clears and replaces only its own map so removed `publicStories` documents disappear live without refresh and never drop own-story entries.
- **Atomic story creation (`writeBatch`):** Writes `stories/{id}` and eligible `publicStories/{id}` in a single atomic Firestore batch (compatible with deployed `getAfter()` rule cross-check). Eliminates partial writes and silent projection failures.
- **Atomic deletion (`writeBatch`):** Deletes both `stories/{id}` and `publicStories/{id}` atomically without swallowing projection deletion errors.

## 2. Projection Count Discrepancy Explained
- `STORIES_TOTAL=12` (`4` expired from Nov 2026 + `4` created by pre-deploy local tests before projection writes existed + `4` created post-deploy).
- `PUBLIC_STORIES_TOTAL=4` (`1HbLibEVgRlB2tCr5pWq`, `J3cAxHODE3MaJ5YKbb9f`, `PC3U3DtdhKatGEEmNJgy`, `zauyvgoQSyEge1DmF4L5`) — exact 1:1 match with every post-deploy public story, **zero duplicates**.
- `1HbLibEVgRlB2tCr5pWq` has since been deleted by the Delete E2E test (`404` on both collections).

## 3. Clean Git Diff Summary (Ready for PR — Not Pushed)
- `deckknob-website/src/components/StoryEditorModal.tsx` (`+18 / -2`) — real Cloudinary HTTPS upload + MIME/size validation.
- `deckknob-website/src/services/firestoreService.ts` (`+35 / -15`) — `publicStories` read/write/delete integration + `likedBy`/`isArchived` mapping.
- Total: **2 files changed, 53 insertions(+), 17 deletions(-)**.
- Secret scan: **0 secrets, 0 `.env`, 0 credentials**.

## 4. Approval Needed Next
Approve to create a branch, commit these 2 files (+ reports), push to GitHub, and open/merge the PR to `main`.
