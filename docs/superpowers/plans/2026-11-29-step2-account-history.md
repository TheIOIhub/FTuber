# FTuber Step 2 — Google account, history and subscriptions Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add read-only Google sign-in to FTuber via the YouTube TV device-code flow, and use the Bearer token inside direct `youtubei/v1` calls to show the account's watch history, recommendations, subscriptions and notifications.

**Architecture:** Extend the existing four modules: `:domain` gains account models and repository contracts; `:data` gains the TV OAuth API, encrypted token store and account-aware InnerTube reads; `:app` gains the login flow, real Profile/Subscriptions/History/Notifications screens and the Акаунт settings section. No YouTube Data API, no third-party backend, no write endpoints — the token is only a Bearer header on `youtubei/v1`.

**Tech Stack:** Kotlin 2.0.20, Gradle 8.7, AGP 8.6.1, Compose 2.0.20, Hilt 2.51.1, Media3 1.4.1, Room 2.6.1, DataStore, `security-crypto` (EncryptedSharedPreferences), OkHttp 4.12.0, org.json 20240303.

**Spec:** `docs/superpowers/specs/2026-11-28-ftuber-design.md` (§6.4, §10.1, §11). The spec was approved together with the user's choice of public TV credentials; the live endpoint finding below is a controller ruling that refines §11.

## Global Constraints

- **Never** read, import, copy or adapt any file from `G:\NewTubeV2` or the GreenTuber APK; recon screenshots under `recon/` are visual reference only.
- Content and account data come only from YouTube `youtubei/v1` with bundled client config; no YouTube Data API, no third-party backend/proxy, no Invidious, no ads.
- Account features are **read-only**: never like, subscribe, delete, upload or modify anything on YouTube. Enforce by an explicit allow-list of read endpoints.
- No TV client credentials are secrets belonging to the user: they are public values from YouTube's TV JS. User access/refresh tokens must live only in `EncryptedSharedPreferences` on the device — never in git, logcat or tests.
- Ukrainian strings first with English fallback; brand FTuber; dark default with green accent.
- JDK 17; `ANDROID_HOME=C:\Android\Sdk`; Gradle wrapper only; `compileSdk=35`, `targetSdk=35`, `minSdk=24`; version-catalog aliases pinned (adding is fine, renaming is not).
- Step 1 screens keep compiling; no regression of player, Shorts or Home behavior.

### Live finding that binds this plan (controller, 2026-11-29)

The widely published TV client id/secret are:

- `client_id = 861556708454-d6dlm3lh05idd8npek18k6be8ba3oc68.apps.googleusercontent.com`
- `client_secret = SboVhoG9s0rNafixCSGGKXAT`
- obtained from the public `base-js` script referenced by `https://www.youtube.com/tv` when requested with `User-Agent: Mozilla/5.0 (ChromiumStylePlatform) Cobalt/Version`.

Measured live:
- `POST https://oauth2.googleapis.com/device/code` with `scope=youtube.readonly` → **403 `restricted_client`**. This route is forbidden.
- `POST https://www.youtube.com/o/oauth2/device/code` with JSON `{client_id, scope:"http://gdata.youtube.com https://www.googleapis.com/auth/youtube-paid-content", device_id:"<uuid>", device_model:"ytlr::"}` and the TV UA → **200** with `device_code`, `user_code`, `verification_url=https://www.google.com/device`, `interval=5`, `expires_in=1800`.

Ruling: implement the TV flow on `www.youtube.com/o/oauth2/*` with the TV UA and the measured scope. The scope is broader than `youtube.readonly`; enforce read-only behavior in code by allowing only `browse`/`next`/`player` reads. Record the narrower-scope attempt as a known limitation. The `base-js` URL rotates — keep credentials in a small replaceable config file, not scattered constants.

## Review Focus

These input classes are implied by the spec but no unit test alone exercises them; each is pinned in the owning task:

