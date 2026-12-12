package io.github.stopcran.mdreader.core.markdown

import org.commonmark.ext.autolink.AutolinkExtension
import org.commonmark.ext.gfm.strikethrough.Strikethrough
import org.commonmark.ext.gfm.strikethrough.StrikethroughExtension
import org.commonmark.ext.gfm.tables.TableBlock
import org.commonmark.ext.gfm.tables.TableCell as CommonmarkCell
import org.commonmark.ext.gfm.tables.TableRow
import org.commonmark.ext.gfm.tables.TablesExtension
import org.commonmark.ext.task.list.items.TaskListItemMarker
import org.commonmark.ext.task.list.items.TaskListItemsExtension
import org.commonmark.node.BlockQuote
import org.commonmark.node.BulletList
import org.commonmark.node.Code
import org.commonmark.node.Emphasis
import org.commonmark.node.FencedCodeBlock
import org.commonmark.node.HardLineBreak
import org.commonmark.node.Heading
import org.commonmark.node.HtmlBlock
import org.commonmark.node.HtmlInline
import org.commonmark.node.Image
import org.commonmark.node.IndentedCodeBlock
import org.commonmark.node.Link
import org.commonmark.node.ListItem
import org.commonmark.node.Node
import org.commonmark.node.OrderedList
import org.commonmark.node.Paragraph
import org.commonmark.node.SoftLineBreak
import org.commonmark.node.StrongEmphasis
import org.commonmark.node.Text
import org.commonmark.node.ThematicBreak
import org.commonmark.parser.IncludeSourceSpans
import org.commonmark.parser.Parser

class MarkdownParser {
    private val parser = Parser.builder()
        .includeSourceSpans(IncludeSourceSpans.BLOCKS_AND_INLINES)
        .extensions(
            listOf(
                TablesExtension.create(), StrikethroughExtension.create(),
                AutolinkExtension.create(), TaskListItemsExtension.create(),
            ),
        )
        .build()

    /** A leading U+FEFF is not parsed as content; source offsets still index the original [source]. */
    fun parse(source: String): MarkdownDocument {
        val shift = if (source.startsWith('\uFEFF')) 1 else 0
        val builder = DocumentBuilder(shift)
        builder.walk(parser.parse(source.substring(shift)), Context())
        return MarkdownDocument(builder.blocks, builder.headings, countLines(source))
    }
}

private data class Context(val quotes: Int = 0, val listDepth: Int = 0)

private class DocumentBuilder(private val offsetShift: Int) {
    val blocks = mutableListOf<MarkdownBlock>()
    val headings = mutableListOf<HeadingAnchor>()
    private val slugs = HeadingSlugs()

    fun walk(node: Node, context: Context) {
        when (node) {
            is BlockQuote -> children(node).forEach { walk(it, context.copy(quotes = context.quotes + 1)) }
            is BulletList -> walkList(node, context, null)
            is OrderedList -> walkList(node, context, node.markerStartNumber)
            is Paragraph -> add(node, context, BlockKind.PARAGRAPH, inlineText(node))
            is Heading -> {
                val text = inlineText(node)
                val title = plainText(node, includeImages = false)
                headings += HeadingAnchor(slugs.next(title), title, node.level, blocks.size)
                add(node, context, BlockKind.HEADING, text)
            }
            is FencedCodeBlock -> add(node, context, BlockKind.CODE, MarkdownText(node.literal.trimEnd('\n')))
            is IndentedCodeBlock -> add(node, context, BlockKind.CODE, MarkdownText(node.literal.trimEnd('\n')))
            is HtmlBlock -> add(node, context, BlockKind.HTML, MarkdownText(node.literal.trimEnd('\n')))
            is ThematicBreak -> add(node, context, BlockKind.RULE)
            is TableBlock -> add(node, context, BlockKind.TABLE, table = tableRows(node))
            else -> children(node).forEach { walk(it, context) }
        }
    }

    private fun walkList(node: Node, context: Context, start: Int?) {
        children(node).filterIsInstance<ListItem>().forEachIndexed { index, item ->
            val before = blocks.size
            val checked = children(item).filterIsInstance<TaskListItemMarker>().firstOrNull()?.isChecked
            val marker = ListMarker(context.listDepth + 1, start?.plus(index), checked)
            children(item).forEach { walk(it, context.copy(listDepth = marker.depth)) }
            // Outer markers are prepended so `- - a` keeps both bullets, outermost first.
            if (blocks.size > before) {
                blocks[before] = blocks[before].let { it.copy(markers = listOf(marker) + it.markers) }
            }
        }
    }

