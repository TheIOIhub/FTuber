package com.theioihub.ftuber.ui.common

/** Minimal loading/content/error model used by the app screens. */
sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>

    data class Success<T>(
        val data: T,
        val isRefreshing: Boolean = false,
    ) : UiState<T>

    data class Error(
        val error: Throwable,
    ) : UiState<Nothing>
}
