package io.github.stopcran.mdreader.sources

import android.net.Uri
import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import io.github.stopcran.mdreader.core.DocumentPolicy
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
import org.robolectric.Robolectric
import org.robolectric.shadows.ShadowContentResolver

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

    @Test
    fun `Markdown name does not erase incompatible provider MIME`() {
        val provider = Robolectric.buildContentProvider(TypedProvider::class.java).create().get()
        ShadowContentResolver.registerProviderInternal("typed-provider", provider)
        val resolver = RuntimeEnvironment.getApplication().contentResolver
        val uri = Uri.parse("content://typed-provider/error.md")
        listOf("text/html", "application/pdf", "image/png").forEach { mime ->
            TypedProvider.mime = mime
            Shadows.shadowOf(resolver).registerInputStream(uri, "# Looks like Markdown".byteInputStream())
            val copy = LocalDocuments(resolver).read(uri, 0)
            assertEquals(mime, copy.mime)
            assertThrows(IllegalArgumentException::class.java) { DocumentPolicy.decode(copy.bytes, copy.mime) }
        }
    }

    class TypedProvider : ContentProvider() {
        override fun onCreate() = true
        override fun getType(uri: Uri) = mime
        override fun query(uri: Uri, projection: Array<out String>?, selection: String?,
            selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?,
            selectionArgs: Array<out String>?) = 0
        companion object { var mime = "text/html" }
    }
}
