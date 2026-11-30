# Step 1 — FTuber vs. reference screenshots (`<recon path redacted>`)

Branch `step1-core`, final commit on base `d023d7f`. All comparisons are visual/behavioral
only; no code, layout XML, icons or other assets were copied from GreenTuber / `<reference app path redacted>`.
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

## Device QA — `<device serial redacted>`

Build: `./gradlew.bat test ktlintCheck assembleDebug assembleRelease --no-daemon` → BUILD
SUCCESSFUL; 70 unique JVM tests per variant (125 XML executions across debug+release), zero
failures, ktlint clean, `app-debug.apk` installed with `adb install -r`.

1. **Home (clean install):** `pm clear` then launch; real unseeded cards render (e.g. 1:39:43 and
   25:11 durations), dark FTuber top bar, Ukrainian chips and bottom nav. Screenshots
   `<local temp path redacted>/ftuber-t9-home.png`.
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

# Step 2 — Account, history, subscriptions, notifications

Branch `step2-account`, corrective commit `9446f3a` on base `5ed2e17`. Build verification on
`9446f3a`: `./gradlew.bat test ktlintCheck assembleDebug assembleRelease --no-daemon` → BUILD
SUCCESSFUL, 280 tests / 55 test-result suites (debug + release), zero failures/errors, ktlint clean,
debug and release APKs assembled. No product code changed during QA, so the same green run is cited.

## Device QA — `<device serial redacted>` (owner-approved sign-in)

The owner entered `<user code redacted>` at `https://www.google.com/device`; the already-open LoginScreen
completed its pending poll on its own (no new login was started).

1. **Profile (regression fixed):** shows the real account name «<account name redacted>», email
   `<email redacted>` and a real avatar image (visually different from the old generic
   `AccountCircle` fallback icon). No «Ви не увійшли в акаунт» text remains for a successfully
   signed-in account; the `Вийти з акаунта` row is present and the `Увійти в Google` row absent.
   Sign-in now includes `openid email profile` in the TV OAuth scope, so userinfo populates
   `Account.name/email/avatarUrl` instead of storing a null identity.
2. **History:** reached from Profile; the local source renders real watch-history cards. Tapping the
   source chip switches to `Історія YouTube`, but the account read failed and the UI honestly showed
   «Не вдалося завантажити історію YouTube. Показано локальну історію.» with the local list as
   fallback. The chip was switched back to `Локальна`.
3. **Subscriptions:** bottom tab renders the honest empty state «Підписок немає» + `Повторити`;
   no recent uploads were returned for this account through the TV Bearer read.
4. **Notifications:** the Home bell icon opens `Сповіщення`; the feed load failed with «Не вдалося
   завантажити стрічку» + `Повторити`. One Retry was attempted and the error persisted.
5. **Sign-out (done last, after all other evidence):** confirmation dialog → `Вийти` returns to
   `SignedOut` with the `Увійти в Google` row and no identity rows. The encrypted
   `shared_prefs/ftuber_account.xml` shrank from 2436 B to 1144 B; a force-stop/relaunch cold start
   stayed `SignedOut`, confirming tokens were not restored.
6. **Security:** no user code, email, account name, `ya29.*`, `access_token`, `refresh_token`,
   `device_code` or `Bearer ` string appears in logcat; no new log statements were added;
   `git status` / `git diff` show no secrets (only the pre-existing untracked recon artifacts,
   deliberately not committed).

## Limitations

- Remote account reads are only partially successful on this device: YouTube history falls back to
  local, subscriptions are empty, and the notifications feed errors. The UI reports each state
  honestly rather than faking data. Cause not pinned down without token/network inspection (tokens
  are never extracted or logged).
- Device was left `SignedOut` after QA; any further signed-in QA needs a fresh owner-approved login.
- No YouTube Data API was used; device-code/token/revoke endpoints are unchanged. Full Settings
  screens and animation polish remain Step 3.
