# FTuber Step 3 — Settings, player sheet, gestures and animations Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Complete the GreenTuber-like surface: six real Settings sections, a player settings sheet that reuses the existing audio/quality selectors, configurable player gestures with pinch-resize and indicators, and the animation layer.

**Architecture:** `:domain` gains an `AppSettings` model and `SettingsRepository`; `:data` implements it over the existing DataStore and Room DAOs; `:player` adds the sheet and gesture configuration while keeping its one-way dependency on `:domain`; `:app` adds the Settings screens, ViewModel and Profile utility rows. Every visible row either changes persisted behavior or is explicitly `Недоступно`.

**Tech Stack:** Kotlin 2.0.20, Gradle 8.7, AGP 8.6.1, Compose 2.0.20, Material 3, Hilt 2.51.1, Media3 1.4.1, Room 2.6.1, DataStore, Coil, OkHttp 4.12.0.

**Spec:** `docs/superpowers/specs/2026-11-28-ftuber-design.md` (§6.5, §6.7, §6.8, §10.5–10.7). Recon references: `recon/03-settings.png` … `recon/09-download.png`.

## Global Constraints

- **Never** read, import, copy or adapt any file from `G:\NewTubeV2` or the GreenTuber APK; `recon/*.png` are visual references only.
- No third-party backend/proxy/Invidious/ads; all content stays on direct `youtubei/v1`.
- No new OAuth/sign-in code; no token, account name/email, device code, serial or local path in git, logs or reports — use redaction placeholders.
- Read-only account behavior remains: Settings never writes to YouTube.
- Ukrainian strings first + English fallback; brand FTuber; dark default with green accent `0xFF35D07F`.
- JDK 17; `ANDROID_HOME=C:\Android\Sdk`; Gradle wrapper only; `compileSdk=35`, `targetSdk=35`, `minSdk=24`; catalog aliases pinned (adding fine, renaming not).
- Every settings row either persists behavior or is explicitly marked `Недоступно`; no fake toggles.
- Step 1/2 behavior must not regress: playback, Shorts, login, history, subscriptions, notifications.

## Review Focus

1. **Setting survives process restart** → all real toggles round-trip through DataStore. Test `settings_roundTripAfterRecreation` (Task 1).
2. **Unavailable row must not look functional** → disabled UI + `Недоступно` label. Test `settingsRows_unavailableRowsAreDisabled` (Task 2).
3. **Fullscreen gesture safety** → no minimize in fullscreen, system edges not consumed, configurable sides respected. Tests `gestureSides_mapBothConfigurations` + `shouldMinimize_neverInFullscreen` (Task 4).
4. **Selectors are reused, not duplicated** → player sheet opens the same `AudioTrackSelector`/`QualitySelector` from `:player`; no second menu copy in `:app`. Test `playerSheet_reusesPlayerSelectors` (structural + ViewModel state) (Task 3).
5. **Destructive settings actions are confirmed and scoped** → clearing history/cache/positions must not touch encrypted account tokens. Test `clearActions_doNotTouchAccountStore` (Task 2).

---

### Task 1: Persisted settings model and repository

**Files:**
- Create: `domain/src/main/java/com/theioihub/ftuber/domain/model/AppSettings.kt`, `domain/.../model/ThemeMode.kt`, `domain/.../model/MediaFormat.kt`, `domain/.../repository/SettingsRepository.kt`
- Modify: `data/src/main/java/com/theioihub/ftuber/data/datastore/SettingsDataStore.kt`, `data/.../di/DataModule.kt`
- Test: `data/src/test/java/com/theioihub/ftuber/data/datastore/SettingsRepositoryImplTest.kt`

