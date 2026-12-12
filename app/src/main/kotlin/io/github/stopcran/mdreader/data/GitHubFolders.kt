package io.github.stopcran.mdreader.data

import io.github.stopcran.mdreader.core.DocumentPolicy
import io.github.stopcran.mdreader.core.DocumentSources
import io.github.stopcran.mdreader.core.GitHubLocation
import io.github.stopcran.mdreader.core.github.ContentsResponse
import io.github.stopcran.mdreader.core.github.FolderListing
import io.github.stopcran.mdreader.core.github.FolderListings
import io.github.stopcran.mdreader.core.github.FolderRequest
import io.github.stopcran.mdreader.core.github.GitHubApi
import io.github.stopcran.mdreader.core.github.GitHubPlaces
import io.github.stopcran.mdreader.core.github.Readme
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.IOException
import java.nio.charset.CharacterCodingException

/** The requested GitHub path is a file, so it is opened by an external handler at [url] instead (D-010). */
class OpenExternally(val url: String) : IllegalArgumentException("GitHub path is a file, not a folder")

data class FolderContents(
    val location: GitHubLocation,
    val listing: FolderListing,
    val etag: String?,
    val lastModified: String?,
)

/**
 * Public GitHub folders through the unauthenticated contents API (D-010). Like documents (D-006), a slash ref needs
 * exactly one ref/path split that GitHub confirms as a folder; each split costs one API request, which also returns
 * the listing. A repository root uses its default branch.
 */
class GitHubFolders(private val http: HttpTransport) {
    fun load(folder: FolderRequest): FolderContents {
        val request = folder.copy(owner = folder.owner.lowercase(), repository = folder.repository.lowercase())
        val api = apiBase(request.owner, request.repository)
        val candidates = request.refAndPath?.let { tail ->
            require(tail.size in 1..PublicGitHubResolver.MAX_SEGMENTS) { "Incomplete or excessively nested GitHub URL" }
            (1..tail.size).mapNotNull { length ->
                val path = tail.drop(length)
                if (path.any { '/' in it }) null else tail.take(length).joinToString("/") to path.joinToString("/")
            }
        } ?: listOf(defaultBranch(api) to "")
        val folders = mutableListOf<FolderContents>()
        val files = mutableListOf<GitHubLocation>()
        candidates.forEach { (ref, path) ->
            val location = GitHubLocation(request.owner, request.repository, ref, path)
            val response = http.get(contentsUrl(location), PublicGitHubResolver.API_HEADERS)
            GitHubApi.check(response.status)
            if (response.status == GitHubApi.OK) {
                when (val parsed = FolderListings.parse(response.bytes.toString(Charsets.UTF_8), path)) {
                    is ContentsResponse.Folder ->
                        folders += FolderContents(location, parsed.listing, response.etag, response.lastModified)
                    ContentsResponse.File -> files += location
                }
            }
        }
        require(folders.size + files.size <= 1) { "Ambiguous GitHub ref and path" }
        folders.singleOrNull()?.let { return it }
        val file = requireNotNull(files.singleOrNull()) { "GitHub folder or ref not found" }
        throw OpenExternally(GitHubPlaces.externalBlobUrl(file, file.path.split('/')))
    }

    /** Conditional listing request for refresh; the caller interprets 304 and failures. */
    fun fetch(location: GitHubLocation, headers: Map<String, String>): HttpResult =
        http.get(contentsUrl(location), PublicGitHubResolver.API_HEADERS + headers)

    /**
     * Generated listing with the folder README below it. README failures are shown in the listing rather than
     * failing it; the result stays within [DocumentPolicy.MAX_BYTES].
     */
    fun markdown(location: GitHubLocation, listing: FolderListing): String {
        val name = FolderListings.readmeName(listing)
        val readme = name?.let { readme(location, it) }
        val text = FolderListings.markdown(location, listing, readme)
        val fitted = if (text.toByteArray().size <= DocumentPolicy.MAX_BYTES || name == null) {
            text
        } else {
            FolderListings.markdown(location, listing, Readme.Unavailable(name, "it exceeds the size limit"))
        }
        return DocumentPolicy.decode(fitted.toByteArray(), "text/markdown")
    }

    private fun readme(location: GitHubLocation, name: String): Readme = try {
        val response = http.get(GitHubPlaces.rawFileUrl(location, name), emptyMap())
        if (response.status == GitHubApi.OK) {
            Readme.Shown(name, DocumentPolicy.decode(response.bytes, response.contentType))
        } else {
            Readme.Unavailable(name, "download failed (HTTP ${response.status})")
        }
    } catch (failure: IOException) {
        Readme.Unavailable(name, failure.message ?: "download failed")
    } catch (failure: CharacterCodingException) {
        Readme.Unavailable(name, failure.message ?: "it is not UTF-8 text")
    } catch (failure: IllegalArgumentException) {
        Readme.Unavailable(name, failure.message ?: "it is not Markdown text")
    }

    private fun defaultBranch(api: String): String {
        val response = http.get(api, PublicGitHubResolver.API_HEADERS)
        GitHubApi.check(response.status)
        require(response.status == GitHubApi.OK) { "GitHub repository not found" }
        val branch = try {
            (Json.parseToJsonElement(response.bytes.toString(Charsets.UTF_8)) as? JsonObject)
                ?.get("default_branch") as? JsonPrimitive
        } catch (failure: SerializationException) {
            throw IllegalArgumentException("Malformed GitHub repository response", failure)
        }
        return requireNotNull(branch?.takeIf { it.isString && it.content.isNotBlank() }?.content) {
            "GitHub repository has no default branch"
        }
    }

    private fun apiBase(owner: String, repository: String) =
        "https://api.github.com/repos/${DocumentSources.encode(owner)}/${DocumentSources.encode(repository)}"

    private fun contentsUrl(location: GitHubLocation): String {
        val path = location.path.split('/').filter { it.isNotEmpty() }.joinToString("") {
            "/" + DocumentSources.encode(it)
        }
        return apiBase(location.owner, location.repository) +
            "/contents$path?ref=${DocumentSources.encode(location.ref)}"
    }
}
