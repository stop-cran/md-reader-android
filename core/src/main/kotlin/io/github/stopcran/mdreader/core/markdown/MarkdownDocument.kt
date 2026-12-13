package io.github.stopcran.mdreader.core.markdown

import io.github.stopcran.mdreader.core.decodePercentEncodedUtf8

/** Lines are one-based; offsets are UTF-16 indices in the original input, end-exclusive. */
data class SourceRange(val startLine: Int, val endLine: Int, val startOffset: Int, val endOffset: Int)

enum class InlineStyle { EMPHASIS, STRONG, STRIKETHROUGH, CODE }

data class StyledRange(val start: Int, val end: Int, val style: InlineStyle)
data class MarkdownLink(val start: Int, val end: Int, val target: String)
data class MarkdownImage(val offset: Int, val alt: String, val target: String)
data class MarkdownText(
    val text: String,
    val styles: List<StyledRange> = emptyList(),
    val links: List<MarkdownLink> = emptyList(),
    val images: List<MarkdownImage> = emptyList(),
)

enum class BlockKind { PARAGRAPH, HEADING, CODE, TABLE, RULE, HTML }
enum class CellAlignment { LEFT, CENTER, RIGHT }

data class TableCell(val content: MarkdownText, val alignment: CellAlignment)
data class ListMarker(val depth: Int, val number: Int? = null, val checked: Boolean? = null)
data class HeadingAnchor(val slug: String, val title: String, val level: Int, val blockIndex: Int)

data class MarkdownBlock(
    val key: String,
    val source: SourceRange,
    val kind: BlockKind,
    val content: MarkdownText = MarkdownText(""),
    val headingLevel: Int = 0,
    val quoteDepth: Int = 0,
    val listDepth: Int = 0,
    /** List markers starting on this block, outermost first (`- - a` has two). */
    val markers: List<ListMarker> = emptyList(),
    val table: List<List<TableCell>> = emptyList(),
)

data class MarkdownDocument(
    val blocks: List<MarkdownBlock>,
    val headings: List<HeadingAnchor>,
    val lineCount: Int,
) {
    /** Blank lines map to the preceding block; lines before the first block map to it. */
    fun blockAtLine(line: Int): Int? {
        if (blocks.isEmpty()) return null
        val insertion = blocks.binarySearch { it.source.startLine.compareTo(line.coerceIn(1, lineCount)) }
        return if (insertion >= 0) insertion else (-insertion - 2).coerceAtLeast(0)
    }

    /**
     * Index into [headings] of the section containing [blockIndex]: the last heading at or above that block.
     * Null when the block precedes the first heading or there are no headings.
     */
    fun headingIndexAt(blockIndex: Int): Int? {
        val insertion = headings.binarySearch { it.blockIndex.compareTo(blockIndex) }
        val index = if (insertion >= 0) insertion else -insertion - 2
        return index.takeIf { it >= 0 }
    }

    /**
     * [fragment] excludes the leading `#`. It is percent-decoded once as UTF-8 (`+` stays literal) and must
     * equal a generated GitHub slug exactly. Empty, decoded-empty or malformed fragments match nothing.
     */
    fun blockForAnchor(fragment: String): Int? {
        val slug = decodePercentEncodedUtf8(fragment)
        if (slug.isNullOrEmpty()) return null
        return headings.firstOrNull { it.slug == slug }?.blockIndex
    }
}
