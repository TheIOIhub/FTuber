# FTuber Step 1 — Core (shell, Home, player, Shorts) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build a fresh, installable Android APK `TheIOIhub/FTuber` with a five-tab shell, a Ukrainian-first Home feed, an ad-free InnerTube-powered player, and a full-screen Shorts pager — no code or assets from `G:\NewTubeV2` or GreenTuber.

**Architecture:** Four Gradle modules: `:domain` (pure Kotlin models + repository interfaces), `:data` (OkHttp InnerTube transport, tolerant JSON parser, Room v1, DataStore, Hilt bindings), `:player` (Media3 host, custom Compose controls, pure gesture utilities), `:app` (Compose UI, Navigation, ViewModels, theme). Domain interfaces are the only seams; later Steps 2/3 add implementations against them without touching Step 1 screens.

**Tech Stack:** Kotlin 2.0.20, Gradle 8.7 wrapper, AGP 8.6.1, Compose compiler 2.0.20, Hilt 2.51.1 + KSP 2.0.20-1.0.25, Media3 1.4.1, Room 2.6.1, OkHttp 4.12.0, Coil 2.6.0, org.json 20240303, Coroutines/Flow.

**Spec:** `docs/superpowers/specs/2026-11-28-ftuber-design.md` (reading it is part of every task).

## Global Constraints

- Repo: `TheIOIhub/FTuber`, created public with MIT license; first commit is the approved design doc plus these planning docs.
- **Never** read, import, copy, or adapt any file from `G:\NewTubeV2` or from the GreenTuber APK. Recon screenshots in `recon/` are allowed as visual reference only.
- JDK 17; `ANDROID_HOME=C:\Android\Sdk`; no global Gradle — use `gradlew.bat`.
- `compileSdk = 35`, `targetSdk = 35`, `minSdk = 24`; installed platforms 34/35, build-tools 34/35.
- All user-facing strings Ukrainian by default (`values/strings.xml` = uk) with English fallback; brand "FTuber", own green accent, dark theme default.
- Content comes only from YouTube `youtubei/v1` endpoints with bundled client config; no third-party backend, no ads, no Invidious.
- Auth (device-code OAuth) is Step 2 — Step 1 must not contain token storage or sign-in UI.
- PiP, cast, subtitles, downloads, comments, real history UI are marked `Недоступно` or absent; no fake toggles.
- QA device: `P7WKDESW5PKZONVK` (TCL 6102H, Android 12). Each task that changes UI ends with `adb install -r` and a device check.

## Review Focus

The spec is silent on these inputs; each must be pinned by the named test in the owning task:

1. **Mixed renderer payloads** (ads, unknown renderers, missing `videoId`) in a `browse` response → parser skips them and still returns valid videos. Test: `parseHome_skipsUnknownAndAdRenderers` (Task 3).
2. **HTTP 403 on a `googlevideo.com` stream URL** → repository refetches `player` once and returns a fresh URL instead of handing a dead URL to the player. Test: `videoDetails_refetchesPlayerAfter403` (Task 4).
3. **Swipe starting in a system edge during fullscreen** → gesture utility does not consume it and never signals minimize. Test: `edgeSwipe_isNotConsumed_andNeverMinimizes` (Task 6).
4. **Shorts continuation page repeats already-seen ids** → merge deduplicates by id and the pager does not dead-end. Test: `mergeShortsPages_dedupesById` (Task 9).
5. **Playback position across process restart** → DataStore round-trips the value and `get()` returns it after recreation. Test: `playbackPosition_survivesRecreation` (Task 5).

---

### Task 1: Repository, Gradle skeleton, modules, Hilt smoke

**Files:**
- Create: `settings.gradle.kts`, `build.gradle.kts`, `gradle.properties`, `gradle/libs.versions.toml`, `gradle/wrapper/*`, `local.properties` (local, gitignored)
- Create: `domain/build.gradle.kts`, `data/build.gradle.kts`, `player/build.gradle.kts`, `app/build.gradle.kts`
- Create: `app/src/main/AndroidManifest.xml`, `app/src/main/java/com/theioihub/ftuber/FTuberApp.kt`, `app/src/main/java/com/theioihub/ftuber/MainActivity.kt`
- Create: `domain/src/test/java/com/theioihub/ftuber/domain/SmokeTest.kt`
- Modify: `.gitignore`, `README.md`

