package io.github.stopcran.mdreader.core.github

import io.github.stopcran.mdreader.core.GitHubLocation
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

enum class EntryType { FOLDER, FILE, SYMLINK, SUBMODULE }

data class FolderEntry(val name: String, val type: EntryType)

/** Validated entries of one GitHub contents-API folder response; [omitted] counts rejected or duplicate entries. */
data class FolderListing(val entries: List<FolderEntry>, val omitted: Int) {
    /** GitHub's contents API returns at most [FolderListings.CONTENTS_API_LIMIT] entries per folder. */
    val possiblyTruncated: Boolean get() = entries.size + omitted >= FolderListings.CONTENTS_API_LIMIT
}

/** README embedded below a listing: its text, or why it is not shown. */
sealed interface Readme {
    data class Shown(val name: String, val text: String) : Readme
    data class Unavailable(val name: String, val reason: String) : Readme
}

/** Result of parsing a contents-API response for a requested folder path. */
sealed interface ContentsResponse {
    data class Folder(val listing: FolderListing) : ContentsResponse
    data object File : ContentsResponse
}

/**
 * Parses GitHub contents-API folder responses and renders them as generated Markdown (D-010). Names are untrusted:
 * entries whose name is empty, `.`/`..`, contains `/`, control or format (bidi, zero-width) characters, or whose path
 * is not the requested folder plus the name are omitted. All links are absolute github.com URLs built from validated
 * names.
 */
object FolderListings {
    const val CONTENTS_API_LIMIT = 1000
    private val README = Regex("(?i)readme\\.(md|markdown)")
    private val MARKDOWN = listOf(".md", ".markdown")
    private val json = Json { ignoreUnknownKeys = true }

    /** @throws IllegalArgumentException for malformed JSON or an unexpected shape. */
    fun parse(body: String, folderPath: String): ContentsResponse {
        val element = try {
            json.parseToJsonElement(body)
        } catch (failure: SerializationException) {
            throw IllegalArgumentException("Malformed GitHub folder listing", failure)
        }
        if (element is JsonObject) {
            require(element.string("type") in listOf("file", "symlink", "submodule")) {
                "Unexpected GitHub contents response"
            }
            return ContentsResponse.File
        }
        require(element is JsonArray) { "Unexpected GitHub contents response" }
        val prefix = if (folderPath.isEmpty()) "" else "$folderPath/"
        val seen = mutableSetOf<String>()
        val entries = element.mapNotNull { item -> (item as? JsonObject)?.let { entry(it, prefix, seen) } }
        val sorted = entries.sortedWith(compareBy<FolderEntry> { it.type != EntryType.FOLDER }
            .thenBy { it.name.lowercase() }.thenBy { it.name })
        return ContentsResponse.Folder(FolderListing(sorted, element.size - entries.size))
    }

    private fun entry(entry: JsonObject, prefix: String, seen: MutableSet<String>): FolderEntry? {
        val name = entry.string("name")
        val type = when (entry.string("type")) {
            "dir" -> EntryType.FOLDER
            "file" -> EntryType.FILE
            "symlink" -> EntryType.SYMLINK
            "submodule" -> EntryType.SUBMODULE
            else -> null
        }
        val valid = name != null && type != null && name !in listOf("", ".", "..") && '/' !in name &&
            name.codePoints().noneMatch(::hidden) &&
            entry.string("path") == prefix + name && seen.add(name)
        return if (valid) FolderEntry(requireNotNull(name), requireNotNull(type)) else null
    }

    /** The README GitHub would show below the listing: `README.md` first, then other Markdown READMEs by name. */
    fun readmeName(listing: FolderListing): String? = listing.entries
        .filter { it.type == EntryType.FILE && README.matches(it.name) }
        .sortedWith(compareBy<FolderEntry> { it.name != "README.md" }.thenBy { it.name })
        .firstOrNull()?.name

    /** Display title; control and format characters are replaced like in [visible]. */
    fun title(folder: GitHubLocation): String =
        visible(folder.path.substringAfterLast('/').ifEmpty { folder.repository })

