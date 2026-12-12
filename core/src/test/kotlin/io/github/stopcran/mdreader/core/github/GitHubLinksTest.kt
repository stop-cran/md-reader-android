package io.github.stopcran.mdreader.core.github

import io.github.stopcran.mdreader.core.DocumentSources
import io.github.stopcran.mdreader.core.GitHubLocation
import io.github.stopcran.mdreader.core.GitHubRefResolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class GitHubLinksTest {
    private val document = "github:o/r/main/docs%2Fguide%2Fa.md"
    private val slashRefDocument = "github:o/r/feature%2Freader/docs%2Fa.md"
    private val folder = "github-tree:o/r/main/docs"
    private val root = "github-tree:o/r/main/"

    private fun internal(url: String) = LinkTarget.Internal(url)
    private fun external(url: String) = LinkTarget.External(url)

    @Test
    fun `links resolve like GitHub rendered Markdown`() {
        val cases = listOf(
            Triple(document, "#Install", LinkTarget.Anchor("Install")),
            Triple(document, "b.md", internal("https://github.com/o/r/blob/main/docs/guide/b.md")),
            Triple(document, "./b.md#Usage", internal("https://github.com/o/r/blob/main/docs/guide/b.md#Usage")),
            Triple(document, "../x.md", internal("https://github.com/o/r/blob/main/docs/x.md")),
            Triple(document, "../../README.md", internal("https://github.com/o/r/blob/main/README.md")),
            Triple(document, "/docs/x.md", internal("https://github.com/o/r/blob/main/docs/x.md")),
            Triple(document, "/", internal("https://github.com/o/r/tree/main")),
            Triple(document, "../", internal("https://github.com/o/r/tree/main/docs")),
            Triple(document, "sub", internal("https://github.com/o/r/tree/main/docs/guide/sub")),
            Triple(document, "a%20b.MD?plain=1#Part%20two",
                internal("https://github.com/o/r/blob/main/docs/guide/a%20b.MD#Part%20two")),
            Triple(document, "a b.md#with space",
                internal("https://github.com/o/r/blob/main/docs/guide/a%20b.md#with%20space")),
            Triple(document, "%E6%96%87.md", internal("https://github.com/o/r/blob/main/docs/guide/%E6%96%87.md")),
            Triple(document, "文.md", internal("https://github.com/o/r/blob/main/docs/guide/%E6%96%87.md")),
            Triple(document, "a+b.md", internal("https://github.com/o/r/blob/main/docs/guide/a%2Bb.md")),
            Triple(document, "img/logo.png", external("https://github.com/o/r/blob/main/docs/guide/img/logo.png")),
            Triple(document, "?plain=1#Top", LinkTarget.Anchor("Top")),
            Triple(slashRefDocument, "b.md", internal("https://github.com/o/r/blob/feature%2Freader/docs/b.md")),
            Triple(slashRefDocument, "../", internal("https://github.com/o/r/tree/feature%2Freader")),
            Triple(slashRefDocument, "x.png", external("https://github.com/o/r/blob/feature/reader/docs/x.png")),
            Triple(root, "docs/x.md", internal("https://github.com/o/r/blob/main/docs/x.md")),
            Triple(folder, "x.md", internal("https://github.com/o/r/blob/main/docs/x.md")),
        )
        cases.forEach { (base, target, expected) ->
            assertEquals("$base + $target", expected, LinkResolver.resolve(base, target))
        }
    }

    @Test
    fun `README embedded in a folder listing resolves against the folder path`() {
        val readmeFolder = "github-tree:o/r/main/guide"
        assertEquals(internal("https://github.com/o/r/blob/main/guide/docs/x.md"),
            LinkResolver.resolve(readmeFolder, "docs/x.md"))
        assertEquals(internal("https://github.com/o/r/blob/main/y.md"), LinkResolver.resolve(readmeFolder, "../y.md"))
    }

    @Test
    fun `absolute links route GitHub documents and folders internally and other pages externally`() {
        val cases = listOf(
            "https://github.com/o/r/blob/main/a.md#x" to internal("https://github.com/o/r/blob/main/a.md#x"),
            "https://raw.githubusercontent.com/o/r/main/a.md" to
                internal("https://raw.githubusercontent.com/o/r/main/a.md"),
            "https://github.com/o/r/tree/main/docs" to internal("https://github.com/o/r/tree/main/docs"),
            "https://github.com/o/r" to internal("https://github.com/o/r"),
            "//github.com/o/r/blob/main/a.md" to internal("https://github.com/o/r/blob/main/a.md"),
            "https://github.com/o/r/blob/main/LICENSE" to external("https://github.com/o/r/blob/main/LICENSE"),
            "https://github.com/o/r/issues/1" to external("https://github.com/o/r/issues/1"),
            "https://github.com/features/copilot" to external("https://github.com/features/copilot"),
            "https://example.com/page" to external("https://example.com/page"),
            "HTTPS://example.com/x.md" to internal("HTTPS://example.com/x.md"),
        )
        cases.forEach { (target, expected) -> assertEquals(target, expected, LinkResolver.resolve(document, target)) }
    }

    @Test
    fun `unsafe or malformed links are reported rather than opened or dropped`() {
        listOf(
            document to "../../../escape.md",
            document to "/../x.md",
            document to "%2e%2e/x.md",
            document to "a%2Fb.md",
            document to "%FF.md",
            document to "bad%zz.md",
            document to "a%00.md",
            document to "..\\x.md",
            document to "javascript:alert(1)",
            document to "file:///etc/passwd",
            document to "content://documents/1",
            document to "mailto:a@example.com",
            document to "https://user:pw@example.com/a.md",
            document to "https://github.com/o/r/tree/main/%2e%2e",
            document to "",
            "content://documents/1" to "x.md",
            null to "x.md",
            "https://example.com/a/b.md" to "../../x.md",
        ).forEach { (base, target) ->
            val result = LinkResolver.resolve(base, target)
            assertTrue("$base + $target -> $result", result is LinkTarget.Unresolvable)
            assertTrue((result as LinkTarget.Unresolvable).reason.isNotBlank())
        }
    }

    @Test
    fun `web documents resolve relative links against their URL`() {
        val base = "https://example.com/docs/a.md"
        assertEquals(internal("https://example.com/docs/b.md#x"), LinkResolver.resolve(base, "b.md#x"))
        assertEquals(internal("https://example.com/c.md"), LinkResolver.resolve(base, "/c.md"))
        assertEquals(external("https://example.com/docs/page.html"), LinkResolver.resolve(base, "page.html"))
    }

    @Test
    fun `resolved internal URLs reopen the same identity as the base resolution`() {
        val resolver = GitHubRefResolver { owner, repo, tail ->
            GitHubLocation(owner, repo, tail.first(), tail.drop(1).joinToString("/"))
        }
        val link = LinkResolver.resolve(slashRefDocument, "b%20c.md") as LinkTarget.Internal
        val source = DocumentSources.resolve(link.url, resolver)
        assertEquals("github:o/r/feature%2Freader/docs%2Fb%20c.md", source.identity)
        assertEquals(source.identity, GitHubPlaces.identity(requireNotNull(GitHubPlaces.parse(source.identity))))
        assertTrue(DocumentSources.alias(link.url) in source.aliases.map { DocumentSources.alias(it) })
    }

    @Test
    fun `identities round trip and reject malformed forms`() {
        val place = GitHubPlace(GitHubLocation("O", "R", "feature/x", "docs/a b.md"), folder = false)
        assertEquals("github:o/r/feature%2Fx/docs%2Fa%20b.md", GitHubPlaces.identity(place))
        assertEquals(GitHubPlace(GitHubLocation("o", "r", "feature/x", "docs/a b.md"), false),
            GitHubPlaces.parse(GitHubPlaces.identity(place)))
        assertEquals("", GitHubPlaces.parse(root)?.location?.path)
        listOf("github:o/r/main/", "github:o/r/main", "github:o/r//a.md", "github-tree:o/r/main/a%2F..%2Fb",
            "github:o/r/main/%FF", "https://github.com/o/r", "github:o/r/main/a.md/extra").forEach {
            assertNull(it, GitHubPlaces.parse(it))
        }
    }

    @Test
    fun `folder URLs are recognized with strict segment validation`() {
        assertEquals(FolderRequest("o", "r", listOf("feature", "x", "docs")),
            GitHubUrls.folderRequest("https://github.com/o/r/tree/feature/x/docs/#readme"))
        assertEquals(FolderRequest("o", "r", listOf("feature/x")),
            GitHubUrls.folderRequest("https://github.com/o/r/tree/feature%2Fx"))
        assertEquals(FolderRequest("o", "r", null), GitHubUrls.folderRequest("https://github.com/o/r"))
        assertEquals(FolderRequest("O", "R", listOf("main", "文")),
            GitHubUrls.folderRequest("http://GitHub.com/O/R/tree/main/%E6%96%87"))
        listOf("https://github.com/o/r/blob/main/a.md", "https://github.com/features/copilot",
            "https://example.com/o/r", "https://github.com/o", "content://x").forEach {
            assertNull(it, GitHubUrls.folderRequest(it))
        }
        listOf("https://github.com/o/r/tree", "https://github.com/o/r/tree/main/%FF",
            "https://github.com/o/r/tree/main/..", "https://github.com/o/r/tree/main/%2e%2e",
            "https://github.com/o/r/tree/main/a%00", "https://u:p@github.com/o/r/tree/main",
            "https://github.com:8443/o/r/tree/main", "https://github.com/o%2Fx/r/tree/main").forEach {
            assertThrows(it, IllegalArgumentException::class.java) { GitHubUrls.folderRequest(it) }
        }
    }

    @Test
    fun `long-press copies the URL a tap opens`() {
        val doc = "github:o/r/main/docs%2Fguide.md"
        assertEquals("https://github.com/o/r/blob/main/x.md",
            LinkResolver.copyText(doc, "https://github.com/o/r/blob/main/docs/guide.md", "../x.md"))
        assertEquals("https://github.com/o/r/blob/main/docs/guide.md#use%20it",
            LinkResolver.copyText(doc, null, "#use it"))
        assertEquals("https://github.com/o/r/blob/main/docs/a.png", LinkResolver.copyText(doc, null, "a.png"))
        assertEquals("https://example.com/a.md#top",
            LinkResolver.copyText("https://example.com/a.md", "https://example.com/a.md#old", "#top"))
        assertEquals("../../../x.md", LinkResolver.copyText(doc, null, "../../../x.md"))
        assertEquals("#local", LinkResolver.copyText("content://doc", "content://doc", "#local"))
    }

    @Test
    fun `API rate limits produce a clear message`() {
        val limited = assertThrows(IllegalArgumentException::class.java) {
            GitHubApi.check(GitHubApi.TOO_MANY_REQUESTS)
        }
        assertEquals(GitHubApi.RATE_LIMIT_MESSAGE, limited.message)
        val refused = assertThrows(IllegalArgumentException::class.java) { GitHubApi.check(GitHubApi.FORBIDDEN) }
        assertEquals(GitHubApi.FORBIDDEN_MESSAGE, refused.message)
        GitHubApi.checkLimit(GitHubApi.NOT_MODIFIED)
        assertThrows(IllegalArgumentException::class.java) { GitHubApi.check(500) }
        GitHubApi.check(GitHubApi.NOT_FOUND)
    }
}
