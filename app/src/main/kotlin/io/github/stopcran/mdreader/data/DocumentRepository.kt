package io.github.stopcran.mdreader.data

import io.github.stopcran.mdreader.core.DocumentPolicy
import io.github.stopcran.mdreader.core.DocumentSource
import io.github.stopcran.mdreader.core.DocumentSources
import io.github.stopcran.mdreader.core.GitHubRefResolver
import io.github.stopcran.mdreader.core.StorePolicy
import io.github.stopcran.mdreader.core.RefreshDecision
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.net.HttpURLConnection

data class OpenDocument(val source: DocumentSource, val text: String, val fetchedAt: Long, val stored: Boolean)

class DocumentRepository(
    private val database: DocumentDatabase,
    private val directory: File,
    private val http: HttpTransport,
    private val resolver: GitHubRefResolver,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    init {
        check(directory.isDirectory || directory.mkdirs()) { "Cannot create persistent document directory" }
        val retained = database.documents().files().toSet()
        directory.listFiles()?.filter { it.name.endsWith(".document") && it.name !in retained }?.forEach {
            if (!it.delete()) android.util.Log.w("MDReader", "Obsolete document bytes retained until next cleanup")
        }
    }

    fun open(url: String): OpenDocument {
        cached(url)?.let { return it }
        val resolved = DocumentSources.resolve(url, resolver)
        require(resolved.downloadUrl.startsWith("http")) { "Local document must be opened through the document picker" }
        val response = http.get(resolved.downloadUrl, emptyMap())
        require(response.status == HttpURLConnection.HTTP_OK) { "Download failed (HTTP ${response.status})" }
        return synchronized(this) {
            val dao = database.documents()
            if (dao.document(resolved.identity) != null) {
                dao.alias(SourceAlias(resolved.sourceUrl, resolved.identity))
                requireNotNull(cached(resolved.sourceUrl))
            } else {
                publish(resolved, response, clock())
            }
        }
    }

    @Synchronized
    fun cached(url: String): OpenDocument? {
        val alias = DocumentSources.alias(url)
        val dao = database.documents()
        val record = dao.identity(alias)?.let { dao.document(it) }
        if (record != null) {
            val document = read(record, DocumentSources.fragment(url))
            dao.save(record.copy(lastOpened = clock()))
            return document
        }
        return null
    }

    @Synchronized
    fun importLocal(url: String, title: String, bytes: ByteArray, mime: String?): OpenDocument {
        val alias = DocumentSources.alias(url)
        val source = DocumentSource(alias, alias, alias, DocumentSources.fragment(url), title)
        DocumentPolicy.decode(bytes, mime)
        return publish(source, HttpResult(HttpURLConnection.HTTP_OK, bytes, mime, null, null), clock())
    }

    fun refresh(document: OpenDocument): OpenDocument {
        if (!document.source.downloadUrl.startsWith("http")) return document
        val old = synchronized(this) {
            requireNotNull(database.documents().document(document.source.identity)) { "Stored document is missing" }
        }
        val headers = buildMap {
            old.etag?.let { put("If-None-Match", it) }
            old.lastModified?.let { put("If-Modified-Since", it) }
        }
        val response = http.get(old.downloadUrl, headers)
        return applyRefresh(document, old, response)
    }

    @Synchronized
    private fun applyRefresh(document: OpenDocument, old: DocumentRecord, response: HttpResult): OpenDocument {
        val dao = database.documents()
        val current = requireNotNull(dao.document(old.identity)) { "Stored document is missing" }
        val decision = StorePolicy.refresh(response.status, hasStoredCopy = true, validDocument = true)
        return if (current.fileName != old.fileName || current.fetchedAt != old.fetchedAt) {
            read(current, document.source.fragment)
        } else if (decision == RefreshDecision.REVALIDATE) {
            val updated = current.copy(fetchedAt = clock(), etag = response.etag ?: current.etag,
                lastModified = response.lastModified ?: current.lastModified)
            dao.save(updated)
            document.copy(fetchedAt = updated.fetchedAt, stored = false)
        } else {
            require(decision == RefreshDecision.REPLACE) { "Refresh failed (HTTP ${response.status})" }
            require(response.bytes.isNotEmpty()) { "Empty refresh did not replace the offline copy" }
            publish(document.source, response, current.lastOpened)
        }
    }

    @Synchronized
    fun recents(): List<DocumentRecord> = database.documents().recents()

    @Synchronized
    fun removeRecent(identity: String) = database.documents().removeRecent(identity)

    @Synchronized
    fun clearRecents() = database.documents().clearRecents()

    @Synchronized
    fun rememberFolder(uri: String) = database.documents().folder(FolderPermission(uri))

    private fun publish(source: DocumentSource, response: HttpResult, lastOpened: Long?): OpenDocument {
        val text = DocumentPolicy.decode(response.bytes, response.contentType)
        val dao = database.documents()
        val old = dao.document(source.identity)
        val file = File(directory, "${UUID.randomUUID()}.document")
        var published = false
        try {
            FileOutputStream(file).use { stream ->
                stream.write(response.bytes)
                stream.fd.sync()
            }
            val now = clock()
            val record = DocumentRecord(source.identity, source.sourceUrl, source.downloadUrl, source.title,
                file.name, now, response.etag, response.lastModified, response.bytes.size.toLong(), lastOpened)
            database.runInTransaction {
                dao.save(record)
                dao.alias(SourceAlias(source.sourceUrl, source.identity))
                dao.alias(SourceAlias(DocumentSources.alias(source.downloadUrl), source.identity))
                source.aliases.forEach { dao.alias(SourceAlias(DocumentSources.alias(it), source.identity)) }
            }
            published = true
            if (old != null && !File(directory, old.fileName).delete()) {
                android.util.Log.w("MDReader", "Obsolete document bytes retained until next cleanup")
            }
            return OpenDocument(source, text, now, false)
        } finally {
            if (!published && file.exists() && !file.delete()) {
                android.util.Log.w("MDReader", "Unpublished document bytes retained until next cleanup")
            }
        }
    }

    private fun source(record: DocumentRecord, fragment: String?) = DocumentSource(
        record.identity, record.sourceUrl, record.downloadUrl, fragment, record.title,
    )

    private fun read(record: DocumentRecord, fragment: String?): OpenDocument {
        val bytes = File(directory, record.fileName).inputStream().use { DocumentPolicy.readBounded(it) }
        return OpenDocument(source(record, fragment), DocumentPolicy.decode(bytes), record.fetchedAt, true)
    }
}
