package io.github.stopcran.mdreader.sources

import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import io.github.stopcran.mdreader.core.DocumentPolicy

data class LocalCopy(val title: String, val bytes: ByteArray, val mime: String?, val permissionWarning: Boolean)

class LocalDocuments(private val resolver: ContentResolver) {
    fun read(uri: Uri, flags: Int): LocalCopy {
        val mime = resolver.getType(uri)
        val title = name(uri)
        require(mime in MARKDOWN_TYPES || title.endsWith(".md", true) || title.endsWith(".markdown", true)) {
            "Choose a .md or .markdown document"
        }
        val warning = if (uri.scheme == "content") !persist(uri, flags) else false
        val bytes = requireNotNull(resolver.openInputStream(uri)) { "Provider cannot open this document" }
            .use { DocumentPolicy.readBounded(it) }
        val checkedMime = mime?.takeIf { it in MARKDOWN_TYPES }
        return LocalCopy(title, bytes, checkedMime, warning)
    }

    fun persist(uri: Uri, flags: Int): Boolean {
        if (flags and Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION == 0 ||
            flags and Intent.FLAG_GRANT_READ_URI_PERMISSION == 0
        ) return false
        return try {
            resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            true
        } catch (failure: SecurityException) {
            android.util.Log.w("MDReader", "Provider declined persistent permission", failure)
            false
        }
    }

    private fun name(uri: Uri): String {
        if (uri.scheme == "content") {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) return cursor.getString(0).orEmpty()
            }
        }
        return uri.lastPathSegment.orEmpty()
    }

    companion object {
        val MARKDOWN_TYPES = setOf("text/markdown", "text/x-markdown", "text/plain")
    }
}
