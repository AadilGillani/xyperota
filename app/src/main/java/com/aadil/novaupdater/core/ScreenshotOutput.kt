package com.aadil.novaupdater.core

import java.io.IOException
import java.io.OutputStream

/** A provider can reject the stream, truncate a write or fail when closing it. */
internal object ScreenshotOutput {
    fun write(open: () -> OutputStream?, encode: (OutputStream) -> Boolean) {
        val stream = open() ?: throw IOException("No image document stream")
        stream.use {
            if (!encode(it)) throw IOException("PNG encoding failed")
        }
    }
}
