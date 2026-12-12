package io.github.stopcran.mdreader.core.reading

import io.github.stopcran.mdreader.core.markdown.MarkdownBlock
import io.github.stopcran.mdreader.core.markdown.MarkdownDocument
import kotlin.math.abs
import kotlin.math.floor

/**
 * Pixel-free reading position. The anchor is the first visible block, identified by its source start offset
 * (UTF-16, original input) and line; [blockFraction] is how far (0..1) that block's rendered height is scrolled
 * past the top. [documentFraction] is the source-line fraction shared with the slider and go-to mapping.
 * Fingerprints are [String.hashCode] values, used only to detect changed content, never as identity.
 * [duplicateOrdinal] is the anchor's index among the [duplicateCount] blocks sharing its fingerprint. A changed
 * document with the same number of copies maps to the same ordinal; that is the same copy unless copies were both
 * added and removed in equal numbers, which cannot be told apart and still resolves by ordinal.
 */
data class ReadingPosition(
    val sourceOffset: Int,
    val sourceLine: Int,
    val blockFraction: Float,
    val documentFraction: Float,
    val blockFingerprint: Int,
    val documentFingerprint: Int,
    val duplicateOrdinal: Int = 0,
    val duplicateCount: Int = 1,
)

/** A resolved scroll target: lazy-list block index plus fraction of that block's height. */
data class BlockTarget(val blockIndex: Int, val blockFraction: Float)

enum class InitialTargetOutcome {
    /** The explicit fragment matched a heading. */
    FRAGMENT,

    /** The explicit fragment matched nothing; the saved position or the top was used instead. */
    FRAGMENT_MISSING,

    /** The saved position mapped exactly onto unchanged text. */
    POSITION,

    /** The text changed; the saved anchor block was found again or the percentage fallback was used. */
    RELOCATED,

    /** No fragment or saved position: start at the top. */
    TOP,
}

data class InitialTarget(val target: BlockTarget, val outcome: InitialTargetOutcome)

object ReadingPositions {
    /** Captures the position for [blockIndex] scrolled by [blockFraction]; null for documents without blocks. */
    fun capture(document: MarkdownDocument, text: String, blockIndex: Int, blockFraction: Float): ReadingPosition? {
        if (document.blocks.isEmpty()) return null
        val index = blockIndex.coerceIn(0, document.blocks.lastIndex)
        val block = document.blocks[index]
        val fraction = blockFraction.clean()
        val fingerprint = text.blockText(block).hashCode()
        val copies = document.copiesOf(text, fingerprint)
        return ReadingPosition(
            sourceOffset = block.source.startOffset,
            sourceLine = block.source.startLine,
            blockFraction = fraction,
            documentFraction = fractionOf(document, index, fraction),
            blockFingerprint = fingerprint,
            documentFingerprint = text.hashCode(),
            duplicateOrdinal = copies.indexOf(index).coerceAtLeast(0),
            duplicateCount = copies.size,
        )
    }

    /**
     * Maps [position] onto [document]/[text]. Unchanged text maps by source offset exactly. Changed text with the
     * same number of same-text blocks maps to the copy with the saved [ReadingPosition.duplicateOrdinal], whatever
     * non-duplicate text was edited around it; if copies were added and removed in equal numbers, that ordinal may
     * name a different copy. If the count changed, the copy nearest the projected source line is chosen (it may be
     * a different copy). Without a same-text block the source-line percentage is used.
     * Returns null only for documents without blocks.
     */
    fun resolve(document: MarkdownDocument, text: String, position: ReadingPosition): InitialTarget? {
        val exact = if (text.hashCode() == position.documentFingerprint) {
            document.blocks.indexOfFirst { it.source.startOffset == position.sourceOffset }
        } else {
            -1
        }
        val expected = atFraction(document, position.documentFraction)
        return when {
            exact >= 0 -> InitialTarget(
                BlockTarget(exact, position.blockFraction.clean()), InitialTargetOutcome.POSITION,
            )
            expected == null -> null
            else -> {
                val same = document.copiesOf(text, position.blockFingerprint)
                val expectedLine = position.documentFraction.clean() * document.lineCount.coerceAtLeast(1) + 1
                val kept = if (same.size == position.duplicateCount) {
                    same.getOrNull(position.duplicateOrdinal)
                } else {
                    same.minByOrNull { abs(document.blocks[it].source.startLine - expectedLine) }
                }
                val target = kept?.let { BlockTarget(it, position.blockFraction.clean()) } ?: expected
                InitialTarget(target, InitialTargetOutcome.RELOCATED)
            }
        }
    }

