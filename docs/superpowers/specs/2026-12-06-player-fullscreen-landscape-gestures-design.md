# Player Fullscreen / Landscape / Gestures Rewrite (Watch)

## Intent

Fix and rewrite the watch video player surface responsible for landscape presentation, fullscreen, menu icon layout, and touch gestures. The current implementation hides gestures behind a full-screen controls layer and leaves fullscreen/video-fill behavior unreliable, which makes landscape playback awkward.

User-reported issues to solve:
- System status/navigation bars do not hide reliably in fullscreen.
- Menu icons are placed incorrectly in landscape/fullscreen.
- Gestures do not work: brightness, volume, and fill-screen (pinch resize) gestures.
- Video does not fill the screen completely (black bars/cutout gaps).

## Goals

- Fullscreen/landscape playback is edge-to-edge: no Android status bar, no navigation bar, no avoidable cutout gap.
- Video can fill the screen completely (zoom/fill resize mode) and the user can change mode by pinch gesture.
- Brightness (left side) and volume (right side) vertical gestures work in fullscreen.
- Double-tap seek keeps working.
- Controls remain usable in portrait and landscape/fullscreen; icons are positioned inside safe areas (cutout/navigation insets) and do not overlap badly.
- Existing player features keep working: play/pause, seek, rewind/forward, progress slider, quality selector, audio track selector, settings sheet, minimize/back behavior.

## Non-goals

- No changes to stream extraction, repository/network logic, or Media3 source selection logic.
- No Shorts player redesign (Shorts keeps its own player/overlay).
- No PiP implementation (label remains unavailable unless already implemented elsewhere).
- No unrelated refactors or cleanup of pre-existing dirty worktree changes.

## Constraints

- Current dirty worktree changes are unrelated user work; do not include them in commits for this task.
- Keep the `VideoPlayer` public API source-compatible for existing callers (`WatchScreen`, tests) unless a small signature change is required and all callers/tests are updated in the same task.
- Preserve existing tests where behavior is still valid; update/add tests for changed behavior.
- Android edge-to-edge/immersive behavior must be driven by `WatchScreen` window control (Activity window owner), not by player internals.

## Current Code (analyzed)

- `player/src/main/java/com/theioihub/ftuber/player/VideoPlayer.kt`
  - Hosts ExoPlayer + `PlayerView` (`useController=false`), auto-hide controls, sheets, resize mode.
  - Problem: `PlayerGestureOverlay` is rendered before `PlayerControls`; controls are full-size and intercept touches.
- `player/src/main/java/com/theioihub/ftuber/player/PlayerControls.kt`
  - Full-size `Column` layout (top row, center row with weight, bottom row). In fullscreen adds `displayCutoutPadding()` to whole controls.
  - Problem: occupies entire screen and blocks gesture layer; landscape icon placement is awkward.
- `player/src/main/java/com/theioihub/ftuber/player/PlayerGestureOverlay.kt`
  - Has needed gestures but is effectively blocked by controls; brightness/volume are fullscreen-only.
- `player/src/main/java/com/theioihub/ftuber/player/PlayerGestures.kt`
  - Pure gesture math/state; reusable. Keep and extend only if needed for tests.
- `app/src/main/java/com/theioihub/ftuber/ui/watch/WatchScreen.kt`
  - Owns fullscreen/window behavior (`WatchWindowEffect`) and forces fullscreen in landscape.
  - Problem: immersive handling needs to be more robust; layout must guarantee video fills screen.

## Chosen Approach

Rewrite the watch-player surface as three explicit layers with non-overlapping responsibilities:

1. **Video layer** (`PlayerView`) fills the whole box and uses selected resize mode.
2. **Gesture layer** (`PlayerGestureOverlay`) fills the whole box and owns drag/pinch/double-tap gestures; it consumes moves only after slop and does not block control button clicks.
3. **Controls layer** (`PlayerControls`) renders only top/center/bottom control bars anchored inside safe insets; it no longer covers the whole screen with an intercepting layout.

This is preferred over adding more flags to the current full-screen controls column because it fixes the root cause (touch interception/layout ownership) and makes landscape/fullscreen behavior testable and predictable.

## Design

### 1. Window / fullscreen ownership (`WatchScreen.kt`)