**Interfaces:**
- Consumes: existing `SettingsDataStore.maxHeight`, `useRemoteHistory`, Room `VideoDao`/`FeedCacheDao`, `PlaybackPositionRepository`.
- Produces: `enum class ThemeMode { SYSTEM, DARK, LIGHT }`; `enum class MediaFormat { WEBM, MP4 }`; `data class AppSettings(themeMode: ThemeMode = DARK, maxHeight: Int? = null, videoFormat: MediaFormat = WEBM, audioFormat: MediaFormat = WEBM, holdHint: Boolean = true, recordWatchHistory: Boolean = true, resumePlayback: Boolean = true, positionsInLists: Boolean = true, searchHistory: Boolean = true, preferredOriginalAudio: Boolean = false, contentLanguage: String = "uk", contentCountry: String = "UA", ageRestrictedContent: Boolean = false, safeMode: Boolean = false, newNotifications: Boolean = true, popularVideos: Boolean = true, quickSearchBar: Boolean = true)`.
- Produces: `interface SettingsRepository { val settings: Flow<AppSettings>; suspend fun update(transform: (AppSettings) -> AppSettings); suspend fun clearCachedMetadata(); suspend fun clearWatchHistory(); suspend fun clearPlaybackPositions() }` and `class SettingsRepositoryImpl(...) : SettingsRepository` in `:data`.
- Domain `AppSettings` defaults are the single source of truth; DataStore keys mirror field names. Clear actions delete only `videos`/`feed_cache` rows and DataStore positions — never `EncryptedSharedPreferences`.

- [ ] **Step 1: Write failing persistence tests**