    /** Explicit fragment first, then the saved position, then the top. Null for documents without blocks. */
    fun initialTarget(
        document: MarkdownDocument,
        text: String,
        fragment: String?,
        saved: ReadingPosition?,
    ): InitialTarget? {
        if (document.blocks.isEmpty()) return null
        val anchor = fragment?.let(document::blockForAnchor)
        val fallback = saved?.let { resolve(document, text, it) }
            ?: InitialTarget(BlockTarget(0, 0f), InitialTargetOutcome.TOP)
        return when {
            anchor != null -> InitialTarget(BlockTarget(anchor, 0f), InitialTargetOutcome.FRAGMENT)
            fragment != null -> fallback.copy(outcome = InitialTargetOutcome.FRAGMENT_MISSING)
            else -> fallback
        }
    }

    /** Source-line fraction (0..1) of a block position; the shared slider/go-to scale. */
    fun fractionOf(document: MarkdownDocument, blockIndex: Int, blockFraction: Float): Float {
        val block = document.blocks.getOrNull(blockIndex) ?: return 0f
        val lines = document.lineCount.coerceAtLeast(1)
        val line = block.source.startLine - 1 + blockFraction.clean() * block.lineSpan()
        return (line / lines).clean()
    }

    /** Inverse of [fractionOf]; null for documents without blocks. */
    fun atFraction(document: MarkdownDocument, fraction: Float): BlockTarget? {
        val lines = document.lineCount.coerceAtLeast(1)
        val line = fraction.clean() * lines + 1
        val index = document.blockAtLine(floor(line).toInt().coerceAtMost(lines)) ?: return null
        val block = document.blocks[index]
        return BlockTarget(index, ((line - block.source.startLine) / block.lineSpan()).clean())
    }

    /** One-based source line of a block position, for the go-to number. */
    fun lineOf(document: MarkdownDocument, target: BlockTarget): Int {
        val block = document.blocks.getOrNull(target.blockIndex) ?: return 1
        val line = block.source.startLine + floor(target.blockFraction.clean() * block.lineSpan()).toInt()
        return line.coerceAtMost(block.source.endLine.coerceAtLeast(block.source.startLine))
    }

    /** Block position of a one-based source line, clamped to the document; null without blocks. */
    fun atLine(document: MarkdownDocument, line: Int): BlockTarget? {
        val index = document.blockAtLine(line) ?: return null
        val block = document.blocks[index]
        val offset = line.coerceIn(block.source.startLine, block.source.endLine) - block.source.startLine
        return BlockTarget(index, (offset.toFloat() / block.lineSpan()).clean())
    }
}

private fun MarkdownBlock.lineSpan(): Int = (source.endLine - source.startLine + 1).coerceAtLeast(1)

/** Indices of blocks whose source text has [fingerprint], in document order. */
private fun MarkdownDocument.copiesOf(text: String, fingerprint: Int): List<Int> =
    blocks.indices.filter { text.blockText(blocks[it]).hashCode() == fingerprint }

private fun String.blockText(block: MarkdownBlock): String =
    substring(block.source.startOffset.coerceIn(0, length), block.source.endOffset.coerceIn(0, length))

private fun Float.clean(): Float = if (isNaN()) 0f else coerceIn(0f, 1f)
