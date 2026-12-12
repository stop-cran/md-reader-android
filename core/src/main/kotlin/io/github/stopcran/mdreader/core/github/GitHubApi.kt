package io.github.stopcran.mdreader.core.github

/** Unauthenticated GitHub REST API status handling (D-010). */
object GitHubApi {
    const val OK = 200
    const val NOT_MODIFIED = 304
    const val FORBIDDEN = 403
    const val NOT_FOUND = 404
    const val INVALID = 422
    const val TOO_MANY_REQUESTS = 429

    const val RATE_LIMIT_MESSAGE = "GitHub API request limit reached (60 requests per hour without sign-in). " +
        "Saved copies remain available; try again later."

    /** Accepts found, not-found and invalid-ref statuses; rate limits and other failures throw with a clear message. */
    fun check(status: Int) {
        require(status != FORBIDDEN && status != TOO_MANY_REQUESTS) { RATE_LIMIT_MESSAGE }
        require(status in setOf(OK, NOT_FOUND, INVALID)) { "GitHub request failed (HTTP $status)" }
    }
}
