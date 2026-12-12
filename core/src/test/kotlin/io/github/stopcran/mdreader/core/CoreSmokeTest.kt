package io.github.stopcran.mdreader.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class CoreSmokeTest {
    @Test
    fun `serialization works on the JVM without Android`() {
        val fixture = Fixture("# Markdown\nA paragraph.")

        val encoded = Json.encodeToString(fixture)

        assertEquals(fixture, Json.decodeFromString<Fixture>(encoded))
    }

    @Serializable
    private data class Fixture(val text: String)
}
