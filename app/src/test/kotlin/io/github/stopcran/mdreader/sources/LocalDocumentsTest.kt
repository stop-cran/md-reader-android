package io.github.stopcran.mdreader.sources

import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 35])
class LocalDocumentsTest {
    @Test
    fun `Markdown name is accepted without MIME or persistent permission`() {
        val resolver = RuntimeEnvironment.getApplication().contentResolver
        val uri = Uri.parse("content://test-provider/readme.markdown")
        Shadows.shadowOf(resolver).registerInputStream(uri, "# Local".byteInputStream())
        val local = LocalDocuments(resolver)
        assertFalse(local.persist(uri, 0))
        val copy = local.read(uri, 0)
        assertEquals("readme.markdown", copy.title)
        assertEquals("# Local", copy.bytes.toString(Charsets.UTF_8))
        assertTrue(copy.permissionWarning)
    }

    @Test
    fun `non Markdown names and oversized provider streams are rejected`() {
        val resolver = RuntimeEnvironment.getApplication().contentResolver
        val local = LocalDocuments(resolver)
        assertThrows(IllegalArgumentException::class.java) { local.read(Uri.parse("content://provider/image.png"), 0) }
        val uri = Uri.parse("content://provider/large.md")
        Shadows.shadowOf(resolver).registerInputStream(
            uri, ByteArray(io.github.stopcran.mdreader.core.DocumentPolicy.MAX_BYTES + 1).inputStream(),
        )
        assertThrows(IllegalArgumentException::class.java) { local.read(uri, 0) }
    }
}
