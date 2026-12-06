# Player Fullscreen / Landscape / Gestures Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Make watch-player fullscreen/landscape playback edge-to-edge with working brightness/volume/pinch gestures and correctly placed menu controls.

**Architecture:** Rewrite the watch player surface into three layers: `PlayerView` (video) + `PlayerGestureOverlay` (touch/gestures) + `PlayerControls` (anchored bars only). Keep window immersive ownership in `WatchScreen`. Preserve existing stream/settings/sheet behavior.

**Tech Stack:** Kotlin, Jetpack Compose, Media3 ExoPlayer/PlayerView, Android WindowInsetsController/WindowCompat, JUnit4 (player unit tests), Gradle (`gradlew.bat`).

**Spec:** `docs/superpowers/specs/2026-12-06-player-fullscreen-landscape-gestures-design.md`

## Global Constraints

- Do not discard or overwrite unrelated pre-existing dirty worktree changes; they already exist in `VideoPlayer.kt` and `WatchScreen.kt` and many other files. Only stage/commit files for this task.
- Keep `VideoPlayer(...)` API source-compatible for `WatchScreen` and existing tests.
- No stream extraction/network/repository behavior changes.
- No Shorts player rewrite.
- Immersive system-bar/cutout behavior is owned by `WatchScreen` window effect, not by player internals.
- Gestures must not block control button taps; control bars must not block gestures in empty/fullscreen areas.
- Fullscreen must hide status+navigation bars and fill screen (no avoidable cutout/system-bar gap).

## Review Focus

- Single tap on empty area toggles/refreshes controls, but single tap on a control button triggers the button (no double-handling).
- Brightness/volume vertical drags work in fullscreen landscape when controls are visible and when hidden.
- Pinch changes resize mode (`FIT`/`FILL`/`ZOOM`) and video can actually fill screen (ZOOM) without black bars from system insets.
- System bars stay hidden after rotation/config change into landscape fullscreen and are restored on exit/back.
- Existing dirty local changes in `VideoPlayer.kt` / `WatchScreen.kt` are preserved (not reverted) while adding this fix.

---

### Task 1: Harden watch fullscreen window behavior

**Files:**
- Modify: `app/src/main/java/com/theioihub/ftuber/ui/watch/WatchScreen.kt`
- Test: manual/device verification (no existing unit test for window insets)

**Interfaces:**
- Consumes: existing `WatchWindowEffect(isFullscreen, isLandscape)` and `isFullscreen` state.
- Produces: reliable immersive fullscreen (hidden status+navigation bars, cutout short edges, edge-to-edge video container).

- [ ] **Step 1: Inspect existing local diff before editing**

Run: `git diff -- app/src/main/java/com/theioihub/ftuber/ui/watch/WatchScreen.kt`
Expected: shows pre-existing local immersive/cutout changes; keep them.

- [ ] **Step 2: Rewrite `WatchWindowEffect` to re-apply immersive mode robustly**

In `WatchScreen.kt`, keep the function signature but make it:
- obtain `window` via `view.context.findActivity()?.window ?: return@DisposableEffect`;
- set `WindowCompat.setDecorFitsSystemWindows(window, !isFullscreen)`;
- set cutout mode (`SHORT_EDGES` when fullscreen, else default);
- when fullscreen: `controller.hide(WindowInsetsCompat.Type.systemBars())`, `controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE`;
- when not fullscreen: `controller.show(WindowInsetsCompat.Type.systemBars())`;
- onDispose restore bars + decorFitsSystemWindows true + default cutout.
- keep effect keys `(isFullscreen, isLandscape)`.

Code shape (exact values/names to keep):

```kotlin
@Composable
private fun WatchWindowEffect(isFullscreen: Boolean, isLandscape: Boolean) {
    val view = LocalView.current
    DisposableEffect(isFullscreen, isLandscape) {
        val window = view.context.findActivity()?.window
        if (window != null) {
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            WindowCompat.setDecorFitsSystemWindows(window, !isFullscreen)
            @Suppress("DEPRECATION")
            window.attributes = window.attributes.also {
                it.layoutInDisplayCutoutMode =
                    if (isFullscreen) WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                    else WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT
            }
            if (isFullscreen) {
                controller.hide(WindowInsetsCompat.Type.systemBars())
                controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            } else {
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
        onDispose {
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, window.decorView)
                controller.show(WindowInsetsCompat.Type.systemBars())
                WindowCompat.setDecorFitsSystemWindows(window, true)
                @Suppress("DEPRECATION")
                window.attributes = window.attributes.also {
                    it.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT
                }
            }
        }
    }
}
```

- [ ] **Step 3: Ensure player container is truly edge-to-edge in fullscreen**

In `WatchScreen.kt`, keep:
- content modifier uses `statusBarsPadding()` only when not fullscreen.
- player box is `Modifier.fillMaxSize()` when fullscreen, else `fillMaxWidth().aspectRatio(16f/9f)`.
Do not add extra padding around the player in fullscreen.

