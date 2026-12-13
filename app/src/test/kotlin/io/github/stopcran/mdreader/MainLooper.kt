package io.github.stopcran.mdreader

import android.os.Looper
import java.time.Duration
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertTrue
import org.robolectric.Shadows

/**
 * Waits for ViewModel work that hops to Dispatchers.IO and back: the paused Robolectric main looper must be
 * pumped for the resumption to run (as SourcesViewModelTest does); compose waitUntil alone does not.
 */
fun pumpMainUntil(message: () -> String, predicate: () -> Boolean) {
    val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
    while (!predicate() && System.nanoTime() < deadline) {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(10))
        Thread.sleep(5)
    }
    assertTrue(message(), predicate())
}
