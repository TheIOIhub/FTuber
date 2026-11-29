package com.theioihub.ftuber.ui.testing

import com.theioihub.ftuber.data.datastore.HistorySourceStore
import com.theioihub.ftuber.data.db.dao.VideoDao
import com.theioihub.ftuber.data.db.entity.FeedCacheEntity
import com.theioihub.ftuber.data.db.entity.VideoEntity
import com.theioihub.ftuber.domain.model.Account
import com.theioihub.ftuber.domain.model.AccountState
import com.theioihub.ftuber.domain.model.DeviceLoginChallenge
import com.theioihub.ftuber.domain.model.FeedPage
import com.theioihub.ftuber.domain.model.HomeCategory
import com.theioihub.ftuber.domain.model.ShortsPage
import com.theioihub.ftuber.domain.model.Video
import com.theioihub.ftuber.domain.model.VideoDetails
import com.theioihub.ftuber.domain.repository.AccountRepository
import com.theioihub.ftuber.domain.repository.VideoRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.rules.TestWatcher
import org.junit.runner.Description

fun video(id: String) =
    Video(
        id = id,
        title = "Назва-$id",
        channelId = "ch-$id",
        channelName = "Канал-$id",
        channelAvatarUrl = "",
        durationMillis = 10_000L,
        viewCountText = "1 перегляд",
        publishedText = "вчора",
        isLive = false,
        thumbnailUrl = "https://example.test/$id.jpg",
    )

class FakeHistoryStore(
    initial: Boolean = false,
) : HistorySourceStore {
    private val flow = MutableStateFlow(initial)
    override val useRemoteHistory: Flow<Boolean> = flow
    var setCalls = 0
        private set

    override suspend fun setUseRemoteHistory(value: Boolean) {
        setCalls++
        flow.value = value
    }
}

class FakeAccounts(
    initial: AccountState = AccountState.SignedOut,
) : AccountRepository {
    val stateFlow = MutableStateFlow(initial)
    var accessTokenCalls = 0
        private set
    var invalidateCalls = 0
        private set

    override val state: Flow<AccountState> = stateFlow

    override suspend fun accessToken(): Result<String> {
        accessTokenCalls++
        return Result.success("test-token")
    }

    override suspend fun invalidateAccessToken(): Result<String> {
        invalidateCalls++
        return Result.success("test-token")
    }

    override suspend fun startLogin(): Result<DeviceLoginChallenge> = Result.failure(UnsupportedOperationException())

    override suspend fun completeLogin(deviceCode: String): Result<Account> = Result.failure(UnsupportedOperationException())

    override suspend fun signOut() {
        stateFlow.value = AccountState.SignedOut
    }

    fun signedIn() {
        stateFlow.value = AccountState.SignedIn(Account("Власник", "owner@example.test", null))
    }

    fun expired() {
        stateFlow.value = AccountState.Expired(Account("Власник", "owner@example.test", null))
    }
}

/** Queues account-feed pages; a single page is reused for repeated loads. */
private fun <T> next(
    queue: MutableList<T>,
    fallback: T,
): T =
    if (queue.size == 1) {
        queue.first()
    } else if (queue.isEmpty()) {
        fallback
    } else {
        queue.removeAt(0)
    }

class FakeVideos(
    private val historyPages: MutableList<FeedPage> = mutableListOf(),
    private val subscriptionPages: MutableList<FeedPage> = mutableListOf(),
    private val notificationsResult: () -> Result<List<Video>> = { Result.success(emptyList()) },
    private val historyResult: (String?) -> Result<FeedPage>? = { null },
) : VideoRepository {
    val historyCalls = mutableListOf<String?>()
    val subscriptionCalls = mutableListOf<String?>()
    var notificationCalls = 0
        private set

    override suspend fun home(
        category: HomeCategory,
        continuation: String?,
    ): Result<FeedPage> = Result.success(FeedPage(emptyList(), null))

    override suspend fun shorts(continuation: String?): Result<ShortsPage> = Result.success(ShortsPage(emptyList(), null))

    override suspend fun videoDetails(
        videoId: String,
        maxHeight: Int?,
    ): Result<VideoDetails> = Result.failure(UnsupportedOperationException())

    override suspend fun accountHistory(continuation: String?): Result<FeedPage> {
        historyCalls += continuation
        return historyResult(continuation)
            ?: Result.success(next(historyPages, FeedPage(emptyList(), null)))
    }

    override suspend fun subscriptions(continuation: String?): Result<FeedPage> {
        subscriptionCalls += continuation
        return Result.success(next(subscriptionPages, FeedPage(emptyList(), null)))
    }

    override suspend fun notifications(): Result<List<Video>> {
        notificationCalls++
        return notificationsResult()
    }
}

class FakeVideoDao(
    initial: List<Video> = emptyList(),
) : VideoDao {
    private val rows = MutableStateFlow(initial.map(VideoEntity::from))
    var upsertCalls = 0
        private set

    override suspend fun upsertEntities(entities: List<VideoEntity>) {
        upsertCalls++
        rows.value = (rows.value + entities).distinctBy { it.id }
    }

    override fun observeAll(): Flow<List<VideoEntity>> = rows

    override fun observeFeedCache(key: String): Flow<FeedCacheEntity?> = MutableStateFlow(null)

    override suspend fun clearAll() {
        rows.value = emptyList()
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class Task5DispatcherRule(
    val dispatcher: TestDispatcher = StandardTestDispatcher(),
) : TestWatcher() {
    override fun starting(description: Description) {
        Dispatchers.setMain(dispatcher)
    }

    override fun finished(description: Description) {
        Dispatchers.resetMain()
    }
}
