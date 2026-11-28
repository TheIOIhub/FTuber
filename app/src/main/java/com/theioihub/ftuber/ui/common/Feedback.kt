package com.theioihub.ftuber.ui.common

/** One-off, non-fatal messages shown as snackbars by the UI. */
sealed interface Feedback {
    data object LoadFailed : Feedback

    data object LoadMoreFailed : Feedback
}
