package com.theioihub.ftuber.ui.common

/**
 * The cap actually handed to stream selection. On a metered network the stored
 * mobile-data limit may only *lower* the user's quality choice; it is never a
 * floor, and a missing limit («none») leaves the user's choice untouched.
 *
 * `null` means «Авто» — no rung is filtered out here. The repository still keeps
 * the only playable stream when a cap would otherwise remove every rung.
 */
fun effectiveQualityCap(
    userCap: Int?,
    mobileLimit: String,
    isMetered: Boolean,
): Int? {
    val limit = mobileLimit.toIntOrNull().takeIf { isMetered }
    return when {
        limit == null -> userCap
        userCap == null -> limit
        else -> minOf(userCap, limit)
    }
}