**Interfaces:**
- Produces: Gradle modules `:domain :data :player :app`; `FTuberApp : Application` annotated `@HiltAndroidApp`; `MainActivity : ComponentActivity` annotated `@AndroidEntryPoint`; version catalog aliases `agp`, `kotlin`, `ksp`, `compose-compiler`, `hilt`, `hilt-navigation-compose`, `media3-exoplayer`, `room-runtime`, `room-ktx`, `okhttp`, `org-json`, `coil-compose`.
- Consumes: nothing (first task).

- [ ] **Step 1: Create the GitHub repo and clone it locally**

Run in `G:\FTuber`: `git init`, then stage the approved `docs/` tree and commit it, then `gh repo create TheIOIhub/FTuber --public --source=. --remote=origin --push`.
Expected: repo exists at `https://github.com/TheIOIhub/FTuber`, `origin` points at it, the design doc and this plan are pushed. Work continues in `G:\FTuber`. If `gh` reports the name taken, stop and ask the owner.

- [ ] **Step 2: Generate the Gradle wrapper with Gradle 8.7 and pin all versions in `gradle/libs.versions.toml`**

Use a freshly downloaded Gradle 8.7 distribution to run `gradle wrapper --gradle-version 8.7` — do **not** copy wrapper files from `G:\NewTubeV2`. Pin the versions from Tech Stack verbatim in the catalog. Expected: `gradlew.bat` and `gradle/wrapper/gradle-wrapper.jar` exist; no dependency on a global `gradle`.

- [ ] **Step 3: Write `settings.gradle.kts` and the four `build.gradle.kts` files**

`settings.gradle.kts` includes `:domain`, `:data`, `:player`, `:app` and declares `pluginManagement`/`dependencyResolutionManagement` with `google()` + `mavenCentral()`. `domain` is `java-library` (pure Kotlin); `data`, `player`, `app` are Android modules using the catalog versions and KSP for Hilt/Room. Expected: `./gradlew.bat projects` lists all four modules.

- [ ] **Step 4: Write the failing smoke test**

`SmokeTest.kt`: `class SmokeTest { @Test fun modulesAreConfigured() { assertTrue(true) } }` — this deliberately passes once compilation works; its purpose is to prove the JVM test task is wired.

- [ ] **Step 5: Run verification**

Run: `./gradlew.bat :domain:test ktlintCheck assembleDebug --no-daemon`
Expected: BUILD SUCCESSFUL; `app-debug.apk` exists; debug app installs with `adb install -r app/build/outputs/apk/debug/app-debug.apk` and shows a blank `FTuber` screen on `P7WKDESW5PKZONVK`.

- [ ] **Step 6: Commit**

```bash
git add .
git commit -m "chore: scaffold FTuber Gradle modules and Hilt shell"
```

### Task 2: Domain models, repository contracts, Ukrainian formatters

**Files:**
- Create: `domain/src/main/java/com/theioihub/ftuber/domain/model/Video.kt`, `Short.kt`, `VideoDetails.kt`, `PlaybackSource.kt`, `FeedPage.kt`, `HomeCategory.kt`
- Create: `domain/src/main/java/com/theioihub/ftuber/domain/repository/VideoRepository.kt`, `PlaybackPositionRepository.kt`
- Create: `domain/src/main/java/com/theioihub/ftuber/domain/util/Formatters.kt`
- Test: `domain/src/test/java/com/theioihub/ftuber/domain/util/FormattersTest.kt`

