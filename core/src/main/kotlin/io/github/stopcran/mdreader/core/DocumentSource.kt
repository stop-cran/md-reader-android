package io.github.stopcran.mdreader.core

import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

data class DocumentSource(
    val identity: String,
    val sourceUrl: String,
    val downloadUrl: String,
    val fragment: String?,
    val title: String,
    val aliases: List<String> = emptyList(),
)

data class GitHubLocation(val owner: String, val repository: String, val ref: String, val path: String)

fun interface GitHubRefResolver {
    fun resolve(owner: String, repository: String, refAndPath: List<String>): GitHubLocation
}

enum class SourceKind { WEB, GITHUB_DOCUMENT, GITHUB_TREE, LOCAL }

object DocumentSources {
    private const val HTTPS_PORT = 443
    private const val HTTP_PORT = 80
    private const val MAX_PORT = 65535
    private const val BLOB_PREFIX = 3
    private const val MIN_RAW_SEGMENTS = 4
    private const val MIN_BLOB_SEGMENTS = 5
    private const val HEX_RADIX = 16
    private val UNRESERVED = Regex("[a-zA-Z0-9._~-]")
    fun classify(value: String): SourceKind {
        val uri = checkedUri(value)
        if (uri.scheme == "content" || uri.scheme == "file") return SourceKind.LOCAL
        val parts = segments(uri)
        return when {
            uri.host.equals("github.com", true) && parts.getOrNull(2) == "tree" -> SourceKind.GITHUB_TREE
            uri.host.equals("raw.githubusercontent.com", true) -> SourceKind.GITHUB_DOCUMENT
            uri.host.equals("github.com", true) && parts.getOrNull(2) in listOf("blob", "raw") ->
                SourceKind.GITHUB_DOCUMENT
            else -> SourceKind.WEB
        }
    }

    fun resolve(value: String, resolver: GitHubRefResolver): DocumentSource {
        val uri = checkedUri(value)
        val fragment = uri.rawFragment
        val original = alias(value)
        val kind = classify(value)
        require(kind != SourceKind.GITHUB_TREE) { "GitHub folders will be supported in a later update" }
        if (kind != SourceKind.GITHUB_DOCUMENT) {
            return DocumentSource(original, original, original, fragment, segments(uri).lastOrNull() ?: original)
        }
        val defaultPort = if (uri.scheme == "https") HTTPS_PORT else HTTP_PORT
        require(uri.port == -1 || uri.port == defaultPort) { "Unsupported GitHub port" }
        val parts = segments(uri)
        val rawHost = uri.host.equals("raw.githubusercontent.com", true)
        require(parts.size >= if (rawHost) MIN_RAW_SEGMENTS else MIN_BLOB_SEGMENTS) {
            "Incomplete GitHub document URL"
        }
        require(parts.take(2).none { '/' in it || it in listOf(".", "..") }) { "Invalid GitHub repository" }
        val tail = parts.drop(if (rawHost) 2 else BLOB_PREFIX)
        val location = resolver.resolve(parts[0], parts[1], tail)
        require(location.ref.isNotBlank() && location.path.isNotBlank()) { "Incomplete GitHub document" }
        val pathParts = githubDocumentPath(tail, location)
        val owner = location.owner.lowercase()
        val repository = location.repository.lowercase()
        val identity = "github:$owner/$repository/${encode(location.ref)}/${encode(location.path)}"
        val encodedPath = pathParts.joinToString("/") { encode(it) }
        val download = "https://raw.githubusercontent.com/${encode(owner)}/${encode(repository)}/" +
            "${encode(location.ref)}/$encodedPath"
        val tailPath = (location.ref.split('/') + pathParts).joinToString("/") { encode(it) }
        val equivalent = mutableListOf(
            download,
            "https://github.com/${encode(owner)}/${encode(repository)}/blob/${encode(location.ref)}/$encodedPath",
            "https://github.com/${encode(owner)}/${encode(repository)}/raw/${encode(location.ref)}/$encodedPath",
        )
        if (tail.none { '/' in it }) {
            equivalent.add("https://raw.githubusercontent.com/${encode(owner)}/${encode(repository)}/$tailPath")
            equivalent.add("https://github.com/${encode(owner)}/${encode(repository)}/blob/$tailPath")
            equivalent.add("https://github.com/${encode(owner)}/${encode(repository)}/raw/$tailPath")
        }
        return DocumentSource(identity, original, download, fragment, location.path.substringAfterLast('/'), equivalent)
    }

