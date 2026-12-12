package io.github.stopcran.mdreader.data

import io.github.stopcran.mdreader.core.DocumentSources
import io.github.stopcran.mdreader.core.GitHubLocation
import io.github.stopcran.mdreader.core.GitHubRefResolver
import io.github.stopcran.mdreader.core.github.GitHubApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.HttpURLConnection

class PublicGitHubResolver(private val http: HttpTransport) : GitHubRefResolver {
    override fun resolve(owner: String, repository: String, refAndPath: List<String>): GitHubLocation {
        require(refAndPath.size in 2..MAX_SEGMENTS) { "Incomplete or excessively nested GitHub URL" }
        val api = "https://api.github.com/repos/${DocumentSources.encode(owner)}/${DocumentSources.encode(repository)}"
        val matches = mutableListOf<GitHubLocation>()
        for (length in 1 until refAndPath.size) {
            if (refAndPath.drop(length).any { '/' in it }) continue
            val ref = refAndPath.take(length).joinToString("/")
            val path = refAndPath.drop(length).joinToString("/")
            val commit = http.get("$api/commits/${DocumentSources.encode(ref)}", API_HEADERS)
            GitHubApi.check(commit.status)
            if (commit.status == HttpURLConnection.HTTP_OK) {
                val encodedPath = refAndPath.drop(length).joinToString("/") { DocumentSources.encode(it) }
                val content = http.get("$api/contents/$encodedPath?ref=${DocumentSources.encode(ref)}", API_HEADERS)
                GitHubApi.check(content.status)
                if (isFile(content)) matches.add(GitHubLocation(owner, repository, ref, path))
            }
        }
        require(matches.size == 1) {
            if (matches.isEmpty()) "GitHub document or ref not found" else "Ambiguous GitHub ref and path"
        }
        return matches.single()
    }

    private fun isFile(content: HttpResult): Boolean {
        if (content.status != HttpURLConnection.HTTP_OK) return false
        val entry = Json.parseToJsonElement(content.bytes.toString(Charsets.UTF_8))
        return entry is JsonObject && entry["type"]?.jsonPrimitive?.content == "file"
    }

    internal companion object {
        const val MAX_SEGMENTS = 16
        val API_HEADERS = mapOf("Accept" to "application/vnd.github+json", "X-GitHub-Api-Version" to "2022-11-28")
    }
}