1. **User denies or cancels at `google.com/device`** (`access_denied`) → login screen shows a clear Ukrainian error and returns to sign-in with Retry. Test `pollLogin_mapsAccessDeniedToFailure` (Task 1).
2. **Polling returns `slow_down` / `authorization_pending` / `expired_token`** → interval is respected, pending keeps polling, expiry stops. Test `pollToken_handlesPendingSlowDownAndExpired` (Task 1).
3. **Access token expires mid-request** → silent refresh with a single shared mutex, then retry once; `invalid_grant` → `SignedOut`, not an infinite retry. Test `accessToken_refreshesOnceAndSignsOutOnInvalidGrant` (Task 2).
4. **Remote history/subscriptions payloads contain ads, unknown renderers or missing ids** → parser skips them and keeps continuations (test `parseAccountFeed_skipsUnknownRenderers`, Task 4), and remote rows are **never** written to Room (test `history_remoteSwitchDoesNotWriteLocalRows`, Task 5).
5. **Signed-out user opens History/Subscriptions or taps the bell** → honest `Недоступно`/sign-in prompt, no crash and no anonymous account request. Tests in ViewModels (Task 5).

---

### Task 1: TV OAuth API and device-code flow

**Files:**
- Create: `data/src/main/java/com/theioihub/ftuber/data/auth/TvClientCredentials.kt`, `YouTubeOAuthApi.kt`, `DeviceCodeResult.kt`
- Test: `data/src/test/java/com/theioihub/ftuber/data/auth/YouTubeOAuthApiTest.kt`

**Interfaces:**
- Consumes: OkHttp alias from Task 1 of Step 1; `BundledConfig`/`UserAgent` patterns for UA constants.
- Produces: `object TvClientCredentials { val clientId: String; val clientSecret: String; const val SCOPE: String; const val DEVICE_MODEL = "ytlr::"; const val USER_AGENT: String }` with the exact live values from Global Constraints.
- Produces: `data class DeviceCodeResult(deviceCode, userCode, verificationUrl, intervalSeconds: Long, expiresInSeconds: Long)`; `data class OAuthTokens(accessToken, refreshToken, expiresInSeconds: Long, scope: String?)`.
- Produces: `sealed interface TokenPoll { data class Pending(val intervalSeconds: Long): TokenPoll; data class Success(val tokens: OAuthTokens): TokenPoll; data class Failure(val error: Throwable): TokenPoll }`.
- Produces: `open class YouTubeOAuthApi` with `open suspend fun deviceCode(): Result<DeviceCodeResult>`, `open suspend fun pollToken(deviceCode: String): TokenPoll`, `open suspend fun refresh(refreshToken: String): Result<OAuthTokens>`, `open suspend fun revoke(accessToken: String): Result<Unit>`.
- `pollToken` maps `authorization_pending`/`slow_down` to `Pending`, `access_denied`/`expired_token` and unexpected JSON to `Failure`. Endpoints/payload/UA exactly as in Global Constraints.

- [ ] **Step 1: Write failing API tests**

`YouTubeOAuthApiTest.kt` using a fake OkHttp interceptor: `deviceCode_usesTvEndpointAndScope` asserts path `/o/oauth2/device/code`, TV UA, and the exact scope string; `pollToken_handlesPendingSlowDownAndExpired`; `pollToken_mapsAccessDeniedToFailure`; `refresh_sendsRefreshTokenGrant`; `revoke_usesTvRevokeEndpoint`.

- [ ] **Step 2: Run to verify failure**

Run: `./gradlew.bat :data:testDebugUnitTest --tests '*YouTubeOAuthApiTest*' --no-daemon` (Android `:data:test` rejects `--tests`). Expected: FAIL with unresolved `YouTubeOAuthApi`.

- [ ] **Step 3: Implement credentials config and API**

Use JSON bodies with `Content-Type: application/json`; no token values in logs. `deviceCode()` sends a UUID `device_id`.

- [ ] **Step 4: Run tests**

Run: `./gradlew.bat :data:test ktlintCheck --no-daemon`. Expected: PASS, including Review Focus #1/#2.

- [ ] **Step 5: Commit**

`git commit -m "feat: YouTube TV device-code OAuth API"`

### Task 2: Account state, encrypted token store and silent refresh

