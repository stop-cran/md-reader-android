package io.github.stopcran.mdreader.core

import io.github.stopcran.mdreader.core.markdown.MarkdownParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ImagePolicyTest {
    @Test
    fun `relative images resolve against resolved file and folder download URLs`() {
        val base = "https://raw.githubusercontent.com/o/r/feature%2Fbranch/docs/"
        assertEquals("${base}images/a%20b.png", ImagePolicy.resolve("${base}README.md", "images/a%20b.png"))
        assertEquals("${base}images/a.png", ImagePolicy.resolve(base, "images/a.png"))
        assertEquals("https://raw.githubusercontent.com/o/r/feature%2Fbranch/a.png",
            ImagePolicy.resolve("${base}README.md", "../a.png#fragment"))
        assertEquals("https://images.example/a.png?q=1",
            ImagePolicy.resolve(base, "https://images.example/a.png?q=1#x"))
        assertEquals("https://raw.githubusercontent.com/root.png", ImagePolicy.resolve(base, "/root.png"))
        assertEquals("https://example.com/image.png", ImagePolicy.resolve(base, "HTTPS://example.com/image.png"))
    }

    @Test
    fun `unsafe image URLs and HTTPS downgrades are rejected`() {
        listOf("file:///secret", "content://provider/a", "data:image/png;base64,eA==", "javascript:alert(1)",
            "http://example.com/a.png", "https://user:pass@example.com/a.png", "https://example.com:0/a.png",
            "https://example.com:65536/a.png", "https://example.com/%xx").forEach { target ->
            assertThrows(target, Exception::class.java) { ImagePolicy.resolve("https://example.com/a.md", target) }
        }
        assertThrows(IllegalArgumentException::class.java) { ImagePolicy.resolve("content://local/file", "a.png") }
        assertEquals("https://example.com/a.png",
            ImagePolicy.resolve("content://local/file", "https://example.com/a.png"))
    }

    @Test
    fun `targets include tables and nested images but not raw HTML and code`() {
        val parsed = MarkdownParser().parse(
            "> ![a](a.png)\n\n![again](a.png)\n\n| Image |\n| --- |\n| ![b](b.png) |\n\n" +
                "```\n![not](code.png)\n```\n\n<img src=\"html.png\">\n",
        )
        assertEquals(listOf("a.png", "b.png"), ImagePolicy.targets(parsed))
    }

    @Test
    fun `decode policy bounds dimensions pixels and sampled allocation`() {
        assertEquals(1, ImagePolicy.sampleSize(512, 512))
        assertEquals(2, ImagePolicy.sampleSize(513, 512))
        assertEquals(32, ImagePolicy.sampleSize(16384, 100))
        assertThrows(IllegalArgumentException::class.java) { ImagePolicy.sampleSize(16385, 1) }
        assertThrows(IllegalArgumentException::class.java) { ImagePolicy.sampleSize(8192, 8192) }
        assertThrows(IllegalArgumentException::class.java) { ImagePolicy.sampleSize(-1, 200) }
    }
}