- Keep `isFullscreen` as screen-owned state.
- Landscape forces fullscreen; portrait restores normal page unless user explicitly toggled fullscreen.
- `WatchWindowEffect`:
  - `WindowCompat.setDecorFitsSystemWindows(window, !isFullscreen)`.
  - Hide/show `WindowInsetsCompat.Type.systemBars()` with `BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE` when fullscreen.
  - Set cutout mode to `SHORT_EDGES` in fullscreen, default otherwise.
  - Re-apply when `isFullscreen` or orientation/landscape changes.
  - On dispose always restore bars and default cutout/decor fits.
- Player container in fullscreen uses full available size with no status bar padding; video surface extends into cutout.

### 2. Player layout (`VideoPlayer.kt`)

- Layer order:
  1. `AndroidView(PlayerView)` - `Modifier.fillMaxSize()`.
  2. `PlayerGestureOverlay` - `Modifier.fillMaxSize()`, receives `onInteract`/seek/brightness/volume/mode/minimize callbacks.
  3. `AnimatedVisibility` controls - anchored bars, not a full-screen blocking column.
- Keep auto-hide timer (`interactionTick`, 3s). Any gesture/control interaction resets it.
- Keep screen mode state (`FIT/FILL/ZOOM`) and apply to `PlayerView.resizeMode`.
- Default behavior for fullscreen should avoid black bars: use `ZOOM` as the initial/normal fullscreen fill mode for watch playback (pinch can switch to FIT/FILL/ZOOM). If preserving existing persisted per-video mode is needed, default only when unset.
- Keep sheets (audio/quality/settings) behavior unchanged.

### 3. Controls rewrite (`PlayerControls.kt`)

- Replace full-screen `Column` with `Box(modifier = modifier.fillMaxSize())`:
  - Top bar aligned `TopCenter`: back, spacer/title area (PiP unavailable text can remain compact), audio, quality, settings.
  - Center controls aligned `Center`: rewind, play/pause, forward.
  - Bottom bar aligned `BottomCenter`: progress slider + time row + fullscreen toggle.
- Apply safe insets only to control bars (not to video): in fullscreen use display-cutout/system bar safe padding so icons stay reachable/visible in landscape; in normal mode keep existing visual spacing.
- Ensure controls do not paint an opaque full-screen blocker except bar backgrounds.
- Keep icon semantics/content descriptions and existing callbacks.

### 4. Gesture rewrite (`PlayerGestureOverlay.kt` / `PlayerGestures.kt`)

- Keep pure math in `PlayerGestures.kt`; add/adjust tests first where behavior changes.
- Overlay responsibilities:
  - Single tap: report interaction / toggle controls (via callback from player).
  - Double tap: seek left/right third.
  - Vertical drag in fullscreen: brightness on configured side, volume on other side.
  - Pinch in fullscreen: switch resize mode (`FIT`/`FILL`/`ZOOM`) and show indicator.
  - Swipe down when not fullscreen: minimize (existing rule) only when started outside edge and passed threshold.
- Never consume system-edge-start gestures.
- Consume pointer changes only after slop for drag/pinch; do not block taps on visible control buttons.
- Brightness/volume gestures require fullscreen (existing product rule) and must work when controls are visible because center area is not blocked.

### 5. Tests / verification

- Update/add JVM tests in `player/src/test`:
  - `PlayerGesturesTest` for any new/changed pure behavior (resize mode mapping, minimize/fullscreen rules as needed).
  - `PlayerControlsTest` / compose tests only where stable.
- Run:
  - `:player:testDebugUnitTest`
  - `:app:testDebugUnitTest` (or at least watch/player-related unit tests if full suite is heavy)
  - `:app:assembleDebug` if feasible.

## Risks

- Compose gesture precedence can regress taps on buttons; mitigate by anchoring controls as separate bars and keeping overlay consumption post-slop.
- Immersive mode can be reset by window focus/config changes; mitigate by re-applying on fullscreen/landscape effect keys.
- Existing dirty worktree includes `VideoPlayer.kt` / `WatchScreen.kt`; implementation must avoid clobbering unrelated user edits.

## Acceptance Criteria

- In landscape watch playback, video is fullscreen edge-to-edge with hidden status/navigation bars.
- No black system-bar/cutout gap is visible around the video in fullscreen.
- Brightness and volume vertical gestures work in fullscreen.
- Pinch changes screen fill mode and video can fill screen completely.
- Menu icons are visible and correctly placed in landscape/fullscreen without overlapping cutout/navigation areas.
- Existing play/pause/seek/quality/audio/settings controls still work.
