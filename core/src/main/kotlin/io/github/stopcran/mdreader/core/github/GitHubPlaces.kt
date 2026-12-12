package io.github.stopcran.mdreader.core.github

import io.github.stopcran.mdreader.core.DocumentSources
import io.github.stopcran.mdreader.core.GitHubLocation
import io.github.stopcran.mdreader.core.decodePercentEncodedUtf8

/** A verified GitHub document or folder; a folder's [GitHubLocation.path] is empty at the repository root. */
data class GitHubPlace(val location: GitHubLocation, val folder: Boolean) {
    val pathSegments: List<String> get() = location.path.split('/').filter { it.isNotEmpty() }
}

/**
 * Identity and canonical URLs for GitHub places (D-006, D-010). Document identities are
 * `github:<owner>/<repository>/<encoded ref>/<encoded path>`; folders use the `github-tree:` prefix and an empty
 * encoded path at the repository root. Owner and repository are lowercased; ref and path keep their case.
 */
object GitHubPlaces {
    const val DOCUMENT_PREFIX = "github:"
    const val FOLDER_PREFIX = "github-tree:"
    private const val IDENTITY_PARTS = 4
    private const val REF_INDEX = 2
    private const val PATH_INDEX = 3

    fun identity(place: GitHubPlace): String {
        val location = place.location
        val prefix = if (place.folder) FOLDER_PREFIX else DOCUMENT_PREFIX
        return prefix + "${location.owner.lowercase()}/${location.repository.lowercase()}/" +
            "${DocumentSources.encode(location.ref)}/${DocumentSources.encode(location.path)}"
    }

    /** Parses an identity produced by [identity] or #5's document resolution; null for other sources. */
    fun parse(identity: String): GitHubPlace? {
        val folder = identity.startsWith(FOLDER_PREFIX)
        val body = when {
            folder -> identity.removePrefix(FOLDER_PREFIX)
            identity.startsWith(DOCUMENT_PREFIX) -> identity.removePrefix(DOCUMENT_PREFIX)
            else -> null
        }
        val parts = body?.split('/')?.takeIf { it.size == IDENTITY_PARTS && it.take(2).none(String::isEmpty) }
        val ref = parts?.get(REF_INDEX)?.let(::decodePercentEncodedUtf8)?.takeIf { it.isNotEmpty() }
        val path = parts?.get(PATH_INDEX)?.let(::decodePercentEncodedUtf8)?.takeIf { validPath(it, folder) }
        return if (parts == null || ref == null || path == null) {
            null
        } else {
            GitHubPlace(GitHubLocation(parts[0], parts[1], ref, path), folder)
        }
    }

    private fun validPath(path: String, folder: Boolean): Boolean = if (path.isEmpty()) {
        folder
    } else {
        path.split('/').none { it.isEmpty() || it == "." || it == ".." }
    }

    /** In-app URL: blob for documents, tree for folders, with the ref as one encoded segment. */
    fun internalUrl(place: GitHubPlace, fragment: String? = null): String =
        githubUrl(place.location, if (place.folder) "tree" else "blob", encodedRef = true, place.pathSegments) +
            fragmentSuffix(fragment)

    /** Browser URL for a non-Markdown file, keeping slash refs unencoded as GitHub renders them. */
    fun externalBlobUrl(location: GitHubLocation, segments: List<String>, fragment: String? = null): String =
        githubUrl(location, "blob", encodedRef = false, segments) + fragmentSuffix(fragment)

    /** Raw base for relative resources of a folder listing (its embedded README), ending in `/`. */
    fun rawFolderBase(location: GitHubLocation): String {
        val path = location.path.split('/').filter { it.isNotEmpty() }
        return "https://raw.githubusercontent.com/${DocumentSources.encode(location.owner.lowercase())}/" +
            "${DocumentSources.encode(location.repository.lowercase())}/${DocumentSources.encode(location.ref)}/" +
            path.joinToString("") { DocumentSources.encode(it) + "/" }
    }

    fun rawFileUrl(folder: GitHubLocation, name: String): String = rawFolderBase(folder) + DocumentSources.encode(name)

    private fun githubUrl(location: GitHubLocation, kind: String, encodedRef: Boolean, segments: List<String>): String {
        val ref = if (encodedRef) {
            DocumentSources.encode(location.ref)
        } else {
            location.ref.split('/').joinToString("/") { DocumentSources.encode(it) }
        }
        val path = segments.joinToString("") { "/" + DocumentSources.encode(it) }
        return "https://github.com/${DocumentSources.encode(location.owner.lowercase())}/" +
            "${DocumentSources.encode(location.repository.lowercase())}/$kind/$ref$path"
    }

    private fun fragmentSuffix(fragment: String?): String = fragment?.let { "#" + safeFragment(it) }.orEmpty()
}

private const val HEX = "0123456789ABCDEF"
private const val NIBBLE_BITS = 4
private const val NIBBLE_MASK = 0x0F
private val FRAGMENT_ALLOWED = Regex("[A-Za-z0-9\\-._~!$&'()*+,;=:@/?]")
private val VALID_ESCAPE = Regex("%[0-9A-Fa-f]{2}")

/** Percent-encodes characters java.net.URI rejects in a fragment, keeping existing valid escapes unchanged. */
internal fun safeFragment(fragment: String): String {
    val output = StringBuilder()
    var index = 0
    while (index < fragment.length) {
        val escape = VALID_ESCAPE.matchAt(fragment, index)
        val character = fragment[index]
        val end = when {
            escape != null -> index + escape.value.length
            character.isHighSurrogate() && index + 1 < fragment.length -> index + 2
            else -> index + 1
        }
        val piece = fragment.substring(index, end)
        if (escape != null || FRAGMENT_ALLOWED.matches(piece)) {
            output.append(piece)
        } else {
            piece.toByteArray(Charsets.UTF_8).forEach { byte ->
                val value = byte.toInt()
                output.append('%').append(HEX[(value shr NIBBLE_BITS) and NIBBLE_MASK])
                    .append(HEX[value and NIBBLE_MASK])
            }
        }
        index = end
    }
    return output.toString()
}
