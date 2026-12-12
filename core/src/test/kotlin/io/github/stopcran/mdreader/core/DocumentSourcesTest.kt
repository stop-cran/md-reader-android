package io.github.stopcran.mdreader.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import io.github.stopcran.mdreader.core.markdown.MarkdownParser

class DocumentSourcesTest {
    private val resolver = GitHubRefResolver { owner, repo, tail ->
        val refLength = if (tail.take(2) == listOf("feature", "reader")) 2 else 1
        GitHubLocation(owner, repo, tail.take(refLength).joinToString("/"), tail.drop(refLength).joinToString("/"))
    }

    @Test
    fun `blob and raw share identity with slash refs and decoded names`() {
        val blob = DocumentSources.resolve(
            "https://github.com/Owner/Repo/blob/feature/reader/a%20b.md#Heading", resolver,
        )
        val raw = DocumentSources.resolve(
            "https://raw.githubusercontent.com/owner/repo/feature/reader/a%20b.md", resolver,
        )
        assertEquals(blob.identity, raw.identity)
        assertEquals(raw.sourceUrl, DocumentSources.alias(
            "http://raw.githubusercontent.com:80/owner/repo/feature/reader/a%20b.md",
        ))
        assertEquals(blob.identity, DocumentSources.resolve(
            "https://github.com/owner/repo/blob/feature%2Freader/a%20b.md", resolver,
        ).identity)
        assertEquals("Heading", blob.fragment)
        assertEquals("https://raw.githubusercontent.com/owner/repo/feature%2Freader/a%20b.md", blob.downloadUrl)
        assertNotEquals(blob.identity, DocumentSources.resolve(
            "https://github.com/owner/repo/raw/main/a%20b.md", resolver,
        ).identity)
    }

    @Test
    fun `ports queries and fragments retain their meaning`() {
        assertEquals("https://example.com/a%20b.md?q=x%2Fy", DocumentSources.alias(
            "https://EXAMPLE.com:443/a%20b.md?q=x%2Fy#section",
        ))
        assertEquals("http://example.com:8080/a.md", DocumentSources.alias("http://example.com:8080/a.md#x"))
        assertEquals("a+b", DocumentSources.fragment("https://example.com/a.md#a+b"))
        assertEquals("%2561", DocumentSources.fragment("https://example.com/a.md#%2561"))
        assertEquals("%2561", DocumentSources.resolve("https://example.com/a.md#%2561", resolver).fragment)
        val parsed = MarkdownParser().parse("# a")
        assertNull(parsed.blockForAnchor(requireNotNull(DocumentSources.fragment("https://example.com/a.md#%2561"))))
        assertEquals(0, parsed.blockForAnchor(requireNotNull(DocumentSources.fragment("https://example.com/a.md#%61"))))
        assertEquals("https://example.com/a.md", DocumentSources.alias("HTTPS://Example.com:443/dir/../%61.md"))
        assertEquals(DocumentSources.alias("https://example.com/文.md"),
            DocumentSources.alias("https://example.com/%e6%96%87.md"))
        assertNotEquals(DocumentSources.alias("https://example.com/a%2Fb.md"),
            DocumentSources.alias("https://example.com/a/b.md"))
    }

    @Test
    fun `classifies tree and local entries without fetching them`() {
        assertEquals(SourceKind.GITHUB_TREE, DocumentSources.classify("https://github.com/o/r/tree/main/docs"))
        assertEquals(SourceKind.LOCAL, DocumentSources.classify("content://documents/123"))
        assertEquals(SourceKind.WEB, DocumentSources.classify("https://github.com.evil.test/o/r/blob/main/a.md"))
    }

    @Test
    fun `reader routes Markdown paths internally and other web targets externally`() {
        assertTrue(DocumentSources.isMarkdownLink("HTTPS://Example.com/doc.MD#part"))
        assertTrue(DocumentSources.isMarkdownLink("https://example.com/doc%2Emarkdown?download=1"))
        assertFalse(DocumentSources.isMarkdownLink("https://example.com/picture.png?name=doc.md"))
        assertFalse(DocumentSources.isMarkdownLink("https://example.com/page#doc.md"))
    }

    @Test
    fun `reader links cannot open local content or unsafe schemes`() {
        listOf("#part", "../next.md", "file:///private/doc.md", "content://documents/1",
            "javascript:alert(1)", "https://user:password@example.com/doc.md").forEach { target ->
            assertThrows(IllegalArgumentException::class.java) { DocumentSources.isMarkdownLink(target) }
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun `unresolved ref is not guessed`() {
        DocumentSources.resolve("https://github.com/o/r/blob/a/b/c.md", GitHubRefResolver { _, _, _ ->
            throw IllegalArgumentException("Ambiguous ref")
        })
    }

    @Test(expected = IllegalArgumentException::class)
    fun `credentials are rejected`() {
        DocumentSources.alias("https://name:password@example.com/a.md")
    }

    @Test(expected = IllegalArgumentException::class)
    fun `encoded repository separators are not reinterpreted as another repository`() {
        DocumentSources.resolve("https://github.com/o%2Fr/repo/blob/main/a.md", resolver)
    }

    @Test
    fun `malformed UTF8 paths are rejected rather than colliding with a replacement character`() {
        listOf("%FF.md", "%FE.md", "%C0%AF.md", "%ED%A0%80.md").forEach { path ->
            val url = "https://github.com/o/r/blob/main/$path"
            assertThrows(IllegalArgumentException::class.java) { DocumentSources.alias(url) }
            assertThrows(IllegalArgumentException::class.java) { DocumentSources.resolve(url, resolver) }
        }
        assertEquals("github:o/r/main/%EF%BF%BD.md", DocumentSources.resolve(
            "https://github.com/o/r/blob/main/%EF%BF%BD.md", resolver,
        ).identity)
    }

    @Test
    fun `legacy web path escapes remain distinct without imposing GitHub UTF8 rules`() {
        val url = "https://example.com/caf%E9.md"
        assertEquals(SourceKind.WEB, DocumentSources.classify(url))
        assertEquals(url, DocumentSources.resolve(url, resolver).identity)
        assertEquals(url, DocumentSources.resolve(url, resolver).downloadUrl)
        assertTrue(DocumentSources.isMarkdownLink(url))
        assertFalse(DocumentSources.isMarkdownLink("https://example.com/caf%E9.html"))
        assertNotEquals(DocumentSources.alias(url), DocumentSources.alias("https://example.com/caf%EF%BF%BD.md"))
    }

    @Test
    fun `encoded path separators are rejected while real directories and encoded refs remain valid`() {
        assertThrows(IllegalArgumentException::class.java) {
            DocumentSources.resolve("https://github.com/o/r/blob/main/a%2Fb.md", resolver)
        }
        assertEquals("github:o/r/main/a%2Fb.md", DocumentSources.resolve(
            "https://github.com/o/r/blob/main/a/b.md", resolver,
        ).identity)
        assertEquals("github:o/r/feature%2Freader/a.md", DocumentSources.resolve(
            "https://github.com/o/r/blob/feature%2Freader/a.md", resolver,
        ).identity)
    }
}
