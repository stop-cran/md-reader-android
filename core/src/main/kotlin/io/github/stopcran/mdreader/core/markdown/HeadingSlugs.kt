package io.github.stopcran.mdreader.core.markdown

import java.util.Locale

/** Document-local GitHub heading IDs, including collisions with explicitly suffixed headings. */
internal class HeadingSlugs {
    private val used = mutableSetOf<String>()
    private val suffixes = mutableMapOf<String, Int>()

    fun next(title: String): String {
        val base = buildString {
            title.lowercase(Locale.ROOT).codePoints().forEach { code ->
                when {
                    code == ' '.code -> append('-')
                    code == '-'.code || code == '_'.code || isHeadingCharacter(code) -> appendCodePoint(code)
                }
            }
        }
        var candidate = base
        var suffix = suffixes[base] ?: 0
        while (!used.add(candidate)) {
            suffix++
            candidate = "$base-$suffix"
        }
        suffixes[base] = suffix
        return candidate
    }

    private fun isHeadingCharacter(code: Int): Boolean = when (Character.getType(code)) {
        Character.UPPERCASE_LETTER.toInt(), Character.LOWERCASE_LETTER.toInt(),
        Character.TITLECASE_LETTER.toInt(), Character.MODIFIER_LETTER.toInt(),
        Character.OTHER_LETTER.toInt(), Character.NON_SPACING_MARK.toInt(),
        Character.COMBINING_SPACING_MARK.toInt(), Character.ENCLOSING_MARK.toInt(),
        Character.DECIMAL_DIGIT_NUMBER.toInt(), Character.LETTER_NUMBER.toInt(),
        Character.OTHER_NUMBER.toInt() -> true
        else -> false
    }
}