    fun alias(value: String): String {
        val uri = checkedUri(value)
        val normalized = withoutFragment(uri)
        if (!uri.isGitHub()) {
            return normalized
        }
        val canonical = URI(normalized)
        val path = canonical.rawPath.orEmpty().split('/').mapIndexed { index, segment ->
            if (index in 1..2) segment.lowercase() else segment
        }.joinToString("/")
        val upgrade = canonical.scheme == "http" && uri.port in listOf(-1, HTTP_PORT)
        val scheme = if (upgrade) "https" else canonical.scheme
        return "$scheme://${canonical.rawAuthority}${path.ifEmpty { "/" }}" +
            (canonical.rawQuery?.let { "?$it" } ?: "")
    }

    fun fragment(value: String): String? = checkedUri(value).rawFragment

    fun isMarkdownLink(value: String): Boolean {
        require(URI(value.trim()).scheme?.lowercase() in listOf("http", "https")) {
            "Only absolute HTTP(S) reader links are supported; relative links require a later update"
        }
        val path = checkedUri(value).path.orEmpty().lowercase()
        return path.endsWith(".md") || path.endsWith(".markdown")
    }

    fun encode(value: String): String = URLEncoder.encode(value, StandardCharsets.UTF_8.name())
        .replace("+", "%20")

    private fun checkedUri(value: String): URI {
        val parsed = URI(value.trim())
        val uri = if (parsed.scheme != null) {
            URI(parsed.scheme.lowercase() + ":" + value.trim().substringAfter(':'))
        } else {
            parsed
        }
        require(!uri.isOpaque && uri.scheme in listOf("http", "https", "content", "file")) {
            "Use an HTTP(S) URL or a local document"
        }
        require(uri.rawUserInfo == null) { "URLs containing credentials are not supported" }
        if (uri.scheme in listOf("http", "https")) {
            require(!uri.host.isNullOrBlank()) { "URL host is missing" }
            require(uri.port in -1..MAX_PORT && uri.port != 0) { "Invalid URL port" }
        }
        require(uri.rawPath.orEmpty().split('/').none { it.equals("%2e%2e", true) }) {
            "Encoded parent path is not supported"
        }
        if (uri.isGitHub()) {
            require(decodePercentEncodedUtf8(uri.rawPath.orEmpty()) != null) { "Invalid UTF-8 in URL path" }
        }
        return uri
    }

    private fun withoutFragment(uri: URI): String {
        val host = uri.host
        if (host == null) return uri.toASCIIString().substringBefore('#')
        val scheme = uri.scheme.lowercase()
        val defaultPort = if (scheme == "https") HTTPS_PORT else HTTP_PORT
        val port = if (uri.port == defaultPort) -1 else uri.port
        val authority = host.lowercase() + if (port == -1) "" else ":$port"
        val path = normalizedEscapes(URI(uri.toASCIIString()).normalize().rawPath.orEmpty().ifEmpty { "/" })
        return "$scheme://$authority$path" + (uri.rawQuery?.let { "?$it" } ?: "")
    }

    private fun normalizedEscapes(path: String): String = Regex("%[0-9a-fA-F]{2}").replace(path) { match ->
        val character = match.value.substring(1).toInt(HEX_RADIX).toChar()
        if (UNRESERVED.matches(character.toString())) {
            character.toString()
        } else {
            match.value.uppercase()
        }
    }

    private fun segments(uri: URI): List<String> = if (uri.isGitHub()) {
        uri.rawPath.orEmpty().split('/').filter { it.isNotEmpty() }
            .map { requireNotNull(decodePercentEncodedUtf8(it)) }
    } else {
        uri.path.orEmpty().split('/').filter { it.isNotEmpty() }
    }
}

private fun URI.isGitHub(): Boolean =
    host.equals("github.com", true) || host.equals("raw.githubusercontent.com", true)

private fun githubDocumentPath(tail: List<String>, location: GitHubLocation): List<String> {
    val split = (1 until tail.size).singleOrNull { index ->
        tail.take(index).joinToString("/") == location.ref &&
            tail.drop(index).joinToString("/") == location.path
    }
    requireNotNull(split) { "GitHub resolution did not preserve URL segments" }
    val path = tail.drop(split)
    require(path.none { '/' in it }) { "Encoded separators in GitHub document paths are not supported" }
    return path
}
