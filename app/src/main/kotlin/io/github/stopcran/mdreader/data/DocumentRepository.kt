package io.github.stopcran.mdreader.data

import io.github.stopcran.mdreader.core.DocumentPolicy
import io.github.stopcran.mdreader.core.DocumentSource
import io.github.stopcran.mdreader.core.DocumentSources
import io.github.stopcran.mdreader.core.GitHubRefResolver
import io.github.stopcran.mdreader.core.StorePolicy
import io.github.stopcran.mdreader.core.RefreshDecision
import io.github.stopcran.mdreader.core.github.ContentsResponse
import io.github.stopcran.mdreader.core.github.FolderListings
import io.github.stopcran.mdreader.core.github.FolderRequest
import io.github.stopcran.mdreader.core.github.GitHubApi
import io.github.stopcran.mdreader.core.github.GitHubPlace
import io.github.stopcran.mdreader.core.github.GitHubPlaces
import io.github.stopcran.mdreader.core.github.GitHubUrls
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.net.HttpURLConnection
import java.nio.charset.CharacterCodingException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

data class OpenDocument(val source: DocumentSource, val text: String, val fetchedAt: Long, val stored: Boolean)

@Suppress("TooManyFunctions")
class DocumentRepository(
    private val database: DocumentDatabase,
    private val directory: File,
    private val http: HttpTransport,
    private val resolver: GitHubRefResolver,
    private val folders: GitHubFolders = GitHubFolders(http),
    private val clock: () -> Long = System::currentTimeMillis,
) {
    init {
        check(directory.isDirectory || directory.mkdirs()) { "Cannot create persistent document directory" }
        val retained = database.documents().files().toSet()
        directory.listFiles()?.filter { it.name.endsWith(".document") && it.name !in retained }?.forEach {
            if (!it.delete()) android.util.Log.w("MDReader", "Obsolete document bytes retained until next cleanup")
        }
    }

    suspend fun open(url: String): OpenDocument {
        val folder = GitHubUrls.folderRequest(url)
        return cached(url) ?: folder?.let { cached(withoutTrailingSlash(url)) }
            ?: folder?.let { openFolder(url, it) } ?: openDocument(url)
    }

    private fun openDocument(url: String): OpenDocument {
        val resolved = DocumentSources.resolve(url, resolver)
        require(resolved.downloadUrl.startsWith("http")) { "Local document must be opened through the document picker" }
        val response = http.get(resolved.downloadUrl, emptyMap())
        require(response.status == HttpURLConnection.HTTP_OK) { "Download failed (HTTP ${response.status})" }
        return synchronized(this) {
            val dao = database.documents()
            if (dao.document(resolved.identity) != null) {
                dao.alias(SourceAlias(resolved.sourceUrl, resolved.identity))
                requireNotNull(cached(url))
            } else {
                publish(resolved, response, clock(), DocumentPolicy.decode(response.bytes, response.contentType))
            }
        }
    }

    @Synchronized
    fun cached(url: String): OpenDocument? {
        val alias = DocumentSources.alias(url)
        val dao = database.documents()
        val record = dao.identity(alias)?.let { dao.document(it) }
        if (record != null) {
            val document = record.readStored(directory, DocumentSources.fragment(url))
            dao.save(record.copy(lastOpened = clock()))
            return document
        }
        return null
    }

    @Synchronized
    fun importLocal(url: String, title: String, bytes: ByteArray, mime: String?): OpenDocument {
        val alias = DocumentSources.alias(url)
        val source = DocumentSource(alias, alias, alias, DocumentSources.fragment(url), title)
        val text = DocumentPolicy.decode(bytes, mime)
        return publish(source, HttpResult(HttpURLConnection.HTTP_OK, bytes, mime, null, null), clock(), text)
    }

    @Suppress("ReturnCount")
    suspend fun refresh(document: OpenDocument): OpenDocument {
        GitHubPlaces.parse(document.source.identity)?.takeIf { it.folder }?.let { return refreshFolder(document, it) }
        if (!document.source.downloadUrl.startsWith("http")) return document
        val old = synchronized(this) {
            requireNotNull(database.documents().document(document.source.identity)) { "Stored document is missing" }
        }
        val headers = buildMap {
            old.etag?.let { put("If-None-Match", it) }
            old.lastModified?.let { put("If-Modified-Since", it) }
        }
        val response = http.get(old.downloadUrl, headers)
        val text = if (response.status == HttpURLConnection.HTTP_OK) response.refreshText() else null
        return applyRefresh(document, old, response, text)
    }

    @Synchronized
    private fun applyRefresh(
        document: OpenDocument,
        old: DocumentRecord,
        response: HttpResult,
        text: Result<String>?,
    ): OpenDocument {
        val dao = database.documents()
        val current = requireNotNull(dao.document(old.identity)) { "Stored document is missing" }
        val decision = StorePolicy.refresh(response.status, hasStoredCopy = true, validDocument = true)
        return if (current.fileName != old.fileName || current.fetchedAt != old.fetchedAt) {
            current.readStored(directory, document.source.fragment)
        } else if (decision == RefreshDecision.REVALIDATE) {
            val updated = current.copy(fetchedAt = clock(), etag = response.etag ?: current.etag,
                lastModified = response.lastModified ?: current.lastModified)
            dao.save(updated)
            document.copy(fetchedAt = updated.fetchedAt, stored = false)
        } else {
            require(decision == RefreshDecision.REPLACE) { "Refresh failed (HTTP ${response.status})" }
            // Obsolete responses cannot fail a newer saved opening, even if their bytes are invalid.
            publish(document.source, response, current.lastOpened, requireNotNull(text).getOrThrow())
        }
    }

    /**
     * GitHub folder (D-010): a generated listing published like a document, with the listing request's ETag. A
     * listing whose README failed temporarily is saved without validators, so the next refresh fetches it in full;
     * the missing validators are also its incompleteness marker. Opening a saved folder through a new alias
     * publishes the listing just fetched instead of a second request, unless that would replace a complete copy
     * with an incomplete one.
     */
    private suspend fun openFolder(url: String, request: FolderRequest): OpenDocument {
        val contents = folders.load(request)
        val generated = folders.markdown(contents.location, contents.listing)
        val text = generated.text
        val place = GitHubPlace(contents.location, folder = true)
        val aliases = buildList {
            val canonical = GitHubPlaces.internalUrl(place)
            add(canonical)
            add(url)
            add(withoutTrailingSlash(url))
            val repository = canonical.substringBefore("/tree/")
            val tail = request.refAndPath
            if (tail == null) {
                add(repository)
            } else if (tail.none { '/' in it }) {
                add("$repository/tree/" + tail.joinToString("/") { DocumentSources.encode(it) })
            }
        }
        val source = DocumentSource(GitHubPlaces.identity(place), DocumentSources.alias(url),
            GitHubPlaces.rawFolderBase(contents.location), DocumentSources.fragment(url),
            FolderListings.title(contents.location), aliases)
        val response = HttpResult(HttpURLConnection.HTTP_OK, text.toByteArray(), FOLDER_MIME,
            contents.etag.takeIf { generated.complete }, contents.lastModified.takeIf { generated.complete })
        // A cancelled opening publishes nothing.
        currentCoroutineContext().ensureActive()
        return synchronized(this) {
            val dao = database.documents()
            val existing = dao.document(source.identity)
            when {
                existing == null -> publish(source, response, clock(), text)
                // Same rule as refresh: an incomplete fetch replaces only an incomplete (validator-less) copy.
                generated.complete || existing.etag == null && existing.lastModified == null ->
                    publish(source.copy(sourceUrl = existing.sourceUrl), response, clock(), text)
                else -> {
                    dao.alias(SourceAlias(source.sourceUrl, source.identity))
                    requireNotNull(cached(url))
                }
            }
        }
    }

    /**
     * Revalidates the listing with its ETag; a 304 keeps the copy, failures keep it and report (D-007). A listing
     * whose README failed temporarily never replaces a complete saved copy; it only replaces an incomplete one.
     */
    private suspend fun refreshFolder(document: OpenDocument, place: GitHubPlace): OpenDocument {
        val old = synchronized(this) {
            requireNotNull(database.documents().document(document.source.identity)) { "Stored document is missing" }
        }
        val headers = buildMap {
            old.etag?.let { put("If-None-Match", it) }
            old.lastModified?.let { put("If-Modified-Since", it) }
        }
        val response = folders.fetch(place.location, headers)
        GitHubApi.checkLimit(response.status)
        var complete = true
        val text = if (response.status == HttpURLConnection.HTTP_OK) {
            try {
                val parsed = FolderListings.parse(response.bytes.toString(Charsets.UTF_8), place.location.path)
                require(parsed is ContentsResponse.Folder) { "GitHub folder is now a file" }
                val generated = folders.markdown(place.location, parsed.listing)
                complete = generated.complete
                require(complete || old.etag == null && old.lastModified == null) {
                    "README could not be downloaded; the saved copy is kept"
                }
                Result.success(generated.text)
            } catch (failure: IllegalArgumentException) {
                Result.failure(failure)
            }
        } else {
            null
        }
        val bytes = text?.getOrNull()?.toByteArray() ?: byteArrayOf()
        val generated = response.copy(bytes = bytes, contentType = FOLDER_MIME,
            etag = response.etag.takeIf { complete }, lastModified = response.lastModified.takeIf { complete })
        currentCoroutineContext().ensureActive()
        return applyRefresh(document, old, generated, text)
    }

    @Synchronized
    fun recents(): List<DocumentRecord> = database.documents().recents()

    @Synchronized
    fun removeRecent(identity: String) = database.documents().removeRecent(identity)

    @Synchronized
    fun clearRecents() = database.documents().clearRecents()

    @Synchronized
    fun rememberFolder(uri: String) = database.documents().folder(FolderPermission(uri))

    private fun publish(source: DocumentSource, response: HttpResult, lastOpened: Long?, text: String): OpenDocument {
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

}

private const val FOLDER_MIME = "text/markdown"

/** `…/tree/main/docs/` and `…/docs` name the same GitHub folder; the fragment is kept. */
private fun withoutTrailingSlash(url: String): String {
    val base = url.substringBefore('#')
    if ('?' in base) return url
    return base.trimEnd('/') + url.substring(base.length)
}

private fun HttpResult.refreshText(): Result<String> = try {
    val text = DocumentPolicy.decode(bytes, contentType)
    require(text.isNotEmpty()) { "Empty refresh did not replace the offline copy" }
    Result.success(text)
} catch (failure: IllegalArgumentException) {
    Result.failure(failure)
} catch (failure: CharacterCodingException) {
    Result.failure(failure)
}

private fun DocumentRecord.readStored(directory: File, fragment: String?): OpenDocument {
    val bytes = File(directory, fileName).inputStream().use { DocumentPolicy.readBounded(it) }
    val source = DocumentSource(identity, sourceUrl, downloadUrl, fragment, title)
    return OpenDocument(source, DocumentPolicy.decode(bytes), fetchedAt, true)
}