**Interfaces:**
- Consumes: module `:domain` from Task 1.
- Produces: `Video(id, title, channelId, channelName, channelAvatarUrl, durationMillis, viewCountText, publishedText, isLive, thumbnailUrl)`; `Short(id, title, channelName, thumbnailUrl, durationMillis)`; `VideoDetails(video, description, streams: List<PlaybackSource>, related: List<Video>)`; `sealed interface PlaybackSource` with `Progressive(url, mimeType, height)`, `Merged(videoUrl, audioTracks: List<AudioTrack>, height)`, `Hls(url)`; `data class AudioTrack(url, languageCode: String?, label: String?, mimeType, bitrate: Int?)`; `FeedPage(items: List<Video>, continuation: String?)`; `ShortsPage(items: List<Short>, continuation: String?)`; `enum class HomeCategory { FOR_YOU, MUSIC, GAMING, MOVIES, SPORTS, NEWS, TECHNOLOGY }`.
- Produces: `VideoRepository.home(category: HomeCategory, continuation: String?): Result<FeedPage>`, `.shorts(continuation: String?): Result<ShortsPage>`, `.videoDetails(videoId: String, maxHeight: Int?): Result<VideoDetails>`; `PlaybackPositionRepository.get(videoId: String): Long`, `.save(videoId: String, positionMs: Long)`.
- Produces: `Formatters.views(count: Long): String`, `Formatters.duration(millis: Long): String`, `Formatters.audioTrackLabel(track: AudioTrack): String` (Ukrainian label; fall back to `Невідома доріжка` when no language/label).
- All `suspend` where they touch I/O; interfaces only, no implementations yet.

- [ ] **Step 1: Write the failing formatter tests**

`FormattersTest.kt`: `views(3400) == "3,4 тисячі"`, `views(1_200_000) == "1,2 млн"`, `views(999) == "999"`, `duration(3_721_000) == "1:02:01"`, `duration(0) == "0:00"`, negative input returns `"0:00"`, `audioTrackLabel` prefers the track label, then a Ukrainian language name for known codes, then `Невідома доріжка`.

- [ ] **Step 2: Run them to see them fail**

Run: `./gradlew.bat :domain:test --tests '*FormattersTest*' --no-daemon`
Expected: FAIL with unresolved reference `Formatters`.

- [ ] **Step 3: Implement models, interfaces and `Formatters`**

Use `Locale("uk")` for decimal separators; no Android classes in `:domain`. Keep `PlaybackSource` a sealed interface with exactly the three variants above.

- [ ] **Step 4: Run tests**

Run: `./gradlew.bat :domain:test ktlintCheck --no-daemon`
Expected: PASS, ktlint clean.

- [ ] **Step 5: Commit**

```bash
git add domain
git commit -m "feat: domain models, repository contracts and Ukrainian formatters"
```

### Task 3: InnerTube transport, bundled config, tolerant renderer parser

**Files:**
- Create: `data/src/main/java/com/theioihub/ftuber/data/network/ClientConfig.kt`, `InnerTubeClient.kt`, `UserAgent.kt`
- Create: `data/src/main/java/com/theioihub/ftuber/data/parser/RendererParser.kt`
- Test: `data/src/test/java/com/theioihub/ftuber/data/parser/RendererParserTest.kt`, fixtures under `data/src/test/resources/fixtures/`

**Interfaces:**
- Consumes: `FeedPage`, `ShortsPage`, `VideoDetails`, `PlaybackSource` from Task 2; `org.json:json:20240303`.
- Produces: `data class ClientConfig(val browseClient: String, val playerClient: String, val hl: String = "uk", val gl: String = "UA")` and `object BundledConfig { val default: ClientConfig }`.
- Produces: `class InnerTubeClient(private val http: OkHttpClient, private val config: ClientConfig)` with `suspend fun browse(browseId: String, continuation: String? = null): JSONObject` and `suspend fun player(videoId: String): JSONObject`; posts JSON context `{client: {clientName, clientVersion, hl, gl}}` to `https://www.youtube.com/youtubei/v1/{browse|player}` using the Task 2 UA constants derived from the bundled client.
- Produces: `object RendererParser` with `fun parseHome(json: JSONObject): FeedPage`, `fun parseShorts(json: JSONObject): ShortsPage`, `fun parseVideoDetails(json: JSONObject, maxHeight: Int? = null): VideoDetails`, `fun extractContinuation(json: JSONObject): String?`, `fun extractStreams(json: JSONObject, maxHeight: Int?): List<PlaybackSource>`.
- Parser rules: walk `contents` recursively; accept only `videoRenderer` / `reelItemRenderer` / `tileRenderer` nodes with a non-empty `videoId`; skip unknown/ad nodes; prefer `authorId` for `channelId`; map `approxDurationMs`/`lengthSeconds` to millis; `continuation` from `continuationItemRenderer`; `parseShorts` drops live items and clips outside 1–180 s; stream choice progressive → merged → HLS with `maxHeight` cap. For a merged source, keep **all** adaptive `audio/` formats as `AudioTrack`s (language from `audioTrack`/`languageCode`/`name`, url, mimeType, bitrate), not just one; for a progressive source the audio track list is empty.