- Evidence: UI dumps `t6-after-approval.xml`, `t6-history-local.xml`, `t6-history-remote.xml`,
  `t6-subscriptions.xml`, `t6-notifications.xml`, `t6-after-signout.xml`, `t6-coldstart.xml` on the
  device; screenshot `<local path redacted>` (local temp, not in git).
  Full report: `.superpowers/sdd/2026-11-29-step2-account-history/task-6-report.md`.

## Signed-in feed QA after TV client update — `<device serial redacted>`

Product fix `72fa2f0` changed only `UserAgent.TV_CLIENT_VERSION` from `5.20260707` to
`7.20260311.12.00` (pinned by `UserAgentTest`). Build after the fix:
`./gradlew.bat test ktlintCheck assembleDebug assembleRelease --no-daemon` → BUILD SUCCESSFUL,
280 tests / 55 result suites, zero failures/errors; debug APK installed with `adb install -r`.

The owner approved `<device code redacted>` at `https://www.google.com/device`; the already-open LoginScreen
completed its pending poll (no new login was started). Profile showed the real identity
(`<account name redacted>`, `<email redacted>`, real avatar), `Вийти з акаунта` present, `Увійти в Google` absent.

Signed-in feeds with the updated TV client:

1. **History (source `YouTube`):** the old fallback banner/error is gone; the screen now shows exactly
   `Історія порожня` with `Повторити`. Retry did not change it. Diagnostics: `FEhistory http=200 oauth=0/-`
   (no OAuth error, zero parsed items).
2. **Subscriptions:** `Підписок немає` with `Повторити`; no recent uploads. Retry stayed empty.
   Diagnostics: `FEsubscriptions http=200 oauth=0/-`.
3. **Notifications (bell):** `Не вдалося завантажити стрічку` with `Повторити`; Retry reproduced the error.
   Diagnostics: `FEnotifications http=400 oauth=400/INVALID_ARGUMENT` — the request is rejected by the
   service as an invalid argument, not by token expiry.

**No real signed-in feed rendered.** History/subscriptions are authenticated HTTP 200 responses that parse to
zero items; notifications is a hard HTTP 400. Temporary diagnostics logged only `browseId`, HTTP status and a
whitelisted OAuth error code (never token/body/PII); they were removed before the final commit and the final
APK was rebuilt, reinstalled and dex-scanned clean. Final verification:
`./gradlew.bat test ktlintCheck assembleDebug --no-daemon` → BUILD SUCCESSFUL, `GRADLE_EXIT=0`.

Limitations: with bodies/tokens deliberately uninspected, HTTP 200 + zero items cannot distinguish a genuinely
empty remote list from a renderer-shape mismatch (`RendererParser` recognizes `videoRenderer`,
`compactVideoRenderer`, `reelItemRenderer`, `tileRenderer`, not newer `lockupViewModel`-style feeds).
Fixing `FEnotifications` needs a different client/context strategy beyond this version-only corrective task.
No account name/email, serial, device code or local path is recorded here; evidence UI dumps are named
`<ui dump path redacted>` and were not committed. Full findings:
`.superpowers/sdd/2026-11-29-step2-account-history/tv-version-report.md`.

# Step 3 — Settings, player polish and final device comparison

Branch `step3-polish`, final implementation commit `cf9a4f0` (Tasks 1–7, the post-Task-7 UI
amendments, the whole-branch final fix wave, and the follow-up settings/player polish fix).
Earlier Step 3 commits: `2b52934` (Tasks 1–6), `5cfc387` (device QA), `9a1e772` (icon-only
fullscreen + related shelf), `86812bb` (channel navigation), `17852f3` (Videos-tab continuation
priority), `6dda596` (first whole-branch final fix wave), `4eedc0a` (Home/Shorts reshuffle on
refresh), `0c1d7fd` (related videos from `youtubei/v1/next` + Home refresh button). Related videos
now render **real cards** parsed from `youtubei/v1/next`, not a placeholder shelf. All comparisons
are visual/behavioral against `<recon path redacted>` `03…09.png`; the brand text is intentionally
**FTuber**, not the reference app name. The documentation-only commit that follows `cf9a4f0`
updates this file and the final report only.

## Verification

