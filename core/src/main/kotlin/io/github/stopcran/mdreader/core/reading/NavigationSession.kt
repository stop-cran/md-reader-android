package io.github.stopcran.mdreader.core.reading

/**
 * One visit in the back stack. [url] reopens the stored copy; [identity] is the document identity. A visit keeps
 * its own [position] even if the same document appears elsewhere in the stack. [fragmentPending] is true until the
 * explicit fragment has been applied once; afterwards the visit restores [position], never its original fragment.
 */
data class Visit(
    val id: String,
    val url: String,
    val identity: String,
    val fragment: String?,
    val fragmentPending: Boolean,
    val position: ReadingPosition?,
) {
    companion object {
        /** A new visit starts from the document's saved position; an explicit fragment overrides it once. */
        fun opened(id: String, url: String, identity: String, fragment: String?, saved: ReadingPosition?) =
            Visit(id, url, identity, fragment?.takeIf { it.isNotEmpty() }, !fragment.isNullOrEmpty(), saved)
    }
}

/** Navigation history, oldest first; the last visit is displayed. Empty means no document is open (closed). */
data class NavigationSession(val visits: List<Visit> = emptyList()) {
    val current: Visit? get() = visits.lastOrNull()
    val canGoBack: Boolean get() = visits.size > 1
    val isClosed: Boolean get() = visits.isEmpty()

    /** An explicit opening (URL entry, recents, picker, intent) starts a new root. */
    fun open(visit: Visit) = NavigationSession(listOf(visit))

    /** An in-app link pushes a visit; the oldest visits are dropped beyond [MAX_VISITS]. */
    fun push(visit: Visit) = NavigationSession((visits + visit).takeLast(MAX_VISITS))

    /** Back restores the previous visit; Back at the root closes the document. */
    fun back() = NavigationSession(visits.dropLast(1))

    fun close() = NavigationSession()

    /** Ignores unknown visit ids so late position updates cannot resurrect or corrupt other visits. */
    fun withPosition(visitId: String, position: ReadingPosition) = update(visitId) { it.copy(position = position) }

    fun fragmentApplied(visitId: String) = update(visitId) { it.copy(fragmentPending = false) }

    private fun update(visitId: String, change: (Visit) -> Visit) =
        NavigationSession(visits.map { if (it.id == visitId) change(it) else it })

    companion object {
        const val MAX_VISITS = 100
    }
}
