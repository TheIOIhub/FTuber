# Step 1 — FTuber vs. reference screenshots (`G:\FTuber\recon\*.png`)

Branch `step1-core`, final commit on base `d023d7f`. All comparisons are visual/behavioral
only; no code, layout XML, icons or other assets were copied from GreenTuber / `G:\NewTubeV2`.
The reference app is GreenTuber; FTuber is an independent implementation and the brand text
is **intentionally different**.

## Diff list by reference image

| Reference | What Step 1 ships | Difference / status |
|---|---|---|
| `01-home.png` | Ukrainian-first Home with 5-tab bottom bar (Головна, Короткі, Музика, Підписки, Профіль), FTuber top bar with bell/search icons (disabled), category chips in `HomeCategory` order, skeleton cards, video cards with duration/badge, Shorts shelf, Retry/error state. | Brand reads **FTuber**, not GreenTuber. No VIP/ad promo banner (ads deliberately removed). Category 5 is «Фільми» in the reference; our chip order follows the approved `HomeCategory` enum (FOR_YOU, МУЗИКА, ІГРИ, ФІЛЬМИ, СПОРТ, НОВИНИ, ТЕХНОЛОГІЇ). Real cards load from direct `youtubei/v1` browse/search. |
| `01-home.xml` | Same layout hierarchy: top bar, chips, scrolling cards, bottom nav. | Native Compose instead of the reference XML; no ad/VIP nodes; FTuber label. |
| `02-account-menu.png` | Profile tab is an honest «Профіль · Недоступно» placeholder; no account menu. | Sign-in, Google account, «Оцініть нас», «Поділитися GreenTuber», update/ad-disable rows are Step 2/3 and out of Step 1 by plan. |
| `03-settings.png` | No settings screen in Step 1; the only live settings value (`maxHeight`) is read from DataStore by the watch player. | All six settings screens are Step 3. Nothing is faked with a non-functional settings UI. |
| `04-video-audio.png`, `05-appearance.png`, `06-history-cache.png`, `07-content.png`, `08-notifications.png`, `09-download.png` | No equivalent screens in Step 1. The player has a language-named audio-track sheet; PiP is shown as `Недоступно`; cast/subtitles/downloads are absent. | All rows belong to Step 3. History/cache/notifications/downloads are intentionally absent rather than pretending to work. |
| Shorts (no dedicated recon file; shelf is the only hook) | Full-screen vertical pager: one autoplaying clip per page with loop, lazy `videoDetails` stream resolution, one reused Media3 player, automatic continuation loading, refresh button, back arrow, title/channel overlay, dark FTuber branding. Shelf tap opens the tab at the tapped `initialVideoId`. | No GreenTuber logo/assets. Feed uses native `FEshorts` browse when accepted, otherwise a documented direct-`youtubei` search fallback with id dedupe and 1–180 s / non-live filtering in the parser. |

Shared layout/behavior parity: dark default with green accent, Ukrainian default strings with
English fallback, 5-tab shell, real ad-free playback with custom Compose player chrome,
gestures (double-tap seek, fullscreen brightness/volume, no minimize from fullscreen),
language-named audio tracks. No auth/token/sign-in UI, no Invidious or proxy, no ads.

## Device QA — `P7WKDESW5PKZONVK`

Build: `./gradlew.bat test ktlintCheck assembleDebug assembleRelease --no-daemon` → BUILD
SUCCESSFUL; 70 unique JVM tests per variant (125 XML executions across debug+release), zero
failures, ktlint clean, `app-debug.apk` installed with `adb install -r`.

1. **Home (clean install):** `pm clear` then launch; real unseeded cards render (e.g. 1:39:43 and
   25:11 durations), dark FTuber top bar, Ukrainian chips and bottom nav. Screenshots
   `C:\Users\umtci\AppData\Local\Temp\ftuber-t9-home.png`.
2. **Shorts tab:** tap opens the pager with real video frames, `@channel` + title overlay,
   back arrow, FTuber brand and refresh icon. Screenshot `ftuber-t9-shorts3.png`.
3. **15 consecutive swipes:** UI dumps captured before the first and after every swipe
   (`ftuber-t9-swipe2.xml`); page identity = SHA-prefix of (longest title text, channel text).
   Result **16/16 unique** — no repeated clip, no dead-end, no crash. SurfaceFlinger/BufferQueue
   logs show a steady ~30 fps video surface across the whole sequence; no `FATAL EXCEPTION`,
   process death, or `Response code: 4xx/5xx` entries. Screenshot `ftuber-t9-after15.png`.
4. **Refresh:** tapping the top-right icon refetches the first page and resets the pager to
   page 0 (`ftuber-t9-refresh.xml`). **Back** arrow returns to Home (`ftuber-t9-back.xml`).
5. **Shelf tap:** from the Home Shorts shelf, tapping the first tile opened the Shorts tab at
   that exact video id; metadata showed `@NEXTA Live` and the live title, with frames playing
   (`ftuber-t9-shelf4.png`, `ftuber-t9-shelf-open.png/xml`).
6. **Known limitation:** `FEshorts` browse returned HTTP 400 on this device and in direct
   probes for all pinned clients. The repository falls back to direct `youtubei/v1/search`
   queries (no backend/proxy), paginated with synthetic page tokens, still filtered by the
   parser (1–180 s, non-live) and deduped by id. Adaptive `googlevideo` 403s seen in Task 8
   remain environment-specific; all observed Shorts clips played from playable sources.

Deferred to later plans by the approved Step 1 boundary: settings sheets (Step 3), auth/history/
recommendations (Step 2), full gesture/animation set and PiP/cast/subtitles/downloads (Step 3).
