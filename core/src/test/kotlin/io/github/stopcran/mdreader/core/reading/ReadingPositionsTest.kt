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

    private val duplicates = "Intro.\n\nSame.\n\nMiddle.\n\nSame.\n\nEnd."
    private val append100 = (1..100).joinToString("") { "\n\nAppended $it." }
    private val prepend100 = (1..100).joinToString("") { "Prepended $it.\n\n" }

    /** Captures copy [copy] of "Same." in [original], resolves in [edited] and returns the chosen copy number. */
    private fun resolvedCopy(original: String, edited: String, copy: Int, same: String = "Same."): Int {
        val before = parser.parse(original)
        val anchor = before.blocks.indices.filter { before.blocks[it].content.text == same }[copy]
        val position = requireNotNull(ReadingPositions.capture(before, original, anchor, 0f))
        val after = parser.parse(edited)
        val target = requireNotNull(ReadingPositions.resolve(after, edited, position)).target.blockIndex
        return after.blocks.indices.filter { after.blocks[it].content.text == same }.indexOf(target)
    }

    @Test
    fun `length-changing edit before the anchor plus an append keeps the same duplicate`() {
        assertEquals(0, resolvedCopy(duplicates, duplicates.replace("Intro.", "Introduction.") + append100, 0))
    }

    @Test
    fun `one prepended paragraph plus an append keeps the same duplicate`() {
        assertEquals(0, resolvedCopy(duplicates, "Added.\n\n$duplicates$append100", 0))
    }

    @Test
    fun `a prepend keeps the later duplicate`() {
        assertEquals(1, resolvedCopy(duplicates, "Added.\n\nMore.\n\n$duplicates", 1))
    }

    @Test
    fun `a long prepend keeps an early anchor in a long document on its duplicate`() {
        val long = duplicates + append100
        assertEquals(1, resolvedCopy(long, prepend100 + long, 1))
    }

    @Test
    fun `another duplicate landing on the saved offset does not capture the anchor`() {
        val sections = (1..6).joinToString("\n\n") { "## A$it\n\nSame." }
        val original = "Note: remove\n\n$sections"
        val edited = sections
        val before = parser.parse(original)
        val after = parser.parse(edited)
        val copies = { d: io.github.stopcran.mdreader.core.markdown.MarkdownDocument ->
            d.blocks.indices.filter { d.blocks[it].content.text == "Same." }
        }
        // Precondition of the probe: a different copy now starts exactly at the anchor's saved offset.
        assertEquals(before.blocks[copies(before)[2]].source.startOffset,
            after.blocks[copies(after)[3]].source.startOffset)
        assertEquals(2, resolvedCopy(original, edited, 2))
    }

    @Test
    fun `edits after the anchor keep its duplicate`() {
        assertEquals(1, resolvedCopy(duplicates, duplicates.replace("End.", "The end, edited."), 1))
    }

    @Test
    fun `added copies fall back to the copy nearest the projected source line`() {
        val edited = duplicates.replace("Middle.", "Middle.\n\nSame.")
        assertEquals(2, resolvedCopy(duplicates, edited, 1))
    }

    @Test
    fun `equal numbers of added and removed copies resolve by the saved ordinal, not copy identity`() {
        val original = "Same.\n\nX.\n\nSame.\n\nY.\n\nSame."
        // The first copy is removed and a new one appended: the anchor (copy 1) is now copy 0.
        val edited = "X.\n\nSame.\n\nY.\n\nSame.\n\nZ.\n\nSame."
        assertEquals(1, resolvedCopy(original, edited, 1))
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

    @Test
    fun `go-to line and percentage agree inside multiline blocks and clamp blank lines`() {
        val multiline = parser.parse("# Title\r\n\r\nOne\r\nTwo\r\nThree\r\n\r\n\r\n## End")
        val line = requireNotNull(ReadingPositions.atLine(multiline, 4))
        assertEquals(4, ReadingPositions.lineOf(multiline, line))
        val fraction = ReadingPositions.fractionOf(multiline, line.blockIndex, line.blockFraction)
        val slider = requireNotNull(ReadingPositions.atFraction(multiline, fraction))
        assertEquals(line.blockIndex, slider.blockIndex)
        assertEquals(line.blockFraction, slider.blockFraction, 0.0001f)
        assertEquals(5, ReadingPositions.lineOf(multiline, requireNotNull(ReadingPositions.atLine(multiline, 7))))
        assertEquals(1, ReadingPositions.lineOf(multiline, requireNotNull(ReadingPositions.atLine(multiline, 0))))
        assertEquals(8, ReadingPositions.lineOf(multiline, requireNotNull(ReadingPositions.atLine(multiline, 999))))
        assertEquals(0, ReadingPositions.atFraction(multiline, 0f)?.blockIndex)
        assertEquals(multiline.blocks.lastIndex, ReadingPositions.atFraction(multiline, 1f)?.blockIndex)
    }
}