    private fun add(
        node: Node,
        context: Context,
        kind: BlockKind,
        text: MarkdownText = MarkdownText(""),
        table: List<List<TableCell>> = emptyList(),
    ) {
        val spans = node.sourceSpans.ifEmpty { descendants(node).flatMap { it.sourceSpans }.toList() }
        check(spans.isNotEmpty()) { "Missing source spans for ${node.javaClass.simpleName}" }
        val first = spans.minBy { it.inputIndex }
        val last = spans.maxBy { it.inputIndex + it.length }
        val range = SourceRange(
            first.lineIndex + 1, last.lineIndex + 1,
            first.inputIndex + offsetShift, last.inputIndex + last.length + offsetShift,
        )
        blocks += MarkdownBlock(
            key = "${range.startOffset}:${range.endOffset}:$kind",
            source = range, kind = kind, content = text, headingLevel = (node as? Heading)?.level ?: 0,
            quoteDepth = context.quotes, listDepth = context.listDepth, table = table,
        )
    }
}

private fun children(node: Node): Sequence<Node> = generateSequence(node.firstChild) { it.next }

private fun descendants(node: Node): Sequence<Node> = children(node).flatMap { sequenceOf(it) + descendants(it) }

private fun tableRows(node: Node): List<List<TableCell>> = descendants(node).filterIsInstance<TableRow>().map { row ->
    children(row).filterIsInstance<CommonmarkCell>().map { cell ->
        TableCell(
            inlineText(cell),
            when (cell.alignment) {
                CommonmarkCell.Alignment.CENTER -> CellAlignment.CENTER
                CommonmarkCell.Alignment.RIGHT -> CellAlignment.RIGHT
                else -> CellAlignment.LEFT
            },
        )
    }.toList()
}.toList()

private fun inlineText(node: Node): MarkdownText = InlineBuilder().apply { walkChildren(node) }.build()

/** Text content without raw HTML; GitHub heading anchors also exclude image alt text. */
private fun plainText(node: Node, includeImages: Boolean = true): String = buildString {
    fun visit(current: Node) {
        when (current) {
            is Text -> append(current.literal)
            is Code -> append(current.literal)
            is SoftLineBreak, is HardLineBreak -> append(' ')
            is HtmlInline -> Unit
            is Image -> if (includeImages) children(current).forEach(::visit)
            else -> children(current).forEach(::visit)
        }
    }
    children(node).forEach(::visit)
}

private class InlineBuilder {
    private val text = StringBuilder()
    private val styles = mutableListOf<StyledRange>()
    private val links = mutableListOf<MarkdownLink>()
    private val images = mutableListOf<MarkdownImage>()

    fun build() = MarkdownText(text.toString(), styles, links, images)

    fun walkChildren(node: Node) = children(node).forEach(::walk)

    private fun walk(node: Node) {
        val start = text.length
        when (node) {
            is Text -> text.append(node.literal)
            is Code -> {
                text.append(node.literal)
                styles += StyledRange(start, text.length, InlineStyle.CODE)
            }
            is HtmlInline -> text.append(node.literal)
            is SoftLineBreak -> text.append(' ')
            is HardLineBreak -> text.append('\n')
            is Image -> {
                images += MarkdownImage(start, plainText(node), node.destination)
                text.append('\uFFFC')
            }
            is Link -> {
                walkChildren(node)
                if (text.length > start) links += MarkdownLink(start, text.length, node.destination)
            }
            is Emphasis -> styled(node, InlineStyle.EMPHASIS)
            is StrongEmphasis -> styled(node, InlineStyle.STRONG)
            is Strikethrough -> styled(node, InlineStyle.STRIKETHROUGH)
            is TaskListItemMarker -> Unit
            else -> walkChildren(node)
        }
    }

    private fun styled(node: Node, style: InlineStyle) {
        val start = text.length
        walkChildren(node)
        if (text.length > start) styles += StyledRange(start, text.length, style)
    }
}

private fun countLines(source: String): Int {
    var count = 1
    source.forEachIndexed { index, char ->
        if (char == '\n' || char == '\r' && source.getOrNull(index + 1) != '\n') count++
    }
    return count
}
