package io.github.stopcran.mdreader.core

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction

private const val HEX_RADIX = 16
private val MALFORMED_ESCAPE = Regex("%(?![0-9A-Fa-f]{2})")
private val DECODE_TOKEN = Regex("%([0-9A-Fa-f]{2})|[^%]+")

/** Decode once as strict UTF-8, keeping literal '+' unchanged. */
internal fun decodePercentEncodedUtf8(value: String): String? {
    if (MALFORMED_ESCAPE.containsMatchIn(value)) return null
    val output = ByteArrayOutputStream()
    DECODE_TOKEN.findAll(value).forEach { token ->
        val escape = token.groups[1]?.value
        val bytes = if (escape != null) byteArrayOf(escape.toInt(HEX_RADIX).toByte()) else token.value.toByteArray()
        output.write(bytes)
    }
    return try {
        Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(output.toByteArray())).toString()
    } catch (_: CharacterCodingException) {
        null
    }
}
