package io.github.stopcran.mdreader.core.github

import io.github.stopcran.mdreader.core.DocumentSources
import io.github.stopcran.mdreader.core.GitHubLocation
import io.github.stopcran.mdreader.core.decodePercentEncodedUtf8
import java.net.URI
import java.net.URISyntaxException

/** Where a link in a displayed document leads (D-010). Only [Internal] and [External] URLs are ever opened. */
sealed interface LinkTarget {
    /** Same-document heading; [fragment] is raw (without `#`) and decoded once by the reader. */
    data class Anchor(val fragment: String) : LinkTarget

    /** Markdown document or GitHub folder, opened in the app through source loading. */
    data class Internal(val url: String) : LinkTarget

    /** Other HTTP(S) target, opened by an external handler. */
    data class External(val url: String) : LinkTarget

    /** Not opened; [reason] is shown to the user. */
    data class Unresolvable(val reason: String) : LinkTarget
}

/** A GitHub folder URL: `tree/<ref and path>` or a repository root, whose [refAndPath] is null (default branch). */
data class FolderRequest(val owner: String, val repository: String, val refAndPath: List<String>?)

object GitHubUrls {
    private const val TREE_PREFIX = 3
    private const val MIN_TREE_SEGMENTS = 4
    private const val ROOT_SEGMENTS = 2
    private const val HTTPS_PORT = 443
    private const val HTTP_PORT = 80

    /** First path segments of github.com pages that are not repositories. */
    private val RESERVED = setOf(
        "about", "account", "apps", "codespaces", "collections", "contact", "customer-stories", "dashboard",
        "enterprise", "events", "explore", "features", "issues", "join", "login", "logout", "marketplace", "new",
        "notifications", "organizations", "orgs", "pricing", "pulls", "readme", "search", "security", "sessions",
        "settings", "site", "sponsors", "team", "topics", "trending", "users",
    )

    /**
     * Returns a folder request for github.com `tree` URLs and repository roots, null for other URLs. Segments are
     * percent-decoded once as strict UTF-8; dot, empty and control-character segments are rejected.
     */
    @Suppress("ReturnCount")
    fun folderRequest(url: String): FolderRequest? {
        val uri = try {
            URI(url.trim())
        } catch (_: URISyntaxException) {
            return null
        }
        val scheme = uri.scheme?.lowercase()
        if (scheme !in listOf("http", "https") || !uri.host.equals("github.com", true)) return null
        val segments = uri.rawPath.orEmpty().split('/').filter { it.isNotEmpty() }
        val tree = segments.getOrNull(2) == "tree"
        val root = segments.size == ROOT_SEGMENTS && segments[0].lowercase() !in RESERVED
        if (!tree && !root) return null
        require(uri.rawUserInfo == null) { "URLs containing credentials are not supported" }
        require(uri.port == -1 || uri.port == if (scheme == "https") HTTPS_PORT else HTTP_PORT) {
            "Unsupported GitHub port"
        }
        require(segments.size >= if (tree) MIN_TREE_SEGMENTS else ROOT_SEGMENTS) { "Incomplete GitHub folder URL" }
        val decoded = segments.map { requireNotNull(decodePercentEncodedUtf8(it)) { "Invalid UTF-8 in URL path" } }
        require(decoded.none { it in listOf(".", "..") || it.any(Char::isISOControl) }) {
            "Invalid GitHub folder path"
        }
        require(decoded.take(2).none { '/' in it }) { "Invalid GitHub repository" }
        return FolderRequest(decoded[0], decoded[1], if (tree) decoded.drop(TREE_PREFIX) else null)
    }
}

/**
 * Resolves link targets the way GitHub does for its rendered Markdown (D-010). [baseIdentity] is the displayed
 * document's identity: GitHub documents and folders resolve relative and root-relative links inside their
 * repository and ref; web documents resolve relative links against their URL; other sources cannot.
 */
object LinkResolver {
    private val SCHEME = Regex("^[A-Za-z][A-Za-z0-9+.-]*:")
    private val MARKDOWN = listOf(".md", ".markdown")

    @Suppress("ReturnCount")
    fun resolve(baseIdentity: String?, target: String): LinkTarget {
        val link = target.trim()
        if (link.isEmpty()) return LinkTarget.Unresolvable("Empty link")
        if (link.startsWith("#")) return LinkTarget.Anchor(link.substring(1))
        if (link.startsWith("//")) return absolute("https:$link")
        SCHEME.find(link)?.let { scheme ->
            val name = scheme.value.dropLast(1).lowercase()
            return if (name in listOf("http", "https")) {
                absolute(link)
            } else {
                LinkTarget.Unresolvable("Unsupported link type \"$name:\"")
            }
        }
        val base = baseIdentity ?: return LinkTarget.Unresolvable("Relative link without a source document")
        GitHubPlaces.parse(base)?.let { return relativeGitHub(it, link) }
        return if (base.startsWith("http://") || base.startsWith("https://")) {
            relativeWeb(base, link)
        } else {
            LinkTarget.Unresolvable("Relative links in local files are not supported yet")
        }
    }