```
./gradlew.bat test ktlintCheck assembleDebug assembleRelease --no-daemon
```
`BUILD SUCCESSFUL in 2m 35s` — 311 actionable tasks: 26 executed, 285 up-to-date; `GRADLE_EXIT=0`.
Zero failures/errors; ktlint clean on every source set. Test XML totals: `:app` 94 tests/variant
(24 suites), `:player` 32/variant (6 suites), `:data` 88/variant (11 suites), `:domain` 16
(3 suites): 444 executions, zero failures/errors. `app-debug.apk` and
`app-release-unsigned.apk` assembled; `adb install -r app\build\outputs\apk\debug\app-debug.apk`
→ `Success`.

`cf9a4f0` was developed test-first: the targeted RED run (`:app:testDebugUnitTest`, three affected
classes) reported 21 tests / 5 failures (resume gating, cap rollback, both row-catalog pins and the
demoted-toggle guard). After the fix and one test-harness correction (wait for `settingsReady`
before load, as `WatchScreen` does), the same run reported 21 tests / 0 failures. No owner login
was needed for this wave.

## Device QA — `<device serial redacted>` (720×1600)

Screenshots and UI dumps were written only to `<local temp path redacted>` and were not committed.

| Screen | Observed | Difference vs recon |
|---|---|---|
| Settings index (`03`) | Six sections in recon order: Відео та аудіо, Зовнішній вигляд, Історія та кеш, Контент, Повідомлення, Завантажити; back arrow | Same order, dark palette and Ukrainian titles; FTuber-green icons and chevrons replace recon's white icons (recon has no chevrons). |
| Відео та аудіо (`04`) | Real choices: default quality `Авто`, gesture sides `Ліва`/`Права`; below the fold `Поведінка` + `Мініатюри в пошуку`; six dimmed `Недоступно` rows | Same row order/labels; recon shows 720p default and live-looking dead rows. Quality dialog offers Авто, 240p…1080p. |
| Зовнішній вигляд (`05`) | `Тема — Темна`; hold-hint, `Підписи` and `Режим планшета` unavailable | Same four rows; recon's hold-hint switch is honestly disabled (`Недоступно`) because nothing consumes it. |
| Історія та кеш (`06`) | `Відновити відтворення` live ON and now wired to startup position; `Історія переглядів`, `Позиції в списках`, `Історія пошуку` unavailable; `Очистити дані` header + three clear actions | Recon has four live toggles; three are honestly disabled here. Clear tap shows `Очистити дані?` / `Скасувати` / `Очистити`; dismissed without clearing anything. |
| Контент (`07`) | All seven rows unavailable, including `Надавати перевагу оригінальній аудіодоріжці` | Same order; recon's dead toggle is an explicit `Недоступно` row; detail copy differs slightly. |
| Повідомлення (`08`) | All eight rows unavailable (three former toggles plus five action rows); instruction text | Same order; instruction is a bold header rather than recon's centered paragraph; no fake notification switches remain. |
| Завантажити (`09`) | One banner `Завантаження недоступні у цій версії застосунку.` + seven unavailable rows | Recon shows seven live-looking rows; ours is an honest read-only list. |

### Post-Task-7 amendments (device comparison, `<device serial redacted>`)

- **Icon-only fullscreen control** (no recon frame): bottom-right player control is a
  clickable node whose child exposes `content-desc="Повний екран"` and no `TextView`
  with that word label; the same callback toggles state. Evidence: UI dump under
  `<local temp path redacted>`.
- **Related shelf directly under the player** (no recon frame): a controller ruling
  accepts the vertical Home-style card list ("a list with preview images like Home"),
  so it is **ACCEPTED** and was not changed to a horizontal shelf. Since `0c1d7fd`
  the shelf parses `youtubei/v1/next` and renders **real related cards** with thumbnails,
  durations and tap-to-Watch; a populated shelf was observed on device after the change.
  Earlier empty-feed observations and the temporary reverted injection belong to the
  pre-`0c1d7fd` build. Evidence: UI dumps under `<local temp path redacted>`.