- [ ] **Step 4: Build app module**

Run: `./gradlew.bat :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/com/theioihub/ftuber/ui/watch/WatchScreen.kt
git commit -m "fix(watch): harden immersive fullscreen window handling"
```

Note: if this file contains unrelated pre-existing local changes, warn the user before committing; do not discard them.

### Task 2: Rewrite controls layout so it does not block gestures

**Files:**
- Modify: `player/src/main/java/com/theioihub/ftuber/player/PlayerControls.kt`
- Test: `player/src/test/java/com/theioihub/ftuber/player/PlayerControlsTest.kt`

**Interfaces:**
- Consumes: existing `PlayerControls(...)` params (`isPlaying, positionMs, durationMs, isFullscreen, onBack, onTogglePlay, onRewind, onForward, onSeekTo, onToggleFullscreen, onOpenAudioTracks, onOpenQuality, onOpenSettings, modifier`).
- Produces: same API, but layout is anchored bars (top/center/bottom) that do not cover empty space with intercepting structure.

- [ ] **Step 1: Write/update failing tests for layout contract (if practical)**

If Compose UI tests are not present for layout, add/keep a small JVM/compose test only for stable behavior. Otherwise rely on existing `PlayerControlsTest` and add a source-structure assertion only if the project already uses that pattern. Do not invent a new test harness.

- [ ] **Step 2: Run existing controls tests**

Run: `./gradlew.bat :player:testDebugUnitTest --tests com.theioihub.ftuber.player.PlayerControlsTest`
Expected: PASS before refactor (baseline).

- [ ] **Step 3: Rewrite `PlayerControls` to anchored Box layout**

Replace the root `Column(modifier = modifier.fillMaxWidth())` with:

```kotlin
Box(modifier = modifier.fillMaxSize()) {
    // top bar
    Row(modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth().background(BarBackground).padding(horizontal = 4.dp), ...) { /* back, pip label, audio, quality, settings */ }

    // center controls
    Row(modifier = Modifier.align(Alignment.Center).fillMaxWidth(), horizontalArrangement = Arrangement.Center, ...) { /* rewind, play/pause, forward */ }

    // bottom bar
    Column(modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(BarBackground).padding(horizontal = 12.dp)) { /* slider, time row, fullscreen */ }
}
```

Rules:
- No full-height middle spacer row that blocks touches.
- Keep existing callbacks, icons, content descriptions, accent colors.
- Keep `Modifier` param applied to root Box.
- Keep labels/icons as before.

- [ ] **Step 4: Run controls tests**

Run: `./gradlew.bat :player:testDebugUnitTest --tests com.theioihub.ftuber.player.PlayerControlsTest`
Expected: PASS

- [ ] **Step 5: Commit**

```bash
git add player/src/main/java/com/theioihub/ftuber/player/PlayerControls.kt player/src/test/java/com/theioihub/ftuber/player/PlayerControlsTest.kt
git commit -m "refactor(player): anchor controls without blocking gestures"
```

### Task 3: Make gestures own taps/drags correctly over video

**Files:**
- Modify: `player/src/main/java/com/theioihub/ftuber/player/PlayerGestureOverlay.kt`
- Modify: `player/src/main/java/com/theioihub/ftuber/player/PlayerGestures.kt` (only if needed)
- Test: `player/src/test/java/com/theioihub/ftuber/player/PlayerGesturesTest.kt`

**Interfaces:**
- Consumes: existing `PlayerGestureOverlay(...)` API.
- Produces: same API; tap toggles controls via `onInteract`/single tap callback behavior expected by `VideoPlayer`; drag/pinch work in fullscreen.

- [ ] **Step 1: Add/adjust failing gesture-math tests only for changed pure logic**

If no pure-logic change is needed, do not add fake tests. Keep existing `PlayerGesturesTest` green.

- [ ] **Step 2: Run gesture tests (baseline)**

Run: `./gradlew.bat :player:testDebugUnitTest --tests com.theioihub.ftuber.player.PlayerGesturesTest`
Expected: PASS

- [ ] **Step 3: Update overlay tap behavior**

In `PlayerGestureOverlay.kt`:
- Keep double-tap seek.
- Single tap should call `onInteract()` (already does) so the player can toggle controls visibility.
- Keep drag/pinch slop handling (consume only after slop). Do not consume edge-start gestures.

Concrete change: expose no new required params. Keep existing signature.

- [ ] **Step 4: Ensure brightness/volume/pinch apply in fullscreen only (same rule) but are not blocked by layout**

No logic change needed if Task 4 places layers correctly; verify the overlay still checks `isFullscreen` for brightness/volume/pinch and minimize only when not fullscreen.

- [ ] **Step 5: Run gesture tests**

Run: `./gradlew.bat :player:testDebugUnitTest --tests com.theioihub.ftuber.player.PlayerGesturesTest`
Expected: PASS