    /**
     * Text a long-press copies for [target] in the document [baseIdentity] opened as [documentUrl]: the URL a tap
     * opens, the document's URL plus the fragment for a same-document link, else the raw target (D-010).
     */
    fun copyText(baseIdentity: String?, documentUrl: String?, target: String): String =
        when (val link = resolve(baseIdentity, target)) {
            is LinkTarget.Internal -> link.url
            is LinkTarget.External -> link.url
            is LinkTarget.Anchor -> baseIdentity?.let(GitHubPlaces::parse)
                ?.let { GitHubPlaces.internalUrl(it, link.fragment) }
                ?: documentUrl?.takeIf { it.startsWith("http://") || it.startsWith("https://") }
                    ?.let { it.substringBefore('#') + "#" + safeFragment(link.fragment) }
                ?: target
            is LinkTarget.Unresolvable -> target
        }

    private fun absolute(url: String): LinkTarget = try {
        val uri = URI(url)
        when {
            uri.rawUserInfo != null -> LinkTarget.Unresolvable("Links containing credentials are not opened")
            uri.host.isNullOrBlank() -> LinkTarget.Unresolvable("Link has no host")
            GitHubUrls.folderRequest(url) != null -> LinkTarget.Internal(url)
            DocumentSources.isMarkdownLink(url) -> LinkTarget.Internal(url)
            else -> LinkTarget.External(url)
        }
    } catch (failure: URISyntaxException) {
        LinkTarget.Unresolvable(failure.reason ?: "Malformed link")
    } catch (failure: IllegalArgumentException) {
        LinkTarget.Unresolvable(failure.message ?: "Malformed link")
    }

    private fun relativeWeb(base: String, link: String): LinkTarget = try {
        val resolved = URI(base).resolve(URI(link))
        if (resolved.rawPath.orEmpty().startsWith("/..")) {
            LinkTarget.Unresolvable("Link points above the site root")
        } else {
            absolute(resolved.toString())
        }
    } catch (failure: URISyntaxException) {
        LinkTarget.Unresolvable(failure.reason ?: "Malformed link")
    } catch (failure: IllegalArgumentException) {
        LinkTarget.Unresolvable(failure.message ?: "Malformed link")
    }

    @Suppress("ReturnCount", "CyclomaticComplexMethod")
    private fun relativeGitHub(base: GitHubPlace, link: String): LinkTarget {
        val fragment = link.substringAfter('#', "").takeIf { '#' in link }
        val path = link.substringBefore('#').substringBefore('?')
        if (path.isEmpty()) {
            return fragment?.let { LinkTarget.Anchor(it) } ?: LinkTarget.Unresolvable("Empty link")
        }
        if ('\\' in path) return LinkTarget.Unresolvable("Backslashes in links are not supported")
        val segments = if (path.startsWith("/")) {
            mutableListOf()
        } else {
            base.pathSegments.let { if (base.folder) it else it.dropLast(1) }.toMutableList()
        }
        val raw = path.split('/').filter { it.isNotEmpty() }
        for (segment in raw) {
            val decoded = decodePercentEncodedUtf8(segment)
                ?: return LinkTarget.Unresolvable("Malformed percent-encoding in link")
            when {
                segment == "." -> Unit
                segment == ".." -> segments.removeLastOrNull()
                    ?: return LinkTarget.Unresolvable("Link points outside the repository")
                decoded == "." || decoded == ".." ->
                    return LinkTarget.Unresolvable("Encoded dot segments in links are not supported")
                '/' in decoded -> return LinkTarget.Unresolvable("Encoded path separators in links are not supported")
                decoded.any(Char::isISOControl) -> return LinkTarget.Unresolvable("Control characters in link")
                else -> segments.add(decoded)
            }
        }
        val last = raw.lastOrNull()
        val folder = segments.isEmpty() || path.endsWith("/") || last == "." || last == ".." ||
            '.' !in segments.last()
        val location = GitHubLocation(base.location.owner, base.location.repository, base.location.ref,
            segments.joinToString("/"))
        return when {
            folder -> LinkTarget.Internal(GitHubPlaces.internalUrl(GitHubPlace(location, folder = true), fragment))
            MARKDOWN.any { segments.last().lowercase().endsWith(it) } ->
                LinkTarget.Internal(GitHubPlaces.internalUrl(GitHubPlace(location, folder = false), fragment))
            else -> LinkTarget.External(GitHubPlaces.externalBlobUrl(location, segments, fragment))
        }
    }
}