- **Channel navigation with paged uploads** (no recon frame): tapping the author row
  opens the channel route; the public browse response supplies the real header and
  uploads with thumbnails, `Завантажити ще` appends a second page, and an upload tap
  returns to Watch. The absent About description renders an honest placeholder.
  Evidence: UI dumps under `<local temp path redacted>`.

Player and interactions (no dedicated recon frames for these):

- **Gear sheet:** drag handle + groups `Відтворення`, `Зображення`, `Інше`; accent values `Якість — Авто`, `Повторювати — Вимкнено`, `Оригінальна аудіодоріжка — Вимкнено`, `Режим екрана — Вмістити`, both gesture rows `Увімкнено`; unsupported rows dimmed with `Недоступно`.
- **Reused selectors:** `Якість` inside the sheet opens the existing ladder Авто, 144p…2160p; `Аудіодоріжка` opens the existing track sheet (this video honestly reported `Аудіодоріжки недоступні`; other samples showed five `Невідома доріжка` rows). No duplicated option lists.
- **Double-tap seek:** 2:16 → 2:08 on the left third (−10 s plus playback drift) and 2:08 → 2:20 on the right third (+10 s).
- **Brightness/volume swipes:** default sides gave `Яскравість: 80%` (left) and `Гучність: 47%` (right). With persisted sides switched to Права/Ліва, the left swipe gave `Гучність: 74%` and the right swipe `Яскравість: 100%`; settings were restored to Ліва/Права afterwards.
- **Pinch FIT/FILL/ZOOM:** not exercised on device — see Limitations.
- **Back from fullscreen:** returned to the watch screen with `MainActivity` still the focused window; no app exit.
- **Tab transitions:** Короткі → Музика (`Музика / Недоступно`) → Підписки → Профіль → Головна all reached their final states with no blank screen or crash; the 200 ms fade is pinned by `MotionSpecTest`.
- **Dialogs:** resolution choice listed all six values; a clear action required confirmation; both were dismissed without writing data.

Final fix wave (`6dda596`) device QA, `<device serial redacted>`, redacted evidence only:

- **Player-sheet switches:** the gear sheet's `Повторювати`, `Жест яскравості` and
  `Жест гучності` rows now change real behavior, not just their labels. A temporary,
  reverted on-screen diagnostic showed the Media3 repeat mode flipping OFF→ON; with
  brightness/volume gestures switched OFF, swipes left/right left the window
  brightness and `STREAM_MUSIC` unchanged, while ON changed them.
- **Quality without remount:** switching quality kept the same fullscreen player and
  a continuously advancing clock; rotation did not recreate the player host. The
  applied Media3 cap was observed moving 360→720 on the same instance.
- **Fullscreen polish:** FIT vs ZOOM produced visibly different video geometry in
  portrait fullscreen; a long downward swipe did not minimize; the quality popup
  scrolled to the top rung and an option remained tappable; the slider/time row
  rendered thinner with unchanged Ukrainian labels.
- **Both gesture side layouts** worked in fullscreen; settings were restored to the
  original Ліва/Права layout afterwards.

Follow-up fix wave (`cf9a4f0`) device QA, `<device serial redacted>`, redacted evidence only:

- **Settings row catalog:** Відео та аудіо, Зовнішній вигляд, Історія та кеш, Контент,
  Повідомлення and Завантажити were inspected through UI dumps. Only the consumed rows
  were enabled/clickable (default quality, both gesture sides, theme, `Відновити відтворення`
  and the three clear actions). The six demoted rows (`hold_hint`, `positions_in_lists`,
  `original_audio`, `new_notifications`, `popular_videos`, `quick_search_bar`) each rendered
  a disabled parent node (`clickable=false`, `enabled=false`) with the explicit
  `Недоступно` label; no switch existed for them.
- **Resume gating:** after a video had advanced to 0:31, switching `Відновити відтворення`
  OFF (UI node `checked=false`) and reopening the same video started at **0:01**; restoring
  the switch ON (`checked=true`) and reopening resumed at a nonzero position (**0:11**, the
  position saved during the OFF run). The setting was left ON.
