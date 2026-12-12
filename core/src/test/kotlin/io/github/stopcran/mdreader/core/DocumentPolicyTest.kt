package io.github.stopcran.mdreader.core

import java.io.ByteArrayInputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class DocumentPolicyTest {
    @Test
    fun `accepts exact size limit and rejects one extra streamed byte`() {
        val exact = ByteArray(DocumentPolicy.MAX_BYTES) { 'a'.code.toByte() }
        assertEquals(DocumentPolicy.MAX_BYTES, DocumentPolicy.readBounded(ByteArrayInputStream(exact)).size)
        assertEquals(DocumentPolicy.MAX_BYTES, DocumentPolicy.decode(exact).length)
        assertThrows(IllegalArgumentException::class.java) {
            DocumentPolicy.readBounded(ByteArrayInputStream(ByteArray(DocumentPolicy.MAX_BYTES + 1)))
        }
    }

    @Test
    fun `decodes UTF8 BOM and rejects malformed encoding binary and HTML`() {
        assertEquals("# Café", DocumentPolicy.decode(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) +
            "# Café".toByteArray()))
        assertThrows(java.nio.charset.CharacterCodingException::class.java) {
            DocumentPolicy.decode(byteArrayOf(0xC3.toByte(), 0x28))
        }
        listOf("<!DOCTYPE html><html>Error</html>", "<html>error", "a\u0000b").forEach {
            assertThrows(IllegalArgumentException::class.java) { DocumentPolicy.decode(it.toByteArray()) }
        }
        assertThrows(IllegalArgumentException::class.java) { DocumentPolicy.decode("error".toByteArray(), "text/html") }
    }

    @Test
    fun `only valid successful refresh replaces bytes`() {
        assertEquals(RefreshDecision.REPLACE, StorePolicy.refresh(200, true, true))
        assertEquals(RefreshDecision.KEEP, StorePolicy.refresh(200, true, false))
        assertEquals(RefreshDecision.KEEP, StorePolicy.refresh(503, true, true))
        assertEquals(RefreshDecision.REVALIDATE, StorePolicy.refresh(304, true, false))
        assertEquals(RefreshDecision.KEEP, StorePolicy.refresh(304, false, false))
    }

    @Test
    fun `leading comments do not disguise an HTML page or reject Markdown comments`() {
        listOf("<!-- notice --><html>Error</html>", " \n<!-- one -->\n<!-- two --> <!DOCTYPE html>",
            "<!-- notice --><BODY>error").forEach {
            assertThrows(IllegalArgumentException::class.java) { DocumentPolicy.decode(it.toByteArray()) }
        }
        val markdown = "<!-- note -->\n# Markdown"
        assertEquals(markdown, DocumentPolicy.decode(markdown.toByteArray()))
    }
}