- [ ] **Step 1: Write failing fixtures and tests**

Add `fixtures/browse_mixed.json` (two valid `videoRenderer`s, one ad node, one renderer without `videoId`, one unknown renderer, one `continuationItemRenderer`), `fixtures/shorts.json` (two `reelItemRenderer`s + continuation), `fixtures/player.json` (progressive + adaptive formats, including at least two `audio/` formats with different language codes). Tests: `parseHome_skipsUnknownAndAdRenderers` asserts exactly 2 items, ids preserved, continuation non-null; `parseShorts_readsReelItems`; `extractStreams_prefersProgressive_thenMerged_thenHls`; `extractStreams_honoursMaxHeight`; `extractStreams_collectsAllAudioTracks` asserts both language codes survive in the merged source.

- [ ] **Step 2: Run to verify failure**

Run: `./gradlew.bat :data:test --tests '*RendererParserTest*' --no-daemon`
Expected: FAIL with unresolved `RendererParser`.

- [ ] **Step 3: Implement `ClientConfig`, `BundledConfig`, `InnerTubeClient`, `RendererParser`**

Do not add Retrofit/Moshi; `InnerTubeClient` uses OkHttp + `org.json`. Keep every parser function pure and total (never throws on unexpected JSON — return empty page/list).

- [ ] **Step 4: Run tests**

Run: `./gradlew.bat :data:test ktlintCheck --no-daemon`
Expected: PASS; `parseHome_skipsUnknownAndAdRenderers` proves Review Focus #1.

- [ ] **Step 5: Commit**

```bash
git add data
git commit -m "feat: direct InnerTube transport and tolerant renderer parser"
```

### Task 4: `VideoRepositoryImpl` with 403 recovery

**Files:**
- Create: `data/src/main/java/com/theioihub/ftuber/data/repository/VideoRepositoryImpl.kt`
- Test: `data/src/test/java/com/theioihub/ftuber/data/repository/VideoRepositoryImplTest.kt`

**Interfaces:**
- Consumes: `VideoRepository` (Task 2), `InnerTubeClient` + `RendererParser` + `BundledConfig` (Task 3).
- Produces: `class VideoRepositoryImpl(private val client: InnerTubeClient, private val parser: RendererParser = RendererParser) : VideoRepository` with the three suspend methods from Task 2. `videoDetails` calls `client.player` again on `IOException`/403-style failure and retries once before returning `Result.failure`. Merged sources keep the parser's full `AudioTrack` list untouched — no endpoint or signature change for audio selection.
- Provide a constructor-injected `suspend fun invalidatePlayer(videoId: String)` seam for the retry test.

- [ ] **Step 1: Write the failing tests**

`VideoRepositoryImplTest.kt`: use a fake `InnerTubeClient` subclass returning fixture JSON; `home_mapsFixturesToFeedPage`, `shorts_mapsFixturesToShortsPage`, `videoDetails_refetchesPlayerAfter403` (fake throws `IOException("HTTP 403")` on first `player` call and returns `player.json` on second; assert two calls and a successful `Result`). Add `videoDetails_returnsFailureAfterSecond403`.

- [ ] **Step 2: Run to verify failure**

Run: `./gradlew.bat :data:test --tests '*VideoRepositoryImplTest*' --no-daemon`
Expected: FAIL with unresolved `VideoRepositoryImpl`.

