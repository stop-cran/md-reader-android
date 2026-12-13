package io.github.stopcran.mdreader

import android.content.Context
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.rules.ExternalResource
import org.robolectric.RuntimeEnvironment

/**
 * Resets the real application's storage around tests that launch [MainActivity], so a saved navigation stack,
 * stored document or setting cannot leak into another test. The application and its open database are reused
 * across tests here, so data is cleared in place rather than closed or deleted. Use as the outermost rule:
 * [after] then runs once the Activity is destroyed.
 */
class ResetAppStorage : ExternalResource() {
    override fun before() = reset()

    override fun after() = reset()

    private fun reset() {
        val application = RuntimeEnvironment.getApplication() as MdReaderApplication
        // Room rejects the Robolectric test (main) thread.
        val executor = Executors.newSingleThreadExecutor()
        try {
            executor.submit { application.database.clearAllTables() }.get(10, TimeUnit.SECONDS)
        } finally {
            executor.shutdown()
        }
        listOf("documents", "images").forEach { name ->
            File(application.filesDir, name).listFiles()?.forEach { it.deleteRecursively() }
        }
        application.getSharedPreferences("reader-settings", Context.MODE_PRIVATE).edit().clear().apply()
    }
}
