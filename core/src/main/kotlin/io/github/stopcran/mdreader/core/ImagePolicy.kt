package io.github.stopcran.mdreader.core

import io.github.stopcran.mdreader.core.markdown.MarkdownDocument
import java.net.URI

object ImagePolicy {
    const val MAX_IMAGES = 32
    const val MAX_BYTES = 2 * 1024 * 1024
    const val DOCUMENT_BYTES = 16L * 1024 * 1024
    const val STORE_BYTES = 64L * 1024 * 1024
    const val MAX_DIMENSION = 16_384
    const val MAX_PIXELS = 32L * 1024 * 1024
    const val DECODE_DIMENSION = 512
    private const val MAX_URL_LENGTH = 8192
    private const val MAX_PORT = 65535
    val contentTypes = setOf("image/png", "image/jpeg", "image/webp")

    fun targets(document: MarkdownDocument): List<String> = document.blocks.asSequence().flatMap { block ->
        sequenceOf(block.content).plus(block.table.asSequence().flatten().map { it.content })
    }.flatMap { it.images.asSequence() }.map { it.target }.distinct().toList()

    /** The caller supplies the already-resolved download URL, not a GitHub blob page. */
    fun resolve(base: String, target: String): String {
        require(target.isNotBlank() && target.length <= MAX_URL_LENGTH) { "Invalid image URL" }
        val resolved = URI(base).resolve(URI(target)).normalize()
        val scheme = requireNotNull(resolved.scheme) { "Image URL has no scheme" }.lowercase()
        val uri = URI(scheme + ":" + resolved.toASCIIString().substringAfter(':'))
        require(!uri.isOpaque && uri.scheme in listOf("https", "http") && !uri.host.isNullOrBlank()) {
            "Images require an HTTP(S) URL; local relative images need folder access"
        }
        require(uri.rawUserInfo == null && uri.port in -1..MAX_PORT && uri.port != 0) { "Invalid image authority" }
        require(!URI(base).scheme.equals("https", true) || uri.scheme == "https") { "Insecure image URL" }
        return uri.toASCIIString().substringBefore('#')
    }

    fun checkDimensions(width: Int, height: Int) {
        require(width in 1..MAX_DIMENSION && height in 1..MAX_DIMENSION &&
            width.toLong() * height <= MAX_PIXELS) { "Image dimensions exceed the limit" }
    }

    fun sampleSize(width: Int, height: Int): Int {
        checkDimensions(width, height)
        var sample = 1
        while ((width + sample - 1) / sample > DECODE_DIMENSION ||
            (height + sample - 1) / sample > DECODE_DIMENSION) sample *= 2
        return sample
    }
}
