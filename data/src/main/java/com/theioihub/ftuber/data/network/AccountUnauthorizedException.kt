package com.theioihub.ftuber.data.network

import java.io.IOException

/**
 * Typed HTTP 401 from an authenticated account read. The rejected Bearer token is
 * never included in the exception or in any log: callers only know that the token
 * needs to be forced through refresh before one retry.
 */
class AccountUnauthorizedException(
    endpoint: String,
) : IOException("HTTP 401 on youtubei/v1/$endpoint")
