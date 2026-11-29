package com.theioihub.ftuber.domain.model

/** Identity-only profile data. Never includes tokens or authorization data. */
data class Account(
    val name: String?,
    val email: String?,
    val avatarUrl: String?,
)