    /**
     * Untrusted location text for display: control and format (bidi, zero-width) characters, which entries omit,
     * are shown as U+FFFD, since a title, ref or path cannot be omitted.
     */
    private fun visible(text: String): String = buildString {
        text.codePoints().forEach { point ->
            if (hidden(point)) append('\uFFFD') else appendCodePoint(point)
        }
    }

    /** Control or format (bidi, zero-width) code point; by code point so supplementary ones (e.g. U+E0001) count. */
    private fun hidden(point: Int): Boolean = Character.isISOControl(point) || Character.getType(point) == FORMAT

    fun markdown(folder: GitHubLocation, listing: FolderListing, readme: Readme?): String = buildString {
        val place = GitHubPlace(folder, folder = true)
        val repository = GitHubPlace(folder.copy(path = ""), folder = true)
        // Not a heading: README anchors must keep the slugs GitHub gives them, without a listing title before them.
        appendLine("**${escape(title(folder))}**")
        appendLine()
        val name = escape(visible("${folder.owner}/${folder.repository}"))
        append("Folder in [$name](<${GitHubPlaces.internalUrl(repository)}>)")
        append(" at ${escape(visible(folder.ref))}")
        if (folder.path.isNotEmpty()) append(": ${escape(visible(folder.path))}")
        appendLine()
        appendLine()
        val segments = place.pathSegments
        if (segments.isNotEmpty()) {
            val parent = folder.copy(path = segments.dropLast(1).joinToString("/"))
            appendLine("- [${escape("../")}](<${GitHubPlaces.internalUrl(GitHubPlace(parent, folder = true))}>)")
        }
        listing.entries.forEach { entry -> appendLine("- ${entryLink(folder, entry)}") }
        if (listing.entries.isEmpty()) appendLine("This folder is empty.")
        appendLine()
        if (listing.omitted > 0) {
            appendLine("${listing.omitted} entries with unsupported names or types are not shown.")
            appendLine()
        }
        if (listing.possiblyTruncated) {
            appendLine("GitHub lists at most 1,000 entries per folder, so this listing may be incomplete.")
            appendLine()
        }
        when (readme) {
            is Readme.Shown -> {
                appendLine("---")
                appendLine()
                append(readme.text)
                if (!readme.text.endsWith("\n")) appendLine()
            }
            is Readme.Unavailable -> appendLine("${escape(readme.name)} is not shown: ${escape(readme.reason)}")
            null -> Unit
        }
    }

    private fun entryLink(folder: GitHubLocation, entry: FolderEntry): String {
        val segments = GitHubPlace(folder, folder = true).pathSegments + entry.name
        val location = folder.copy(path = segments.joinToString("/"))
        val markdown = MARKDOWN.any { entry.name.lowercase().endsWith(it) }
        val (label, url) = when {
            entry.type == EntryType.FOLDER -> "${entry.name}/" to GitHubPlaces.internalUrl(GitHubPlace(location, true))
            entry.type == EntryType.FILE && markdown ->
                entry.name to GitHubPlaces.internalUrl(GitHubPlace(location, false))
            else -> entry.name to GitHubPlaces.externalBlobUrl(folder, segments)
        }
        val note = when (entry.type) {
            EntryType.SYMLINK -> " (symbolic link)"
            EntryType.SUBMODULE -> " (submodule)"
            else -> ""
        }
        return "[${escape(label)}](<$url>)$note"
    }

    /** Backslash-escapes every ASCII punctuation character, so untrusted text stays literal inline text. */
    fun escape(text: String): String = buildString {
        text.forEach { character ->
            if (character.code < ASCII_LIMIT && !character.isLetterOrDigit() && !character.isWhitespace()) {
                append('\\')
            }
            append(character)
        }
    }

    private const val ASCII_LIMIT = 128
    private const val FORMAT = Character.FORMAT.toInt()

    private fun JsonObject.string(key: String): String? =
        (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
}
