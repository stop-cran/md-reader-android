package io.github.stopcran.mdreader.core.markdown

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
     * [fragment] excludes the leading `#`. It is percent-decoded once as UTF-8 (`+` stays literal) and must
     * equal a generated GitHub slug exactly. Empty, decoded-empty or malformed fragments match nothing.
     */
    fun blockForAnchor(fragment: String): Int? {
        val slug = percentDecode(fragment)
        if (slug.isNullOrEmpty()) return null
        return headings.firstOrNull { it.slug == slug }?.blockIndex
    }
}

private const val HEX_RADIX = 16
private val MALFORMED_ESCAPE = Regex("%(?![0-9A-Fa-f]{2})")
private val DECODE_TOKEN = Regex("%([0-9A-Fa-f]{2})|[^%]+")

private fun percentDecode(value: String): String? {
    if (MALFORMED_ESCAPE.containsMatchIn(value)) return null
    val output = java.io.ByteArrayOutputStream()
    DECODE_TOKEN.findAll(value).forEach { token ->
        val escape = token.groups[1]?.value
        val bytes = if (escape != null) byteArrayOf(escape.toInt(HEX_RADIX).toByte()) else token.value.toByteArray()
        output.write(bytes)
    }
    return try {
        Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(output.toByteArray())).toString()
    } catch (_: java.nio.charset.CharacterCodingException) {
        null
    }
}
