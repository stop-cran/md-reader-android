package io.github.stopcran.mdreader.core.markdown

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownParserTest {
    private val parser = MarkdownParser()

    @Test
    fun `GFM syntax retains styles links tasks tables and inert HTML`() {
        val source = """
            # *Hello* `world`

            A **strong** and ~~deleted~~ [reference][ref], https://example.com.

            [ref]: ../other.md#part

            - [x] done
            - [ ] pending

            | Left | Right |
            | :--- | ---: |
            | *one* | [two](two.md) |

            <script>alert('never execute')</script>

            ![alt](image.png)
        """.trimIndent()
        val document = parser.parse(source)
        assertEquals("hello-world", document.headings.single().slug)
        val paragraph = document.blocks.first { it.kind == BlockKind.PARAGRAPH }
        assertTrue(paragraph.content.styles.any { it.style == InlineStyle.STRONG })
        assertTrue(paragraph.content.styles.any { it.style == InlineStyle.STRIKETHROUGH })
        assertEquals(listOf("../other.md#part", "https://example.com"), paragraph.content.links.map { it.target })
        assertEquals(listOf(true, false), document.blocks.mapNotNull { it.marker?.checked })
        val rows = document.blocks.first { it.kind == BlockKind.TABLE }.table
        assertEquals(2, rows.size)
        assertEquals(CellAlignment.RIGHT, rows[1][1].alignment)
        assertEquals("two.md", rows[1][1].content.links.single().target)
        assertTrue(document.blocks.first { it.kind == BlockKind.HTML }.content.text.contains("<script>"))
        assertEquals("alt", document.blocks.last().content.images.single().alt)
    }

    @Test
    fun `nested containers become independently mapped lazy blocks`() {
        val document = parser.parse("> 3. first\n>\n>    continuation\n>\n>    - nested\n>\n> 4. last")
        assertEquals(listOf("first", "continuation", "nested", "last"), document.blocks.map { it.content.text })
        assertEquals(listOf(1, 1, 2, 1), document.blocks.map { it.listDepth })
        assertTrue(document.blocks.all { it.quoteDepth == 1 })
        assertEquals(listOf(3, null, null, 4), document.blocks.map { it.marker?.number })
        assertEquals(listOf(1, 3, 5, 7), document.blocks.map { it.source.startLine })
        assertEquals(document.blocks.size, document.blocks.map { it.key }.distinct().size)
    }

    @Test
    fun `nested task marker does not turn its parent into a task`() {
        val document = parser.parse("- parent\n  - [x] nested task")
        assertNull(document.blocks.first().marker?.checked)
        assertEquals(true, document.blocks.last().marker?.checked)
    }

    @Test
    fun `setext headings and bare CR line endings retain source lines`() {
        val document = parser.parse("Title\r=====\r\rParagraph\r")
        assertEquals("title", document.headings.single().slug)
        assertEquals(2, document.blocks.first().source.endLine)
        assertEquals(4, document.blocks.last().source.startLine)
        assertEquals(5, document.lineCount)
        assertNull(parser.parse("[reference]: next.md\n\n").blockAtLine(1))
    }

    @Test
    fun `source ranges preserve original CRLF and UTF16 positions`() {
        val source = "# 日本語\r\n\r\n😀 text\r\nnext\r\n\r\n---"
        val document = parser.parse(source)
        assertEquals(SourceRange(1, 1, 0, 5), document.blocks[0].source)
        val paragraph = document.blocks[1]
        assertEquals(3, paragraph.source.startLine)
        assertEquals(4, paragraph.source.endLine)
        assertEquals("😀 text\r\nnext", source.substring(paragraph.source.startOffset, paragraph.source.endOffset))
        assertEquals(6, document.lineCount)
        assertEquals(listOf(0, 0, 1, 1, 1, 2), (1..6).map { document.blockAtLine(it) })
        assertEquals(0, document.blockAtLine(-1))
        assertEquals(2, document.blockAtLine(100))
        assertNull(parser.parse("").blockAtLine(1))
    }

    @Test
    fun `heading slugs preserve non ASCII remove punctuation and avoid suffix collisions`() {
        val document = parser.parse(
            "# Hello, *World*!\n# Hello World\n# hello-world-1\n# Hello World\n" +
                "# Привет 日本語 café\n# Привет 日本語 café\n# 🚀\n# 🚀\n# a  b\n# a_b",
        )
        assertEquals(
            listOf("hello-world", "hello-world-1", "hello-world-1-1", "hello-world-2",
                "привет-日本語-café", "привет-日本語-café-1", "", "-1", "a--b", "a_b"),
            document.headings.map { it.slug },
        )
        assertEquals(3, document.blockForAnchor("hello-world-2"))
        assertNull(document.blockForAnchor("missing"))
    }

    @Test
    fun `inline HTML stays literal but does not pollute heading anchors`() {
        val document = parser.parse("# <b>Hi</b> &amp; ![cat](cat.png)\n\n`<b>` <i>text</i>  \nnew line")
        assertEquals("hi--cat", document.headings.single().slug)
        assertTrue(document.blocks[0].content.text.startsWith("<b>Hi</b> & "))
        assertTrue(document.blocks[1].content.text.contains("<i>text</i>\n"))
    }

    @Test
    fun `fenced and indented code and rules are distinct blocks`() {
        val document = parser.parse("```kotlin\nval x = 1\n```\n\n    val y = 2\n\n---")
        assertEquals(listOf(BlockKind.CODE, BlockKind.CODE, BlockKind.RULE), document.blocks.map { it.kind })
        assertEquals("val x = 1", document.blocks[0].content.text)
        assertEquals(SourceRange(1, 3, 0, 23), document.blocks[0].source)
        assertFalse(document.blocks[0].content.styles.isNotEmpty())
    }

    @Test
    fun `one megabyte document has stable source lookup and bounded block size`() {
        val source = "# Section\n\nA paragraph with [link](next.md) and **emphasis**.\n\n".repeat(17000)
        assertTrue(source.toByteArray(Charsets.UTF_8).size >= 1_000_000)
        val start = System.nanoTime()
        val document = parser.parse(source)
        println("1 MB parse: ${(System.nanoTime() - start) / 1_000_000} ms; ${document.blocks.size} blocks")
        assertEquals(34000, document.blocks.size)
        assertEquals(33998, document.blockForAnchor("section-16999"))
        assertEquals(33999, document.blockAtLine(document.blocks.last().source.startLine))
        assertTrue(document.blocks.all { it.content.text.length < 100 })
    }
}
