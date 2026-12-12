package io.github.stopcran.mdreader.core.reading

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NavigationSessionTest {
    private fun position(offset: Int) = ReadingPosition(offset, 1, 0f, 0f, 0, 0)
    private fun visit(id: String, identity: String = "doc", fragment: String? = null, saved: ReadingPosition? = null) =
        Visit.opened(id, "https://example.com/$identity.md", identity, fragment, saved)

    @Test
    fun `links push, Back restores each visit with its own position, Back at root closes`() {
        var session = NavigationSession().open(visit("1", "a"))
            .push(visit("2", "b"))
            .push(visit("3", "a"))
        session = session.withPosition("1", position(10)).withPosition("3", position(30))
        assertTrue(session.canGoBack)

        session = session.back()
        assertEquals("2", session.current?.id)
        session = session.back()
        assertEquals("1", session.current?.id)
        assertEquals(position(10), session.current?.position)
        assertFalse(session.canGoBack)

        session = session.back()
        assertTrue(session.isClosed)
        assertNull(session.current)
    }

    @Test
    fun `explicit opening starts a new root`() {
        val session = NavigationSession().open(visit("1")).push(visit("2")).open(visit("3", "c"))
        assertEquals(listOf("3"), session.visits.map { it.id })
    }

    @Test
    fun `fragment overrides once, then the visit restores its position instead`() {
        val saved = position(5)
        var session = NavigationSession().open(visit("1", fragment = "part", saved = saved))
        assertTrue(session.current!!.fragmentPending)
        assertEquals(saved, session.current!!.position)
        session = session.fragmentApplied("1").withPosition("1", position(50))
        assertFalse(session.current!!.fragmentPending)
        assertEquals("part", session.current!!.fragment)
        assertEquals(position(50), session.current!!.position)
        assertFalse(visit("2", fragment = "").fragmentPending)
    }

    @Test
    fun `late updates for unknown visits are ignored`() {
        val session = NavigationSession().open(visit("1"))
        assertEquals(session, session.withPosition("gone", position(1)).fragmentApplied("gone"))
    }

    @Test
    fun `history is capped by dropping the oldest visits`() {
        var session = NavigationSession().open(visit("0"))
        repeat(NavigationSession.MAX_VISITS + 5) { session = session.push(visit("${it + 1}")) }
        assertEquals(NavigationSession.MAX_VISITS, session.visits.size)
        assertEquals("${NavigationSession.MAX_VISITS + 5}", session.current?.id)
        assertEquals("6", session.visits.first().id)
    }
}