- [ ] **Step 6: Commit**

```bash
git add player/src/main/java/com/theioihub/ftuber/player/PlayerGestureOverlay.kt player/src/main/java/com/theioihub/ftuber/player/PlayerGestures.kt player/src/test/java/com/theioihub/ftuber/player/PlayerGesturesTest.kt
git commit -m "fix(player): make fullscreen gestures reliable"
```

### Task 4: Recompose VideoPlayer layers and fullscreen fill behavior

**Files:**
- Modify: `player/src/main/java/com/theioihub/ftuber/player/VideoPlayer.kt`
- Test: `player/src/test/java/com/theioihub/ftuber/player/PlayerControlsTest.kt`, `player/src/test/java/com/theioihub/ftuber/player/PlayerGesturesTest.kt`

**Interfaces:**
- Consumes: `PlayerControls` anchored-box layout (Task 2), `PlayerGestureOverlay` behavior (Task 3), existing `VideoPlayer` API.
- Produces: correct z-order/layering and fullscreen fill behavior.

- [ ] **Step 1: Inspect existing local diff before editing**

Run: `git diff -- player/src/main/java/com/theioihub/ftuber/player/VideoPlayer.kt`
Expected: shows pre-existing local touch/cutout changes; preserve them where compatible.

- [ ] **Step 2: Reorder layers**

In `VideoPlayer.kt` Box:
1. `AndroidView(PlayerView)` (video)
2. `PlayerGestureOverlay(...)` (full size)
3. `AnimatedVisibility(visible = controlsVisible) { PlayerControls(...) }`

This makes gesture overlay receive empty-area touches; controls bars remain on top for button clicks.

- [ ] **Step 3: Make controls toggle on tap**

Update overlay callback wiring:
- pass `onInteract = { interactionTick += 1; controlsVisible = !controlsVisible }` for single tap behavior OR keep `interactionTick` increment and toggle in one place.
- keep auto-hide timeout: after interaction, show controls then hide after 3s.

Use one clear rule:
- single tap on video area toggles controls visibility and resets timer.
- any gesture/seek/brightness/volume also resets timer.

Implement by giving `PlayerGestureOverlay` a tap callback that toggles:

```kotlin
onInteract = {
    controlsVisible = !controlsVisible
    interactionTick += 1
}
```

(and keep gesture actions also bumping interactionTick).

- [ ] **Step 4: Fullscreen fill mode default**

To satisfy "fill screen completely": when entering fullscreen for a video and screen mode is default FIT, set to `ZOOM` (or use `ZOOM` as initial default for watch player). Prefer minimal-risk rule:

```kotlin
LaunchedEffect(isFullscreen, videoKey) {
    if (isFullscreen && videoSettings.screenMode == ScreenMode.FIT.ordinal) {
        videoSettings = videoSettings.copy(screenMode = ScreenMode.ZOOM.ordinal)
    }
}
```

If this conflicts with an explicit user selection, guard with a "userSelectedScreenMode" flag. If adding flag, keep it local per videoKey.

- [ ] **Step 5: Safe insets for controls only**

Pass controls modifier as:
- fullscreen: `Modifier.fillMaxSize().displayCutoutPadding()`
- normal: `Modifier.fillMaxSize()`

Do not apply cutout padding to `PlayerView` or gesture overlay.

- [ ] **Step 6: Run player unit tests**

Run: `./gradlew.bat :player:testDebugUnitTest`
Expected: PASS

- [ ] **Step 7: Commit**

```bash
git add player/src/main/java/com/theioihub/ftuber/player/VideoPlayer.kt
git commit -m "fix(player): rewrite fullscreen controls and gesture layering"
```

Note: if this file contains unrelated pre-existing local changes, warn the user before committing; do not discard them.

### Task 5: Device verification and final checks

**Files:**
- No new files required (unless small test fix)

**Interfaces:**
- Consumes: Tasks 1-4.
- Produces: verified debug build on connected phone.

- [ ] **Step 1: Run focused tests**

Run: `./gradlew.bat :player:testDebugUnitTest`
Expected: PASS

- [ ] **Step 2: Compile app**

Run: `./gradlew.bat :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL

- [ ] **Step 3: Install debug build on connected device**

Run: `./gradlew.bat :app:installDebug`
Expected: BUILD SUCCESSFUL, app installed.

- [ ] **Step 4: Manual verification on phone**

Check:
- Open a video, rotate to landscape: status/navigation bars hidden, video fills screen.
- Swipe up/down left side: brightness changes.
- Swipe up/down right side: volume changes.
- Pinch: resize mode changes and ZOOM fills screen.
- Double-tap left/right: seek works.
- Tap: controls show/hide.
- Buttons (back, audio, quality, settings, play/pause, seek, fullscreen) work.

- [ ] **Step 5: Commit any final task-only fix**

```bash
git add <task files>
git commit -m "fix(player): polish fullscreen landscape playback"
```
