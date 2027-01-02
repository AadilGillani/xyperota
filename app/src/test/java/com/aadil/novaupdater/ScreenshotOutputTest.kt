package com.aadil.novaupdater

import com.aadil.novaupdater.core.ScreenshotOutput
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.concurrent.CancellationException
import org.junit.Assert.*
import org.junit.Test

class ScreenshotOutputTest {
    private class Sink(private val failClosing: Boolean = false) : ByteArrayOutputStream() {
        var closes = 0
        override fun close() {
            closes++
            if (failClosing) throw IOException("provider rejected close")
            super.close()
        }
    }

    @Test fun successRequiresClosingOnceAfterWriting() {
        val stream = Sink()
        ScreenshotOutput.write({ stream }) {
            assertEquals(0, stream.closes)
            it.write(42)
            true
        }
        assertArrayEquals(byteArrayOf(42), stream.toByteArray())
        assertEquals(1, stream.closes)
    }

    @Test fun noEncodingWhenTheDocumentCannotBeOpened() {
        assertThrows(IOException::class.java) {
            ScreenshotOutput.write({ null }) { error("encoder ran") }
        }
        assertThrows(SecurityException::class.java) {
            ScreenshotOutput.write({ throw SecurityException() }) { error("encoder ran") }
        }
    }

    @Test fun incompleteEncodingAndCloseErrorsAreFailures() {
        for (failsOnClose in listOf(false, true)) {
            val stream = Sink(failsOnClose)
            assertThrows(IOException::class.java) {
                ScreenshotOutput.write({ stream }) { it.write(42); failsOnClose }
            }
            assertEquals(1, stream.closes)
        }
    }

    @Test fun writeFailureRetainsItsCauseWhenCloseAlsoFails() {
        val stream = Sink(true)
        val error = IOException("write interrupted")
        val actual = assertThrows(IOException::class.java) {
            ScreenshotOutput.write({ stream }) { throw error }
        }
        assertSame(error, actual)
        assertEquals(1, actual.suppressed.size)
        assertEquals(1, stream.closes)
    }

    @Test fun cancellationPropagatesAndClosesTheStream() {
        val stream = Sink()
        assertThrows(CancellationException::class.java) {
            ScreenshotOutput.write({ stream }) { throw CancellationException() }
        }
        assertEquals(1, stream.closes)
    }
}
