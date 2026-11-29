package com.theioihub.ftuber.ui.subscriptions

import androidx.lifecycle.viewModelScope
import com.theioihub.ftuber.domain.model.Account
import com.theioihub.ftuber.domain.model.AccountState
import com.theioihub.ftuber.domain.model.FeedPage
import com.theioihub.ftuber.ui.common.UiState
import com.theioihub.ftuber.ui.testing.FakeAccounts
import com.theioihub.ftuber.ui.testing.FakeVideos
import com.theioihub.ftuber.ui.testing.Task5DispatcherRule
import com.theioihub.ftuber.ui.testing.video
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SubscriptionsViewModelTest {
    @get:Rule
    val mainDispatcher = Task5DispatcherRule()

    @Test
    fun subscriptions_pagedGrid() =
        runTest(mainDispatcher.dispatcher) {
            val repo =
                FakeVideos(
                    subscriptionPages =
                        mutableListOf(
                            FeedPage(listOf(video("a"), video("b")), "c1"),
                            FeedPage(listOf(video("b"), video("c")), null),
                        ),
                )
            val viewModel = SubscriptionsViewModel(repo, FakeAccounts(AccountState.SignedIn(Account("Власник", null, null))))

            viewModel.load()
            advanceUntilIdle()

            val first = viewModel.state.value as UiState.Success
            assertEquals(listOf("a", "b"), first.data.items.map { it.id })
            assertEquals("c1", first.data.continuation)
            assertEquals(listOf<String?>(null), repo.subscriptionCalls)
            assertFalse(viewModel.needsSignIn.value)

            viewModel.loadMore()
            advanceUntilIdle()

            val second = viewModel.state.value as UiState.Success
            assertEquals(listOf("a", "b", "c"), second.data.items.map { it.id })
            assertEquals(null, second.data.continuation)
            assertFalse(second.isRefreshing)
            assertEquals(listOf<String?>(null, "c1"), repo.subscriptionCalls)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun subscriptions_signedOutDoesNotFetch() =
        runTest(mainDispatcher.dispatcher) {
            val repo = FakeVideos(subscriptionPages = mutableListOf(FeedPage(listOf(video("a")), null)))
            val accounts = FakeAccounts(AccountState.SignedOut)
            val viewModel = SubscriptionsViewModel(repo, accounts)

            viewModel.load()
            advanceUntilIdle()

            assertTrue(viewModel.needsSignIn.value)
            assertEquals(0, repo.subscriptionCalls.size)
            assertEquals(0, accounts.accessTokenCalls)
            assertEquals(emptyList<String>(), (viewModel.state.value as UiState.Success).data.items.map { it.id })

            accounts.expired()
            advanceUntilIdle()
            assertTrue(viewModel.needsSignIn.value)
            assertEquals(0, repo.subscriptionCalls.size)
            viewModel.viewModelScope.cancel()
        }
}
