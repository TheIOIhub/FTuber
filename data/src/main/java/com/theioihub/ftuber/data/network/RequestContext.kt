package com.theioihub.ftuber.data.network

/** Context applied to public InnerTube reads, resolved from persisted settings. */
data class RequestContext(
    val hl: String,
    val gl: String,
    val restricted: Boolean,
)
