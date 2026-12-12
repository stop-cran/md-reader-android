package io.github.stopcran.mdreader.sources

import android.content.Intent
import android.net.Uri
import io.github.stopcran.mdreader.core.DocumentSources

sealed interface SourceRequest {
    data class Web(val url: String) : SourceRequest
    data class Local(val uri: Uri, val flags: Int) : SourceRequest
}

object SourceIntents {
    fun request(intent: Intent): SourceRequest? = when (intent.action) {
        Intent.ACTION_MAIN, null -> null
        Intent.ACTION_SEND -> {
            require(intent.type == "text/plain") { "Share a text URL" }
            val text = requireNotNull(intent.getCharSequenceExtra(Intent.EXTRA_TEXT)) {
                "Shared URL is missing"
            }.toString()
            val urls = Regex("""https?://[^\s<>"]+""").findAll(text).take(2).map { it.value }.toList()
            require(urls.size == 1) { "Share exactly one HTTP(S) URL" }
            DocumentSources.alias(urls.single())
            SourceRequest.Web(urls.single())
        }
        Intent.ACTION_VIEW -> {
            val uri = requireNotNull(intent.data) { "Document URI is missing" }
            when (uri.scheme) {
                "http", "https" -> {
                    DocumentSources.alias(uri.toString())
                    SourceRequest.Web(uri.toString())
                }
                "content", "file" -> SourceRequest.Local(uri, intent.flags)
                else -> error("Unsupported document URI")
            }
        }
        else -> error("Unsupported entry action")
    }
}
