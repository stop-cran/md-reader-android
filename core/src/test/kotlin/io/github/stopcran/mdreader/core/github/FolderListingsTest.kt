package io.github.stopcran.mdreader.core.github

import io.github.stopcran.mdreader.core.GitHubLocation
import io.github.stopcran.mdreader.core.markdown.MarkdownParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class FolderListingsTest {
    private fun fixture(name: String) = requireNotNull(javaClass.getResource("/github/$name")).readText()

    private fun listing(body: String, path: String) =
        (FolderListings.parse(body, path) as ContentsResponse.Folder).listing

    private fun links(markdown: String) = MarkdownParser().parse(markdown).blocks.flatMap { block ->
        block.content.links.map { block.content.text.substring(it.start, it.end) to it.target }
    }

    @Test
    fun `recorded repository roots list folders first with GitHub URLs per entry type`() {
        val root = GitHubLocation("stop-cran", "md-reader-android", "main", "")
        val parsed = listing(fixture("md-reader-root.json"), "")
        assertEquals(listOf(".github", "app", "config", "core", "docs", "gradle"),
            parsed.entries.takeWhile { it.type == EntryType.FOLDER }.map { it.name })
        assertEquals(0, parsed.omitted)
        assertFalse(parsed.possiblyTruncated)
        assertEquals("README.md", FolderListings.readmeName(parsed))
        val readme = Readme.Shown("README.md", "# MD Reader\n\nSee [docs](docs/).\n")
        val markdown = FolderListings.markdown(root, parsed, readme)
        val targets = links(markdown).toMap()
        assertEquals("https://github.com/stop-cran/md-reader-android/tree/main/docs", targets["docs/"])
        assertEquals("https://github.com/stop-cran/md-reader-android/blob/main/README.md", targets["README.md"])
        assertEquals("https://github.com/stop-cran/md-reader-android/blob/main/LICENSE", targets["LICENSE"])
        assertEquals("https://github.com/stop-cran/md-reader-android/tree/main/.github", targets[".github/"])
        assertFalse(".." in targets.keys.joinToString())
        val identity = GitHubPlaces.identity(GitHubPlace(root, folder = true))
        val routes = links(markdown).associate { (label, target) -> label to LinkResolver.resolve(identity, target) }
        assertTrue(routes["docs/"] is LinkTarget.Internal)
        assertTrue(routes["README.md"] is LinkTarget.Internal)
        assertTrue(routes["LICENSE"] is LinkTarget.External)
        assertTrue(routes["gradlew.bat"] is LinkTarget.External)
        assertEquals(targets["docs/"], (routes["docs"] as LinkTarget.Internal).url)
        assertTrue(markdown.contains("\n---\n\n# MD Reader"))
    }

    @Test
    fun `recorded subfolders link to their parent and Markdown files`() {
        val docs = GitHubLocation("stop-cran", "md-reader-android", "feature/x", "docs")
        val markdown = FolderListings.markdown(docs, listing(fixture("md-reader-docs.json"), "docs"), null)
        val targets = links(markdown).toMap()
        assertEquals("https://github.com/stop-cran/md-reader-android/tree/feature%2Fx", targets["../"])
        assertEquals("https://github.com/stop-cran/md-reader-android/blob/feature%2Fx/docs/DESIGN.md",
            targets["DESIGN.md"])
        assertEquals(7, targets.size)
        assertTrue(markdown.startsWith("**docs**\n"))
        val withReadme = FolderListings.markdown(docs, listing(fixture("md-reader-docs.json"), "docs"),
            Readme.Shown("README.md", "# docs\n\n## Usage\n"))
        assertEquals(listOf("docs", "usage"), MarkdownParser().parse(withReadme).headings.map { it.slug })
    }

    @Test
    fun `recorded listing from another repository parses every entry`() {
        val parsed = listing(fixture("commonmark-java-root.json"), "")
        assertEquals(30, parsed.entries.size)
        assertEquals(0, parsed.omitted)
        assertEquals("README.md", FolderListings.readmeName(parsed))
        assertEquals(EntryType.FILE, parsed.entries.last { it.name == "LICENSE.txt" }.type)
    }

    @Test
    fun `untrusted names are validated and escaped`() {
        val body = """[
            {"name":"[x](javascript:alert(1))","path":"d/[x](javascript:alert(1))","type":"file"},
            {"name":"*bold* <b>`code`","path":"d/*bold* <b>`code`","type":"dir"},
            {"name":"..","path":"d/..","type":"dir"},
            {"name":"a","path":"other/a","type":"file"},
            {"name":"line\nbreak","path":"d/line\nbreak","type":"file"},
            {"name":"exe\u202Edm.txt","path":"d/exe\u202Edm.txt","type":"file"},
            {"name":"","path":"d/","type":"file"},
            {"name":"dup.md","path":"d/dup.md","type":"file"},
            {"name":"dup.md","path":"d/dup.md","type":"file"},
            {"name":"link","path":"d/link","type":"symlink"},
            {"name":"sub","path":"d/sub","type":"submodule"},
            {"name":"weird","path":"d/weird","type":"unknown"},
            {"name":5,"path":"d/5","type":"file"},
            "not an object"
        ]"""
        val parsed = listing(body, "d")
        assertEquals(listOf("*bold* <b>`code`", "[x](javascript:alert(1))", "dup.md", "link", "sub"),
            parsed.entries.map { it.name })
        assertEquals(9, parsed.omitted)
        val markdown = FolderListings.markdown(GitHubLocation("o", "r", "main", "d"), parsed, null)
        val document = MarkdownParser().parse(markdown)
        val targets = links(markdown)
        assertTrue(targets.all { it.second.startsWith("https://github.com/o/r/") })
        assertTrue(targets.any { it.first == "[x](javascript:alert(1))" })
        assertTrue(targets.any { it.first == "*bold* <b>`code`/" })
        assertTrue(document.blocks.drop(1).none { it.content.styles.isNotEmpty() })
        assertTrue(markdown.contains("9 entries"))
        assertTrue(markdown.contains("(symbolic link)") && markdown.contains("(submodule)"))
    }

    @Test
    fun `entries with supplementary format characters are omitted`() {
        // U+E0001 LANGUAGE TAG is Cf but encoded as a surrogate pair.
        val body = """[
            {"name":"tag\uDB40\uDC01.md","path":"d/tag\uDB40\uDC01.md","type":"file"},
            {"name":"su\uDB40\uDC01b","path":"d/su\uDB40\uDC01b","type":"dir"},
            {"name":"\uDB40\uDC01lead.md","path":"d/\uDB40\uDC01lead.md","type":"file"},
            {"name":"plain.md","path":"d/plain.md","type":"file"}
        ]"""
        val parsed = listing(body, "d")
        assertEquals(listOf("plain.md"), parsed.entries.map { it.name })
        assertEquals(3, parsed.omitted)
    }

    @Test
    fun `location title, ref and path show format characters as replacement characters`() {
        val hidden = Regex("\\p{Cf}")
        val nested = GitHubLocation("o", "r\u200B", "ma\u202Ein", "d\u2066ir/su\u200Db")
        val markdown = FolderListings.markdown(nested, listing("[]", nested.path), null)
        assertEquals("su\uFFFDb", FolderListings.title(nested))
        assertFalse(markdown, hidden.containsMatchIn(markdown))
        assertTrue(markdown, markdown.contains("ma\uFFFDin") && markdown.contains("d\uFFFDir\\/su\uFFFDb"))
        assertEquals("r\uFFFD", FolderListings.title(nested.copy(path = "")))
    }

    @Test
    fun `supplementary format characters in the location are replaced as one character`() {
        // U+E0001 LANGUAGE TAG is Cf but encoded as a surrogate pair.
        val tag = "\uDB40\uDC01"
        val nested = GitHubLocation("o", "r", "ma${tag}in", "dir/su${tag}b")
        val markdown = FolderListings.markdown(nested, listing("[]", nested.path), null)
        assertEquals("su\uFFFDb", FolderListings.title(nested))
        assertFalse(markdown, markdown.contains(tag))
        assertTrue(markdown, markdown.contains("ma\uFFFDin") && markdown.contains("dir\\/su\uFFFDb"))
    }

    @Test
    fun `malformed shapes and file responses are distinguished`() {
        listOf("{", "[1,", "\"text\"", "{\"type\":\"dir\"}", "null").forEach { body ->
            assertThrows(body, IllegalArgumentException::class.java) { FolderListings.parse(body, "") }
        }
        assertEquals(ContentsResponse.File, FolderListings.parse("{\"type\":\"file\",\"name\":\"LICENSE\"}", ""))
    }

    @Test
    fun `large and empty listings report their limits`() {
        val entries = (1..FolderListings.CONTENTS_API_LIMIT).joinToString(",", "[", "]") {
            "{\"name\":\"f$it.txt\",\"path\":\"f$it.txt\",\"type\":\"file\"}"
        }
        val large = listing(entries, "")
        assertTrue(large.possiblyTruncated)
        val location = GitHubLocation("o", "r", "main", "")
        assertTrue(FolderListings.markdown(location, large, null).contains("at most 1,000 entries"))
        assertTrue(FolderListings.markdown(location, listing("[]", ""), null).contains("This folder is empty."))
        val unavailable = FolderListings.markdown(location, listing("[]", ""),
            Readme.Unavailable("README.md", "too large"))
        assertTrue(unavailable.contains("README\\.md is not shown: too large"))
    }
}
