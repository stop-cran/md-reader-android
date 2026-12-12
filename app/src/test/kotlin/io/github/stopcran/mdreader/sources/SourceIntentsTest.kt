package io.github.stopcran.mdreader.sources

import android.content.Intent
import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.RuntimeEnvironment
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import android.content.pm.PackageManager
import io.github.stopcran.mdreader.MainActivity

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 35])
class SourceIntentsTest {
    @Test
    fun `share extracts a single URL and view carries local grant flags`() {
        val shared = SourceIntents.request(Intent(Intent.ACTION_SEND).setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, "A document\nhttps://example.com/readme.md#intro"))
        assertEquals(SourceRequest.Web("https://example.com/readme.md#intro"), shared)
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
        val uri = Uri.parse("content://provider/readme.md")
        assertEquals(SourceRequest.Local(uri, flags),
            SourceIntents.request(Intent(Intent.ACTION_VIEW, uri).addFlags(flags)))
    }

    @Test
    fun `repeated views are parsed independently and launcher has no source`() {
        assertNull(SourceIntents.request(Intent(Intent.ACTION_MAIN)))
        val first = SourceIntents.request(Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com/a.md")))
        val second = SourceIntents.request(Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com/b.md")))
        assertEquals(SourceRequest.Web("https://example.com/a.md"), first)
        assertEquals(SourceRequest.Web("https://example.com/b.md"), second)
    }

    @Test
    fun `rejects missing multiple and unsupported shared inputs`() {
        val invalid = listOf(
            Intent(Intent.ACTION_SEND).setType("text/plain"),
            Intent(Intent.ACTION_SEND).setType("text/html").putExtra(Intent.EXTRA_TEXT, "https://example.com/a.md"),
            Intent(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, "https://example.com/a.md https://example.com/b.md"),
            Intent(Intent.ACTION_VIEW, Uri.parse("javascript:alert(1)")),
        )
        invalid.forEach { intent ->
            assertThrows(RuntimeException::class.java) { SourceIntents.request(intent) }
        }
    }

    @Test
    fun `manifest resolves browser share and typed web and local Markdown views`() {
        val intents = listOf(
            Intent(Intent.ACTION_SEND).setType("text/plain"),
            Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse("https://example.com/doc"), "text/markdown"),
            Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com/readme.md")),
            Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse("https://example.com/readme.md"), "text/plain"),
            Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse("content://provider/document/123"), "text/plain"),
            Intent(Intent.ACTION_VIEW, Uri.parse("file:///sdcard/readme.md")),
        )
        val packageManager = RuntimeEnvironment.getApplication().packageManager
        intents.forEach { intent ->
            val activities = packageManager.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
            assertTrue(intent.toString(), activities.any { it.activityInfo.name == MainActivity::class.java.name })
        }
    }

    @Test
    fun `manifest resolves dotted GitHub and generic Markdown paths and uppercase extensions`() {
        val manager = RuntimeEnvironment.getApplication().packageManager
        listOf(
            "https://github.com/o/r/blob/v1.2/README.md",
            "https://github.com/o/r/blob/main/.github/README.md",
            "https://github.com/o/user.github.io/blob/next.js/v1.2/.github/my.notes.MD",
            "https://github.com/o/next.js/raw/main/README.MARKDOWN",
            "https://raw.githubusercontent.com/o/user.github.io/v1.2/.github/my.notes.MD",
            "https://example.com/o/r/v1.2/README.md",
            "https://example.com/files/my.notes.md",
            "https://example.com/a.b/readme.markdown",
            "https://example.com/README.MD",
            "https://example.com/a.b.c/readme.MARKDOWN",
            "content://provider/a.b/my.notes.MD",
        ).forEach { url ->
            listOf(null, "text/plain").forEach { mime ->
                val intent = Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(url), mime)
                    .addCategory(Intent.CATEGORY_BROWSABLE)
                assertTrue(intent.toString(), manager.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
                    .any { it.activityInfo.name == MainActivity::class.java.name })
            }
        }
    }

    @Test
    fun `manifest does not capture GitHub issues trees or generic non Markdown web views`() {
        val manager = RuntimeEnvironment.getApplication().packageManager
        listOf("https://github.com/o/r/issues/1", "https://github.com/o/r/tree/main",
            "https://example.com/o/r/main/picture.png").forEach { url ->
            listOf(null, "text/plain").forEach { mime ->
                val intent = Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(url), mime)
                    .addCategory(Intent.CATEGORY_BROWSABLE)
                assertFalse(intent.toString(), manager.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
                    .any { it.activityInfo.name == MainActivity::class.java.name })
            }
        }
    }
}