- **Quality cap rollback:** the failed-details-refetch branch was **not isolatable on device** —
  choosing 2160p led to an environment-specific stream load error (`Не вдалося завантажити
  стрічку`) rather than a clean refetch failure, so no on-device claim is made for that
  branch. It is covered by `setQuality_failedRefetchRevertsCapToStillPlayingSource`.
  The persisted default quality was restored to `Авто` and the app cold-started again.

## Limitations

- Multi-touch injection is unavailable on this device: `/dev/input/event4` advertises `ABS_MT_SLOT` /
  `ABS_MT_TRACKING_ID`, but `sendevent` returns `Permission denied` and `adb input` has no multi-pointer
  mode. Pinch FIT/FILL/ZOOM and the two-finger-no-movement slop gate are therefore covered only by
  `PlayerGesturesTest` (12/12 pure/state-level tests), not by device evidence.
- One sample Home video still returns HTTP 403 at Auto (pre-existing sample-stream behavior recorded in
  earlier tasks); the two videos opened during that pass played at Auto. In the final fix wave, several
  higher-cap URLs (720p/1080p) also returned HTTP 403, so the cap refresh was verified at the value
  level on device and by continued playback, but a fully rendered 360p→1080p visual upgrade could not
  be demonstrated. No error was masked.
- Notifications remain an HTTP 400 best-effort state from Step 2 and were not re-tested here.
- The quality-cap rollback on a failed details refetch has state-level evidence only (see
  follow-up fix wave above); scripted device taps could not distinguish a failed refetch from
  the media URL/stream errors that this environment produces at extreme caps.
- English fallback and exact animation durations rest on resource/unit pins plus visible on-device states;
  the device locale was not changed and frames were not timed.
- Deferred items from earlier steps (watch-history table, 3× hold, cast, subtitles, downloads, real PiP)
  remain out of scope and are shown as `Недоступно`.

## Privacy

No account name, email, device code, serial, token, video title/id, channel name or local user path is recorded
here; all such values use redaction placeholders and every evidence file stayed under
`<local temp path redacted>`. Full evidence:
`.superpowers/sdd/2026-11-29-step3-settings-player-polish/task-7-report.md`,
`.superpowers/sdd/2026-11-29-step3-settings-player-polish/final-fix-report.md` and
`.superpowers/sdd/2026-11-29-step3-settings-player-polish/final-fix-2-report.md` (gitignored).

# Step 4 — Settings functionality (Tasks 1–11)

Final implementation commit `93f2dbe`. Full verification
`./gradlew.bat test ktlintCheck assembleDebug assembleRelease --no-daemon` → BUILD SUCCESSFUL,
96 suites / 592 tests, zero failures/errors, ktlint clean; debug APK installed with
`adb install -r`. Device QA covered all four settings sections and the requested regressions
(search-history gating, suggestions, resume ON/OFF, history-off position clearing, theme,
caption intent, rail layout, app language, quality ladder, gesture sides, Shorts pager).
The owner stopped further device QA before the final restoration pass: Shorts cap `360p`,
mobile limit `720p`, gesture sides `Права`/`Ліва`, higher resolutions ON and MP4 formats
remain on the device, and `accelerometer_rotation` was set to 0 (original 1). Not isolatable:
metered-network clamp, restricted-mode/`hl-gl` request signals, multi-touch pinch, hold-hint
label, and clean high-cap stream upgrades. Follow-up fix after QA: `age_restricted_content`
is now consumed by `WatchViewModel` — the age gate applies only when the setting is OFF, so
enabling the row allows age-restricted playback. All values changed during QA were restored
on device (Shorts cap Авто, mobile limit Без обмежень, gestures Ліва/Права, higher resolutions
OFF, formats WebM, accelerometer_rotation=1, media volume 7). Focused `WatchViewModelTest`
and ktlint green after the fix.
Details: `docs/superpowers/plans/2026-11-30-ftuber-settings-functionality-qa.md`; full redacted
report: `.superpowers/sdd/2026-11-30-ftuber-settings-functionality/task-11-report.md` (gitignored).
