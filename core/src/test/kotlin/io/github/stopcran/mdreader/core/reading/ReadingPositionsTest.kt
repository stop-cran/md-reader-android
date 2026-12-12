package io.github.stopcran.mdreader.core.reading

import io.github.stopcran.mdreader.core.markdown.MarkdownParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadingPositionsTest {
    private val parser = MarkdownParser()
    private val text = """
        # Title

        First paragraph
        spans two lines.

        ## Repeat

        Same text.

        ## Middle

        Same text.

        ## End

        Last.
    """.trimIndent()
    private val document = parser.parse(text)

    @Test
    fun `unchanged text restores the exact anchor block and intra-block fraction`() {
        val position = requireNotNull(ReadingPositions.capture(document, text, 1, 0.5f))
        assertEquals(document.blocks[1].source.startOffset, position.sourceOffset)
        assertEquals(3, position.sourceLine)
        val resolved = requireNotNull(ReadingPositions.resolve(document, text, position))
        assertEquals(BlockTarget(1, 0.5f), resolved.target)
        assertEquals(InitialTargetOutcome.POSITION, resolved.outcome)
    }

    @Test
    fun `duplicate block text resolves by source offset, not by text`() {
        val second = document.blocks.indexOfLast { it.content.text == "Same text." }
        val position = requireNotNull(ReadingPositions.capture(document, text, second, 0f))
        assertEquals(second, ReadingPositions.resolve(document, text, position)?.target?.blockIndex)
    }

    @Test
    fun `content changed after refresh finds the same block nearest to the saved fraction`() {
        val second = document.blocks.indexOfLast { it.content.text == "Same text." }
        val position = requireNotNull(ReadingPositions.capture(document, text, second, 0.25f))
        val edited = "Intro added.\n\nMore intro.\n\n" + text.replace("Last.", "Last, edited.")
        val newDocument = parser.parse(edited)
        val resolved = requireNotNull(ReadingPositions.resolve(newDocument, edited, position))
        assertEquals(InitialTargetOutcome.RELOCATED, resolved.outcome)
        assertEquals(newDocument.blocks.indexOfLast { it.content.text == "Same text." }, resolved.target.blockIndex)
        assertEquals(0.25f, resolved.target.blockFraction)
    }

    @Test
    fun `appending text keeps an unchanged anchor on its own duplicate`() {
        val original = "Intro.\n\nSame.\n\nMiddle.\n\nSame.\n\nEnd."
        val first = parser.parse(original).blocks.indexOfFirst { it.content.text == "Same." }
        val position = requireNotNull(ReadingPositions.capture(parser.parse(original), original, first, 0f))
        val appended = original + (1..100).joinToString("") { "\n\nAppended $it." }
        val resolved = requireNotNull(ReadingPositions.resolve(parser.parse(appended), appended, position))
        assertEquals(InitialTargetOutcome.RELOCATED, resolved.outcome)
        assertEquals(first, resolved.target.blockIndex)
    }

    @Test
    fun `anchor block gone after refresh falls back to the source-line percentage`() {
        val position = requireNotNull(ReadingPositions.capture(document, text, 1, 0f))
        val edited = text.replace("First paragraph\nspans two lines.", "Rewritten\nparagraph.")
        val newDocument = parser.parse(edited)
        val resolved = requireNotNull(ReadingPositions.resolve(newDocument, edited, position))
        assertEquals(InitialTargetOutcome.RELOCATED, resolved.outcome)
        assertEquals(1, resolved.target.blockIndex)
    }

    @Test
    fun `shrunken document clamps the percentage fallback to its last block`() {
        val position = requireNotNull(ReadingPositions.capture(document, text, document.blocks.lastIndex, 1f))
        val short = parser.parse("Only.")
        assertEquals(0, ReadingPositions.resolve(short, "Only.", position)?.target?.blockIndex)
    }

    @Test
    fun `explicit fragment overrides saved position and a missing one keeps it with a notice`() {
        val saved = requireNotNull(ReadingPositions.capture(document, text, 1, 0.5f))
        val fragment = requireNotNull(ReadingPositions.initialTarget(document, text, "middle", saved))
        assertEquals(InitialTargetOutcome.FRAGMENT, fragment.outcome)
        assertEquals(document.blockForAnchor("middle"), fragment.target.blockIndex)

        val missing = requireNotNull(ReadingPositions.initialTarget(document, text, "gone", saved))
        assertEquals(InitialTargetOutcome.FRAGMENT_MISSING, missing.outcome)
        assertEquals(BlockTarget(1, 0.5f), missing.target)

        val top = requireNotNull(ReadingPositions.initialTarget(document, text, "gone", null))
        assertEquals(InitialTargetOutcome.FRAGMENT_MISSING, top.outcome)
        assertEquals(BlockTarget(0, 0f), top.target)
        assertEquals(InitialTargetOutcome.TOP, ReadingPositions.initialTarget(document, text, null, null)?.outcome)
    }

    @Test
    fun `fraction and line mappings are mutually consistent`() {
        for (index in document.blocks.indices) {
            val fraction = ReadingPositions.fractionOf(document, index, 0f)
            assertEquals(index, ReadingPositions.atFraction(document, fraction)?.blockIndex)
            val line = ReadingPositions.lineOf(document, BlockTarget(index, 0f))
            assertEquals(document.blocks[index].source.startLine, line)
            assertEquals(index, ReadingPositions.atLine(document, line)?.blockIndex)
        }
        val paragraph = requireNotNull(ReadingPositions.atLine(document, 4))
        assertEquals(1, paragraph.blockIndex)
        assertEquals(4, ReadingPositions.lineOf(document, paragraph))
        assertEquals(0f, ReadingPositions.fractionOf(document, 0, -1f))
        assertTrue(ReadingPositions.fractionOf(document, document.blocks.lastIndex, 1f) <= 1f)
        assertEquals(document.blocks.lastIndex, ReadingPositions.atFraction(document, 2f)?.blockIndex)
    }

    @Test
    fun `documents without blocks have no position`() {
        val empty = parser.parse("")
        assertNull(ReadingPositions.capture(empty, "", 0, 0f))
        assertNull(ReadingPositions.initialTarget(empty, "", "x", null))
        assertNull(ReadingPositions.atFraction(empty, 0.5f))
    }
}