- [ ] **Step 3: Implement the repository**

Map browse ids: `FOR_YOU` → `FEtrending`, `MUSIC` → `FEmusic_home`, others → their native browse ids; dedupe by video id; never persist signed stream URLs.

- [ ] **Step 4: Run tests**

Run: `./gradlew.bat :data:test --no-daemon`
Expected: PASS; the 403 test proves Review Focus #2.

- [ ] **Step 5: Commit**

```bash
git commit -m "feat: video repository with fresh-player 403 recovery"
```

### Task 5: Room v1 cache and DataStore playback positions

**Files:**
- Create: `data/src/main/java/com/theioihub/ftuber/data/db/FTuberDatabase.kt`, `entity/VideoEntity.kt`, `entity/FeedCacheEntity.kt`, `dao/VideoDao.kt`, `dao/FeedCacheDao.kt`
- Create: `data/src/main/java/com/theioihub/ftuber/data/datastore/PlaybackPositionRepositoryImpl.kt`, `SettingsDataStore.kt`
- Create: `data/src/main/java/com/theioihub/ftuber/data/di/DataModule.kt`, `DatabaseModule.kt`, `NetworkModule.kt`
- Test: `data/src/test/java/com/theioihub/ftuber/data/datastore/PlaybackPositionRepositoryImplTest.kt`, `data/src/androidTest/java/com/theioihub/ftuber/data/db/FeedCacheDaoTest.kt`

**Interfaces:**
- Consumes: `Video`, `PlaybackPositionRepository` (Task 2), Hilt/Room/OkHttp from the catalog.
- Produces: `FTuberDatabase` v1 with `videos` and `feed_cache`; `VideoDao.upsertAll(videos: List<Video>)`, `observeByKey(key: String): Flow<List<Video>>`; `FeedCacheDao.get(key: String): CachedFeed?`, `put(key: String, ids: List<String>, fetchedAt: Long)`.
- Produces: `PlaybackPositionRepositoryImpl(context: Context) : PlaybackPositionRepository` backed by DataStore `<videoId, positionMs>`; `SettingsDataStore` with `maxHeight: Flow<Int?>` default `null`.
- Hilt: `VideoRepository` → `VideoRepositoryImpl`, `PlaybackPositionRepository` → `PlaybackPositionRepositoryImpl`, `OkHttpClient` singleton.

- [ ] **Step 1: Write the failing tests**