`settings_roundTripAfterRecreation` (Review Focus #1), `settings_defaultValuesAreDarkAndUkrainian`, `update_preservesUnchangedFields`, `clearActions_doNotTouchAccountStore` (Review Focus #5 — assert a fake encrypted-store spy records zero calls).

- [ ] **Step 2: Run to verify failure**

Run: `./gradlew.bat :data:testDebugUnitTest --tests '*SettingsRepositoryImplTest*' --no-daemon` (Android `:data:test` rejects `--tests`). Expected: FAIL with unresolved `SettingsRepository`.

- [ ] **Step 3: Implement models, DataStore keys and repository**

Use one `preferencesDataStore("settings")` already present; add keys for every field. Clear actions dispatch to Room DAOs and `PlaybackPositionRepository`.

- [ ] **Step 4: Run tests**

Run: `./gradlew.bat :data:test :domain:test ktlintCheck --no-daemon`. Expected: PASS.

- [ ] **Step 5: Commit**

`git commit -m "feat: persisted app settings repository"`

### Task 2: Settings shell and six sections

**Files:**
- Create: `app/src/main/java/com/theioihub/ftuber/ui/settings/SettingsScreen.kt`, `SettingsViewModel.kt`, `SettingsRows.kt`, `DataSafetyScreen.kt`
- Modify: `app/src/main/java/com/theioihub/ftuber/navigation/AppNavHost.kt`, `app/src/main/java/com/theioihub/ftuber/ui/account/ProfileScreen.kt`, `res/values/strings.xml`, `res/values-en/strings.xml`
- Test: `app/src/test/java/com/theioihub/ftuber/ui/settings/SettingsViewModelTest.kt`

**Interfaces:**
- Consumes: `SettingsRepository` (Task 1), `UiState<T>`, `FTuberTheme` from `:app`, `HistorySourceStore` (Step 2).
- Produces: `sealed interface SettingRow { data class Toggle(val key: String, val title: String, val checked: Boolean, val enabled: Boolean = true); data class Choice(val key: String, val title: String, val value: String, val options: List<String>, val enabled: Boolean = true); data class Action(val key: String, val title: String, val confirmation: Boolean = false); data class Unavailable(val key: String, val title: String) }`.
- Produces: `class SettingsViewModel @Inject constructor(repo: SettingsRepository) : ViewModel()` with `val state: StateFlow<UiState<List<SettingRow>>>`, `fun section(key: String)`, `fun onToggle(key: String, value: Boolean)`, `fun onChoice(key: String, value: String)`, `fun onAction(key: String)`. Sections: `video_audio`, `appearance`, `history_cache`, `content`, `notifications`, `download`.
- Routes: `settings`, `settings/{section}`, `data_safety`; Profile gets a `Налаштування` row opening `settings`.

**Row map (binding):**
- `video_audio` real: default/streaming resolution (both map to `maxHeight`), video/audio format (`MediaFormat`). Unavailable: show higher resolution, limit resolution, preview thumbnails.
- `appearance` real: theme (`SYSTEM/DARK/LIGHT`), hold hint. Unavailable: subtitles, tablet mode.
- `history_cache` real: record watches, resume playback, positions in lists, search history, clear cached metadata, clear watch history (confirm), clear positions (confirm).
- `content` real: app language (`uk`/`en`), preferred original audio, content language (`uk`/`en`), country (`UA`/`US`), age-restricted content, safe mode. Unavailable: search suggestions (search icon still disabled).
- `notifications` real: new notifications, popular videos, quick search bar. Unavailable: five action-button rows.
- `download` unavailable for all rows; one `Недоступно` banner instead of dead toggles.

- [ ] **Step 1: Write failing ViewModel tests**

`settingsRows_unavailableRowsAreDisabled` (Review Focus #2), `toggle_persistsAndUpdatesUi`, `choice_persistsAndUpdatesUi`, `clearActions_doNotTouchAccountStore` (Review Focus #5 — ViewModel calls only `SettingsRepository.clear*`), `sectionSwitch_keepsRepositoryState`.

- [ ] **Step 2: Run to verify failure**

Run: `./gradlew.bat :app:testDebugUnitTest --tests '*SettingsViewModelTest*' --no-daemon`. Expected: FAIL with unresolved `SettingsViewModel`.

- [ ] **Step 3: Implement rows, sections and navigation**

Reuse existing Material 3 components; every unavailable row uses `enabled=false` and an explicit `Недоступно` trailing label. Confirm dialogs for all three clear actions. No invented URLs/emails.

- [ ] **Step 4: Run tests and device smoke**

Run: `./gradlew.bat :app:test ktlintCheck assembleDebug --no-daemon`; install on `P7WKDESW5PKZONVK`; open all six sections and compare layout with `recon/03…09` (brand text intentionally FTuber).

- [ ] **Step 5: Commit**

`git commit -m "feat: six settings sections with real DataStore rows"`

### Task 3: Player settings sheet reusing existing selectors

**Files:**
- Modify: `player/src/main/java/com/theioihub/ftuber/player/PlayerControls.kt`, `player/.../VideoPlayer.kt`
- Create: `player/src/main/java/com/theioihub/ftuber/player/PlayerSettingsSheet.kt`
- Test: `player/src/test/java/com/theioihub/ftuber/player/PlayerSettingsSheetTest.kt`, `app/src/test/java/com/theioihub/ftuber/ui/watch/WatchViewModelTest.kt`

**Interfaces:**
- Consumes: `AudioTrackSelector`, `QualitySelector`, `selectAudioTrack`, `qualityOptions`, `VideoPlayer(onQualitySelected)` (Step 1 + Task 10 of Step 1), `SettingsRepository.settings` (Task 1).
- Produces: `@Composable fun PlayerSettingsSheet(settings: AppSettings, onSetting: (String, Any) -> Unit, onAudioTracks: () -> Unit, onQuality: () -> Unit, onDismiss: () -> Unit)` with groups `Відтворення` / `Зображення` / `Інше`, drag handle, current value in accent color, unavailable rows explicitly disabled.
- Produces: `object PlayerSettingsRows { val ids: List<String>; fun label(id: String): String }` — pure, tested; ids include `quality`, `audio_track`, `repeat`, `screen_mode`, `brightness_gesture`, `volume_gesture`, `lock_screen`, `speed`, `timer`, `sound`, `original_audio`, `content_language`, `cast`, `browser`, `subtitles`.
- Add a gear icon back to the player top bar alongside audio/quality icons; it opens the sheet. Step 1 icon-only buttons stay.

- [ ] **Step 1: Write failing tests**

`playerSheet_reusesPlayerSelectors` (Review Focus #4 — assert the sheet calls the existing selectors, no duplicate option list), `playerSettingsRows_exactIdsAndLabels`, `playerSettingsRows_unavailableRowsMarked` (lock_screen/timer/cast/browser/subtitles).

- [ ] **Step 2: Run to verify failure**

Run: `./gradlew.bat :player:testDebugUnitTest --tests '*PlayerSettingsSheetTest*' --no-daemon`. Expected: FAIL with unresolved `PlayerSettingsSheet`.

- [ ] **Step 3: Implement sheet and gear wiring**

Keep `:player` depending only on `:domain`; `onSetting` callbacks flow to `WatchViewModel`, which uses `SettingsRepository.update` for global rows and local `remember` state for per-video rows (repeat/screen mode). Do not duplicate quality labels or audio labels.

- [ ] **Step 4: Run tests and device check**

Run: `./gradlew.bat :player:test :app:test ktlintCheck assembleDebug --no-daemon`; install; open gear, verify both selectors, accent-highlighted current values and `Недоступно` rows.

- [ ] **Step 5: Commit**

`git commit -m "feat: GreenTuber-style player settings sheet"`

### Task 4: Gesture configuration, pinch resize and indicators

**Files:**
- Modify: `player/src/main/java/com/theioihub/ftuber/player/PlayerGestures.kt`, `player/.../PlayerGestureOverlay.kt`, `player/.../VideoPlayer.kt`, `app/.../ui/settings/SettingsRows.kt`
- Test: `player/src/test/java/com/theioihub/ftuber/player/PlayerGesturesTest.kt`, `app/src/test/java/com/theioihub/ftuber/ui/settings/SettingsGestureTest.kt`

**Interfaces:**
- Consumes: existing `isEdgeStart`, `shouldConsumeGesture`, `shouldMinimize`, `brightnessValue`, `volumeDelta`, `seekTarget`, `shouldConsumeChange`.
- Produces: `enum class GestureSide { LEFT, RIGHT, OFF }`; `fun mapGestureSides(brightness: GestureSide, volume: GestureSide): Pair<GestureSide, GestureSide>` returning `(brightnessSide, volumeSide)` with `OFF` meaning disabled; `fun pinchScaleToScreenMode(startDistance: Float, currentDistance: Float): ScreenMode` where `enum class ScreenMode { FIT, FILL, ZOOM }` and thresholds ±15 %.
- Hold the round-1/2 invariants: edge starts never consumed, down/up never consumed, consume only after slop, no minimize in fullscreen.

- [ ] **Step 1: Write failing tests**

`gestureSides_mapBothConfigurations` (Review Focus #3), `pinchScaleToScreenMode_thresholds`, `shouldMinimize_neverInFullscreen`, `brightnessGesture_offDoesNotChangeValue`.

- [ ] **Step 2: Run to verify failure**

Run: `./gradlew.bat :player:testDebugUnitTest --tests '*PlayerGesturesTest*' --no-daemon`. Expected: FAIL with unresolved `GestureSide`.

- [ ] **Step 3: Implement configurable overlay and pinch**

Add a `gestureSides` parameter to `PlayerGestureOverlay`; wire from `AppSettings` through `VideoPlayer`; show a short animated indicator on pinch/brightness/volume. Keep `seekTarget` ±10 s unchanged.

- [ ] **Step 4: Run tests and device QA**

Run `./gradlew.bat :player:test :app:test ktlintCheck assembleDebug --no-daemon`; install; verify double-tap seek, left/right swipes with each side configuration, pinch FIT/FILL/ZOOM, edges untouched, Back exits fullscreen.

- [ ] **Step 5: Commit**

`git commit -m "feat: configurable player gestures and pinch resize"`

### Task 5: Animation layer

**Files:**
- Create: `app/src/main/java/com/theioihub/ftuber/ui/theme/MotionSpec.kt`, `app/src/main/java/com/theioihub/ftuber/ui/common/GestureIndicator.kt`
- Modify: `player/.../PlayerSettingsSheet.kt`, `player/.../VideoPlayer.kt`, `app/.../navigation/AppNavHost.kt`
- Test: `app/src/test/java/com/theioihub/ftuber/ui/theme/MotionSpecTest.kt`

**Interfaces:**
- Consumes: existing `AnimatedVisibility`/skeleton composables from Step 1/2.
- Produces: `object MotionSpec { const val CONTROL_FADE_MS: Int = 300; const val SHEET_ENTER_MS: Int = 250; const val GESTURE_INDICATOR_MS: Int = 600; const val TAB_TRANSITION_MS: Int = 200 }`; pure test pins exact values.
- Apply to player controls auto-hide (already 3 s), bottom-sheet drag handle, gesture indicators, and tab transitions. No new animation library; Compose only.

- [ ] **Step 1: Write failing test**

`motionSpec_valuesArePinned` asserts the four exact integers.

- [ ] **Step 2: Run to verify failure**

Run: `./gradlew.bat :app:testDebugUnitTest --tests '*MotionSpecTest*' --no-daemon`. Expected: FAIL with unresolved `MotionSpec`.

- [ ] **Step 3: Implement and apply**

Use `tween`/`spring` with the pinned durations; keep accessibility: respect `MotionSpec` only when system animations are enabled is out of scope — do not add a system setting.

- [ ] **Step 4: Run tests and device QA**

Run: `./gradlew.bat :app:test :player:test ktlintCheck assembleDebug --no-daemon`; install; visually compare sheet/controls/tab transitions with the recon screenshots and record results.

- [ ] **Step 5: Commit**

`git commit -m "feat: pinned animation durations and gesture indicators"`

### Task 6: Profile utility rows and data-safety screen

**Files:**
- Modify: `app/src/main/java/com/theioihub/ftuber/ui/account/ProfileScreen.kt`, `SettingsRows.kt`
- Modify: `app/src/main/java/com/theioihub/ftuber/ui/settings/DataSafetyScreen.kt` (created in Task 2)
- Test: `app/src/test/java/com/theioihub/ftuber/ui/account/ProfileRowsTest.kt`

**Interfaces:**
- Consumes: `SettingRow`, `SettingsViewModel`, share intents.
- Produces: real rows `Поділитися` (Android `ACTION_SEND` with app name only) and `Заява про безпеку даних` (local screen describing encrypted token store and read-only access); unavailable rows `Оцініть нас`, `Підпишіться на нас`, `Зв'язатися з розробником`, `Перевірити оновлення` with `Недоступно`.

- [ ] **Step 1: Write failing test**

`profileRows_shareAndSafetyRealOthersUnavailable` pins the row names and enabled flags.

- [ ] **Step 2: Run to verify failure**

Run: `./gradlew.bat :app:testDebugUnitTest --tests '*ProfileRowsTest*' --no-daemon`. Expected: FAIL.

- [ ] **Step 3: Implement rows and screen**

No invented URLs/emails; share sheet contains no user data.

- [ ] **Step 4: Run tests**

Run: `./gradlew.bat :app:test ktlintCheck assembleDebug --no-daemon`. Expected: PASS.

- [ ] **Step 5: Commit**

`git commit -m "feat: profile utility rows with honest availability"`

### Task 7: Final Step 3 verification and comparison

**Files:**
- Modify: `TASKS.md` with Step 3 device results, differences vs `recon/03…09`, and remaining limitations.
- No product code.

**Interfaces:**
- Consumes: Tasks 1–6 on `P7WKDESW5PKZONVK`.

- [ ] **Step 1: Run full verification**

Run: `./gradlew.bat test ktlintCheck assembleDebug assembleRelease --no-daemon`; install debug APK.

- [ ] **Step 2: Device comparison**

Open all six Settings sections, player gear sheet, audio/quality selectors, double-tap seek, brightness/volume swipes (both configurations), pinch modes, Back from fullscreen, tab transitions. Record each result and any diff vs recon screenshots.

- [ ] **Step 3: Close out**

Update `TASKS.md` with redacted evidence only, commit, then hand off to the final whole-branch review.

- [ ] **Step 4: Commit**

`git commit -m "docs: Step 3 device QA and limitations"`

---

**Self-review:** every Step 3 design requirement maps to a task: six Settings sections (2), player sheet groups + reused selectors (3), gestures incl. pinch/sides/edge safety (4), animations (5), profile utility rows (6), device comparison (7), persistence + read-only clear actions (1). The five Review Focus inputs each have a named test. Deferred from earlier steps (watch-history table, 3× hold, cast, subtitles, downloads, real PiP) remain out of scope and are shown as `Недоступно`.