**Files:**
- Create: `domain/src/main/java/com/theioihub/ftuber/domain/model/Account.kt`, `domain/.../model/AccountState.kt`
- Create: `domain/src/main/java/com/theioihub/ftuber/domain/repository/AccountRepository.kt`
- Create: `data/src/main/java/com/theioihub/ftuber/data/auth/EncryptedTokenStore.kt`, `AccountRepositoryImpl.kt`
- Test: `data/src/test/java/com/theioihub/ftuber/data/auth/AccountRepositoryImplTest.kt`

**Interfaces:**
- Consumes: `YouTubeOAuthApi`, `OAuthTokens` from Task 1; `security-crypto` catalog alias.
- Produces: `data class Account(name: String?, email: String?, avatarUrl: String?)`; `sealed interface AccountState { data object SignedOut; data class SignedIn(val account: Account); data class Expired(val account: Account) }`.
- Produces: `interface AccountRepository { val state: Flow<AccountState>; suspend fun accessToken(): Result<String>; suspend fun completeLogin(deviceCode: String): Result<Account>; suspend fun signOut() }`.
- Produces: `interface TokenStore { suspend fun load(): StoredTokens?; suspend fun save(tokens: StoredTokens, account: Account?); suspend fun clear() }`; `class EncryptedTokenStore(context) : TokenStore` using `EncryptedSharedPreferences` named `ftuber_account`, keys `access_token/refresh_token/expires_at/account_json`; `data class StoredTokens(accessToken, refreshToken, expiresAtMillis)`.
- Produces: `class AccountRepositoryImpl(api: YouTubeOAuthApi, store: TokenStore) : AccountRepository`. `completeLogin` loops on `TokenPoll`, honoring `Pending.intervalSeconds`, and stores tokens + account on `Success`.
- `accessToken()` refreshes silently when within 60 s of expiry under a single `Mutex`; `invalid_grant` clears the store and emits `SignedOut`.

- [ ] **Step 1: Write failing repository tests**