JVM: `playbackPosition_survivesRecreation` — save `42_000L` for `id`, construct a second repository instance over the same DataStore test file, assert `get("id") == 42_000L` (Review Focus #5). Instrumented: `feedCache_returnsStoredIds` — insert via `put("home:FOR_YOU", listOf("a","b"), 0)`, assert `get(...)` ids equal.

- [ ] **Step 2: Run to verify failure**

Run: `./gradlew.bat :data:test --no-daemon`
Expected: FAIL with unresolved `PlaybackPositionRepositoryImpl`.

- [ ] **Step 3: Implement Room v1, DataStore and Hilt modules**

Room schema export on; no migrations in v1. Cache-first reads emit cached ids immediately, then replaced by network results (stale-while-revalidate indicator is a ViewModel state in Task 7).

- [ ] **Step 4: Run tests**

Run: `./gradlew.bat :data:test ktlintCheck --no-daemon` and `./gradlew.bat :data:connectedAndroidTest --no-daemon` on `P7WKDESW5PKZONVK`.
Expected: JVM PASS; instrumented `feedCache_returnsStoredIds` PASS.

- [ ] **Step 5: Commit**

```bash
git commit -m "feat: Room v1 cache, DataStore positions and Hilt bindings"
```

### Task 6: Media3 player host, custom controls, pure gesture utilities

**Files:**
- Create: `player/src/main/java/com/theioihub/ftuber/player/VideoPlayer.kt`, `PlayerControls.kt`, `PlayerGestures.kt`, `PlayerGestureOverlay.kt`
- Create: `player/src/main/AndroidManifest.xml` (if needed for the library)
- Test: `player/src/test/java/com/theioihub/ftuber/player/PlayerGesturesTest.kt`

**Interfaces:**
- Consumes: `PlaybackSource` (Task 2); Media3 1.4.1.
- Produces: `object PlayerGestures` with `fun isEdgeStart(x: Float, y: Float, width: Float, height: Float, edgeDp: Float = 48f): Boolean`, `fun seekTarget(tapX: Float, width: Float, currentMs: Long, durationMs: Long, stepMs: Long = 10_000L): Long`, `fun brightnessValue(current: Float, deltaY: Float, height: Float): Float` (clamped 0.05–1), `fun volumeDelta(deltaY: Float, height: Float, max: Float): Float`.
- Produces: `@Composable fun VideoPlayer(source: PlaybackSource, startPositionMs: Long, onPosition: (Long) -> Unit, onFullscreenChange: (Boolean) -> Unit, onMinimize: () -> Unit, maxHeight: Int? = null)`; `useController = false`, custom top bar (back, PiP `Недоступно`, **functional gear opening the audio-track selector**), center play/pause + ±10 s, bottom time/slider/fullscreen; controls auto-hide after 3 s.
- Produces: `@Composable fun AudioTrackSelector(tracks: List<AudioTrack>, selectedIndex: Int, onSelect: (Int) -> Unit)` and pure `fun selectAudioTrack(tracks: List<AudioTrack>, index: Int): AudioTrack?`. Selecting a track rebuilds the Media3 source with that track's `url`, restores the previous playback position and resumes; the chosen index lives only for the current video. Step 3's settings-sheet row must open this same selector.
- Rule: whenever `isFullscreen == true`, no gesture path may call `onMinimize`; Android Back exits fullscreen first.

- [ ] **Step 1: Write the failing gesture tests**

`PlayerGesturesTest.kt`: `edgeSwipe_isNotConsumed_andNeverMinimizes` asserts `isEdgeStart(12f, 600f, 1080f, 1920f) == true` and `isEdgeStart(540f, 600f, 1080f, 1920f) == false`; `seekTarget_leftThirdGoesBack_rightThirdGoesForward`; `brightnessValue_isClamped`; `volumeDelta_respectsMax`. The minimize rule is additionally pinned by an `onMinimize` spy assertion in a Compose test-free unit test of a `shouldMinimize(fullscreen: Boolean, edge: Boolean): Boolean` helper returning `false` for fullscreen in all cases. `AudioTrackSelectorTest.kt`: `selectAudioTrack_returnsRequestedTrack`, `selectAudioTrack_rejectsOutOfRangeIndex`; source rebuild + position restore is a device check in Step 4.

- [ ] **Step 2: Run to verify failure**

Run: `./gradlew.bat :player:test --no-daemon`
Expected: FAIL with unresolved `PlayerGestures`.

- [ ] **Step 3: Implement the gesture utilities, player host and controls**

Media3 `ExoPlayer` with `OkHttpDataSource.Factory` using the same UA as the InnerTube client; `DefaultHttpDataSource` fallback; `PlayerView` with `useController = false`; Compose controls overlay; `DisposableEffect` releases the player; `onPosition` save throttled to 1 s.

- [ ] **Step 4: Run tests**

Run: `./gradlew.bat :player:test ktlintCheck assembleDebug --no-daemon`
Expected: PASS; Review Focus #3 pinned by `edgeSwipe_isNotConsumed_andNeverMinimizes`; audio-track helper tests pass.

- [ ] **Step 5: Commit**

```bash
git commit -m "feat: custom Media3 player host and gesture utilities"
```

### Task 7: App shell, theme, Home feed

**Files:**
- Create: `app/src/main/java/com/theioihub/ftuber/navigation/AppNavHost.kt`, `ui/theme/Color.kt`, `Theme.kt`, `Type.kt`
- Create: `app/src/main/java/com/theioihub/ftuber/ui/common/UiState.kt`, `Feedback.kt`
- Create: `app/src/main/java/com/theioihub/ftuber/ui/home/HomeScreen.kt`, `HomeViewModel.kt`, `VideoCard.kt`
- Create: `app/src/main/res/values/strings.xml`, `values-night/colors.xml`, `values/ic_launcher.xml` (own vector)
- Test: `app/src/test/java/com/theioihub/ftuber/ui/home/HomeViewModelTest.kt`

**Interfaces:**
- Consumes: `HomeCategory`, `FeedPage`, `VideoRepository` (Tasks 2/4), `VideoCard` formatting from `Formatters`.
- Produces: `sealed interface UiState<out T> { Loading; Success(T, isRefreshing: Boolean); Error(Throwable) }`; `class HomeViewModel @Inject constructor(repo: VideoRepository) : ViewModel()` with `val state: StateFlow<UiState<FeedPage>>`, `fun select(category: HomeCategory)`, `fun refresh()`, `fun loadMore()`.
- Produces: `AppNavHost()` with routes `home`, `shorts`, `watch/{videoId}`, `music`, `subscriptions`, `profile` (last three are honest `Недоступно` placeholders in Step 1); bottom bar of five tabs, hidden on `watch`.
- Produces: `FTuberTheme` with green accent `0xFF35D07F`, dark default, own open-source serif font in `Type.kt`.

- [ ] **Step 1: Write the failing ViewModel tests**

`HomeViewModelTest.kt`: use `MainDispatcherRule` + fake `VideoRepository`; `initialLoad_emitsSuccessWithHomeVideos`, `selectCategory_reloadswithChosenCategory`, `refresh_setsIsRefreshingThenClears`, `errorMapsToUiStateError`; cache-first test asserts cached ids are emitted before fake network returns.

- [ ] **Step 2: Run to verify failure**

Run: `./gradlew.bat :app:test --tests '*HomeViewModelTest*' --no-daemon`
Expected: FAIL with unresolved `HomeViewModel`.

- [ ] **Step 3: Implement theme, common UI, nav host, Home screen and cards**

Home: brand top bar `FTuber`, bell/search icons shown but disabled, category chips in the order from `HomeCategory`, skeleton cards while loading, `VideoCard` with 36 dp avatar/duration/badge and `Formatters` text, Shorts shelf is a plain list in Step 1 (full pager in Task 9), error with Retry.

- [ ] **Step 4: Run tests and verify on device**

Run: `./gradlew.bat :app:test ktlintCheck assembleDebug --no-daemon`, then `adb install -r app/build/outputs/apk/debug/app-debug.apk`.
Expected: PASS; Home visibly resembles `recon/01-home.png` in layout (brand text differs by design), Ukrainian labels, no ads.

- [ ] **Step 5: Commit**

```bash
git commit -m "feat: app shell, Ukrainian theme and cache-first Home feed"
```

### Task 8: Watch screen and navigation wiring

**Files:**
- Create: `app/src/main/java/com/theioihub/ftuber/ui/watch/WatchScreen.kt`, `WatchViewModel.kt`
- Modify: `app/src/main/java/com/theioihub/ftuber/navigation/AppNavHost.kt`
- Test: `app/src/test/java/com/theioihub/ftuber/ui/watch/WatchViewModelTest.kt`

**Interfaces:**
- Consumes: `VideoDetails`, `VideoRepository.videoDetails`, `PlaybackPositionRepository`, `VideoPlayer` (Task 6).
- Produces: `class WatchViewModel @Inject constructor(repo: VideoRepository, positions: PlaybackPositionRepository) : ViewModel()` with `val state: StateFlow<UiState<VideoDetails>>`, `fun load(videoId: String)`, `fun retry()`, `fun savePosition(positionMs: Long)`; `WatchScreen(videoId: String, onBack: () -> Unit)`.

- [ ] **Step 1: Write the failing ViewModel tests**

`WatchViewModelTest.kt`: `load_mapsDetailsToSuccess`, `savePosition_persistsViaRepository`, `retry_refetchesAfterError`, `positionIsUsedAsStartPosition`.

- [ ] **Step 2: Run to verify failure**

Run: `./gradlew.bat :app:test --tests '*WatchViewModelTest*' --no-daemon`
Expected: FAIL with unresolved `WatchViewModel`.

- [ ] **Step 3: Implement Watch screen and wire navigation**

16:9 player at top, title/views/date, channel row, expandable description, related videos, comments button marked `Недоступно`; pass `startPositionMs` from `positions.get(videoId)`; fullscreen uses the same player instance; no swipe-to-minimize in fullscreen.

- [ ] **Step 4: Run tests and device playback check**

Run: `./gradlew.bat :app:test ktlintCheck assembleDebug --no-daemon`, install APK, open a video from Home, confirm playback without ads, double-tap seek, fullscreen brightness/volume swipes and Back-out of fullscreen. Record any difference in `TASKS.md`.

- [ ] **Step 5: Commit**

```bash
git commit -m "feat: watch screen with ad-free playback and resume position"
```

### Task 9: Shorts pager, dedupe, final Step 1 verification

**Files:**
- Create: `app/src/main/java/com/theioihub/ftuber/ui/shorts/ShortsScreen.kt`, `ShortsViewModel.kt`
- Create: `domain/src/main/java/com/theioihub/ftuber/domain/util/ShortsMerger.kt`
- Modify: `app/src/main/java/com/theioihub/ftuber/navigation/AppNavHost.kt`
- Test: `domain/src/test/java/com/theioihub/ftuber/domain/util/ShortsMergerTest.kt`, `app/src/test/java/com/theioihub/ftuber/ui/shorts/ShortsViewModelTest.kt`

**Interfaces:**
- Consumes: `Short`, `ShortsPage`, `VideoRepository.shorts`, `VideoPlayer`.
- Produces: `object ShortsMerger { fun merge(current: List<Short>, next: ShortsPage): List<Short> }` — append only ids not already present, preserving order.
- Produces: `class ShortsViewModel @Inject constructor(repo: VideoRepository) : ViewModel()` with `val state: StateFlow<UiState<List<Short>>>`, `fun load()`, `fun loadMore()`, `fun refresh()`; `ShortsScreen(initialVideoId: String? = null, onBack: () -> Unit)`.

- [ ] **Step 1: Write the failing tests**

`ShortsMergerTest.kt`: `mergeShortsPages_dedupesById` (current `[a,b]`, next `[b,c,d]` → `[a,b,c,d]`), `mergeShortsPages_keepsOrder`, `mergeShortsPages_handlesEmptyPage`. `ShortsViewModelTest.kt`: `load_emitsFirstPage`, `loadMore_appendsDedupedPage`, `refresh_reshuffles`.

- [ ] **Step 2: Run to verify failure**

Run: `./gradlew.bat :domain:test :app:test --tests '*ShortsMergerTest*' --no-daemon`
Expected: FAIL with unresolved `ShortsMerger`.

- [ ] **Step 3: Implement the merger, ViewModel and vertical pager**

One autoplaying clip per page, loop, lazy stream resolution via `videoDetails`, reuse one Media3 player across pages, refresh button, shelf tap opens the tab at `initialVideoId`; filter 1–180 s and non-live in the parser/repository path.

- [ ] **Step 4: Run full Step 1 verification**

Run: `./gradlew.bat test ktlintCheck assembleDebug assembleRelease --no-daemon` and `adb install -r app/build/outputs/apk/debug/app-debug.apk`.
Expected: all JVM tests PASS, ktlint clean, debug and minified release APK built; on device 15 consecutive Shorts swipes with no crash and no duplicate clip.

- [ ] **Step 5: Record Step 1 comparison and commit**

Write `TASKS.md` with the diff list against `recon/*.png` and the device QA results.
Then: `git add . && git commit -m "feat: full-screen Shorts pager and Step 1 device QA"`.

---

**Self-review done:** every spec requirement in §6.1–6.8 that belongs to Step 1 maps to a task above; Step 2 (auth/history/recommendations) and Step 3 (full settings/gestures/animations) are intentionally out of this plan and get their own plans after the Step 1 APK comparison. The five Review Focus inputs each have a named test. No task body contains full implementation code beyond test assertions and signatures.
