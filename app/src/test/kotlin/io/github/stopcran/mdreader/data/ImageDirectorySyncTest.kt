package io.github.stopcran.mdreader.data

import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import java.io.File
import java.io.FileDescriptor
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 35], shadows = [DirectorySyncOs::class])
class ImageDirectorySyncTest {
    @Before
    fun reset() {
        DirectorySyncOs.calls.clear()
        DirectorySyncOs.failureAt = null
        DirectorySyncOs.failure = ErrnoException("injected", OsConstants.EIO)
    }

    @Test
    fun `opens directory read only then fsyncs and closes descriptor`() {
        syncImageDirectory(File("images"))
        assertEquals(listOf("open", "fsync", "close"), DirectorySyncOs.calls)
    }

    @Test
    fun `fsync errno is reported as IO failure and descriptor is closed`() {
        DirectorySyncOs.failureAt = "fsync"
        val failure = assertThrows(IOException::class.java) { syncImageDirectory(File("images")) }
        assertSame(DirectorySyncOs.failure, failure.cause)
        assertEquals(listOf("open", "fsync", "close"), DirectorySyncOs.calls)
    }

    @Test
    fun `open errno is reported without closing an unopened descriptor`() {
        DirectorySyncOs.failureAt = "open"
        val failure = assertThrows(IOException::class.java) { syncImageDirectory(File("images")) }
        assertSame(DirectorySyncOs.failure, failure.cause)
        assertEquals(listOf("open"), DirectorySyncOs.calls)
    }

    @Test
    fun `close errno is reported rather than returning success`() {
        DirectorySyncOs.failureAt = "close"
        val failure = assertThrows(IOException::class.java) { syncImageDirectory(File("images")) }
        assertSame(DirectorySyncOs.failure, failure.cause)
        assertEquals(listOf("open", "fsync", "close"), DirectorySyncOs.calls)
    }
}

@Implements(Os::class)
class DirectorySyncOs {
    companion object {
        val calls = mutableListOf<String>()
        var failureAt: String? = null
        lateinit var failure: ErrnoException
        private val descriptor = FileDescriptor()

        @JvmStatic
        @Implementation
        fun open(path: String, flags: Int, mode: Int): FileDescriptor {
            assertEquals("images", path)
            assertEquals(OsConstants.O_RDONLY, flags)
            assertEquals(0, mode)
            record("open")
            return descriptor
        }

        @JvmStatic
        @Implementation
        fun fsync(fd: FileDescriptor) {
            assertSame(descriptor, fd)
            record("fsync")
        }

        @JvmStatic
        @Implementation
        fun close(fd: FileDescriptor) {
            assertSame(descriptor, fd)
            record("close")
        }

        private fun record(operation: String) {
            calls += operation
            if (failureAt == operation) throw failure
        }
    }
}