`accessToken_refreshesOnceAndSignsOutOnInvalidGrant` (Review Focus #3), `accessToken_returnsCachedTokenWhenFresh`, `completeLogin_readsProfileFromAuthUserInfo`, `signOut_revokesAndClearsStore`, `coldStart_emitsStoredAccountOrSignedOut`. Use fake `YouTubeOAuthApi` and an in-memory token store interface.

- [ ] **Step 2: Run to verify failure**

Run: `./gradlew.bat :data:testDebugUnitTest --tests '*AccountRepositoryImplTest*' --no-daemon`. Expected: FAIL with unresolved `AccountRepositoryImpl`.

- [ ] **Step 3: Implement store and repository**

Profile lookup: `GET https://www.googleapis.com/oauth2/v3/userinfo` with the Bearer token is acceptable as an identity-only read (not content); if it fails, fall back to `Account(null, null, null)` and keep sign-in. Keep all writes on `ioDispatcher`.

- [ ] **Step 4: Run tests**

Run: `./gradlew.bat :data:test :domain:test ktlintCheck --no-daemon`. Expected: PASS.

- [ ] **Step 5: Commit**

`git commit -m "feat: encrypted account tokens and silent refresh"`

### Task 3: Login screen, Profile header and sign-out

**Files:**
- Create: `app/src/main/java/com/theioihub/ftuber/ui/account/LoginScreen.kt`, `LoginViewModel.kt`, `ProfileScreen.kt`, `ProfileViewModel.kt`
- Modify: `app/src/main/java/com/theioihub/ftuber/navigation/AppNavHost.kt`, `res/values/strings.xml`, `res/values-en/strings.xml`
- Test: `app/src/test/java/com/theioihub/ftuber/ui/account/LoginViewModelTest.kt`, `ProfileViewModelTest.kt`

**Interfaces:**
- Consumes: `AccountRepository`, `AccountState` (Task 2).
- Produces: `class LoginViewModel @Inject constructor(accounts: AccountRepository) : ViewModel()` with `val state: StateFlow<LoginUiState>`, `fun start()`, `fun retry()`, `fun cancel()`. `LoginUiState` carries code/userCode/verificationUrl/countdown/error.
- Produces: `class ProfileViewModel @Inject constructor(accounts: AccountRepository) : ViewModel()` with `val state: StateFlow<AccountState>` and `fun signOut()`.
- Routes: `login`, real `profile` replacing the Step 1 placeholder; Settings gets an Акаунт section with sign-in or name/email/sign-out.

- [ ] **Step 1: Write failing ViewModel tests**

`login_showsCodeAndPollsUntilSuccess`, `login_deniedShowsRetry`, `login_cancelStopsPolling`, `profile_signOutClearsState`, `profile_signedOutShowsSignInRow`.

- [ ] **Step 2: Run to verify failure**

Run: `./gradlew.bat :app:testDebugUnitTest --tests '*LoginViewModelTest*' --no-daemon`. Expected: FAIL with unresolved `LoginViewModel`.

- [ ] **Step 3: Implement screens and navigation**

UI shows `user_code`, a copy button, `google.com/device`, a countdown from `expiresInSeconds`, retry/cancel, Ukrainian + English strings; no code or token in logcat. Sign-out asks for confirmation.

- [ ] **Step 4: Run tests and device smoke**

Run: `./gradlew.bat :app:test ktlintCheck assembleDebug --no-daemon`, install on `P7WKDESW5PKZONVK`, verify the login screen renders and `cancel` works. **Do not complete a real sign-in yet** — that needs the owner at `google.com/device` (Task 6).

- [ ] **Step 5: Commit**

`git commit -m "feat: device-code login screen and profile sign-out"`

### Task 4: Bearer-aware InnerTube reads (history, subscriptions, notifications)

**Files:**
- Modify: `data/src/main/java/com/theioihub/ftuber/data/network/InnerTubeClient.kt`, `data/.../parser/RendererParser.kt`, `data/.../repository/VideoRepositoryImpl.kt`
- Modify: `domain/src/main/java/com/theioihub/ftuber/domain/repository/VideoRepository.kt`
- Test: `data/src/test/java/com/theioihub/ftuber/data/repository/AccountFeedsTest.kt`, parser fixtures

**Interfaces:**
- Consumes: `VideoRepository` (Step 1), `AccountRepository` from Task 2, `InnerTubeClient`, `RendererParser`. `VideoRepositoryImpl` gains `accounts: AccountRepository` in its constructor and obtains the Bearer token through `accounts.accessToken()`; no token is passed from UI.
- Produces: `suspend fun accountHistory(continuation: String? = null): Result<FeedPage>`, `.subscriptions(continuation: String? = null): Result<FeedPage>`, `.notifications(): Result<List<Video>>` on `VideoRepository`.
- Produces: `InnerTubeClient.browseAccount(browseId: String, accessToken: String, continuation: String? = null): JSONObject` using `TVHTML5` client context, `hl=uk&gl=UA`, and `Authorization: Bearer <token>`. **Only** `browse`/`next` read endpoints are used for account data.
- A failed `accounts.accessToken()` returns `Result.failure` **before** any network call.
- Produces: `RendererParser.parseAccountFeed(json): FeedPage` and `.parseNotifications(json): List<Video>`, reusing the tolerant renderer walker.

- [ ] **Step 1: Write failing tests**

`accountRequestsCarryBearerAndTvClient`, `parseAccountFeed_skipsUnknownRenderers` (Review Focus #4), `subscriptionsContinuation_isForwarded`, `accountCallWithFailedToken_returnsFailureWithoutNetwork`.

- [ ] **Step 2: Run to verify failure**

Run: `./gradlew.bat :data:testDebugUnitTest --tests '*AccountFeedsTest*' --no-daemon`. Expected: FAIL with unresolved methods.

- [ ] **Step 3: Implement transport, parser and repository methods**

No new HTTP client: reuse the existing OkHttp instance with an interceptor-free per-request header. Keep Step 1 feed methods unchanged.

- [ ] **Step 4: Run tests**

Run: `./gradlew.bat :data:test ktlintCheck assembleDebug --no-daemon`. Expected: PASS.

- [ ] **Step 5: Commit**

`git commit -m "feat: read-only account feeds via InnerTube Bearer"`

### Task 5: History, Subscriptions and Notifications screens

**Files:**
- Create: `app/src/main/java/com/theioihub/ftuber/ui/history/HistoryScreen.kt`, `HistoryViewModel.kt`, `ui/subscriptions/SubscriptionsScreen.kt`, `SubscriptionsViewModel.kt`, `ui/notifications/NotificationsScreen.kt`, `NotificationsViewModel.kt`
- Modify: `AppNavHost.kt`, Home top bar bell, Profile rows, settings strings
- Test: `app/src/test/java/com/theioihub/ftuber/ui/history/HistoryViewModelTest.kt`, `SubscriptionsViewModelTest.kt`, `NotificationsViewModelTest.kt`

**Interfaces:**
- Consumes: `VideoRepository` account methods (Task 4), `AccountRepository.state` (Task 2), existing `UiState<T>` and `VideoCard`.
- Produces: three ViewModels with `state`, `load()`, `refresh()`, `loadMore()` where paging applies. `HistoryViewModel` exposes `useRemoteHistory: StateFlow<Boolean>` and `fun setUseRemoteHistory(value: Boolean)` persisted in DataStore; remote rows never call the local watch-history DAO.

- [ ] **Step 1: Write failing ViewModel tests**

`history_localByDefault`, `history_remoteSwitchDoesNotWriteLocalRows`, `history_signedOutShowsSignInPrompt` (Review Focus #5), `subscriptions_pagedGrid`, `notifications_emptyState`, `notifications_signedOutDoesNotFetch`.

- [ ] **Step 2: Run to verify failure**

Run: `./gradlew.bat :app:testDebugUnitTest --tests '*HistoryViewModelTest*' --no-daemon`. Expected: FAIL with unresolved `HistoryViewModel`.

- [ ] **Step 3: Implement screens and wiring**

History row from Profile; remote history shows Ukrainian subtitle «Історія YouTube»; subscriptions two-column grid with continuation; bell icon opens notifications with empty state and Retry; failure falls back to local history with an inline banner.

- [ ] **Step 4: Run tests**

Run: `./gradlew.bat :app:test ktlintCheck assembleDebug --no-daemon`. Expected: PASS.

- [ ] **Step 5: Commit**

`git commit -m "feat: history, subscriptions and notifications screens"`

### Task 6: Owner-participation device QA and Step 2 close-out

**Files:**
- Modify: `TASKS.md` with Step 2 results and limitations.
- No product code.

**Interfaces:**
- Consumes: all of Tasks 1–5 on the connected device `P7WKDESW5PKZONVK`.

- [ ] **Step 1: Ask the owner for the device-code approval**

The controller must ask the human to open `https://www.google.com/device`, enter the displayed code and approve. Never automate the owner's Google credentials.

- [ ] **Step 2: Verify on device**

Confirm: sign-in completes; Profile shows avatar/name/email; History shows the account's real views and the local/YouTube switch; Subscriptions shows recent uploads; notifications open from the bell; sign-out clears tokens and returns to `SignedOut`; no token appears in logcat; `git status` shows no secrets.

- [ ] **Step 3: Full verification**

Run `./gradlew.bat test ktlintCheck assembleDebug assembleRelease --no-daemon`; install debug APK; record results and the known narrower-scope limitation in `TASKS.md`.

- [ ] **Step 4: Commit**

`git commit -m "docs: Step 2 device QA and limitations"`

---

**Self-review:** every Step 2 design requirement (§6.4, §10.1, §11) maps to a task above: device-code flow (1), token store/refresh (2), login/profile/sign-out (3), Bearer-only account reads (4), history/subscriptions/notifications (5), owner-participation QA (6). The five Review Focus inputs each have a named test. The live `restricted_client` finding is handled explicitly in Global Constraints rather than left to an implementer guess. Step 3 (full settings screens and animation polish) is intentionally out of this plan and gets its own plan after Step 2 QA.
