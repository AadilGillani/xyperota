package com.aadil.novaupdater.core

import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.NotFoundException
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import kotlin.math.roundToInt

/** Decodes one code. The result is inert text, never a request to open a link or run an action. */
internal object ImageCodes {
    const val HISTORY_LIMIT = 5
    private const val EDGE = 1600
    private const val MAX_TEXT = 4096
    class Reading(val format: String, val text: String) {
        override fun toString() = "Reading(format=$format)"
    }

    fun target(width: Int, height: Int): Pair<Int, Int> {
        require(width in 1..32768 && height in 1..32768 && width.toLong() * height <= 64_000_000L)
        val scale = minOf(1.0, EDGE.toDouble() / maxOf(width, height))
        return maxOf(1, (width * scale).roundToInt()) to maxOf(1, (height * scale).roundToInt())
    }

    fun recent(previous: List<Reading>, item: Reading, enabled: Boolean): List<Reading> {
        if (!enabled) return emptyList()
        return (listOf(item) + previous.filterNot { it.format == item.format && it.text == item.text })
            .take(HISTORY_LIMIT)
    }

    // Preserve ordinary Unicode, but do not render invisible direction overrides or control bytes.
    internal fun display(raw: String): String? {
        if (raw.isBlank() || raw.length > MAX_TEXT) return null
        return raw.map { c ->
            when {
                c == '\n' || c == '\t' -> c
                c.isISOControl() || c in '\u202a'..'\u202e' || c in '\u2066'..'\u2069' ||
                    c == '\u200e' || c == '\u200f' || c == '\u061c' -> '\ufffd'
                else -> c
            }
        }.joinToString("")
    }

    fun read(width: Int, height: Int, pixels: IntArray, checkpoint: () -> Unit = {}): Reading? {
        require(width in 1..EDGE && height in 1..EDGE && pixels.size == width * height)
        val hints = mapOf(DecodeHintType.TRY_HARDER to true)
        fun attempt(w: Int, h: Int, data: IntArray): Reading? {
            val source = RGBLuminanceSource(w, h, data)
            for (invert in listOf(false, true)) {
                checkpoint()
                val bitmap = BinaryBitmap(HybridBinarizer(if (invert) source.invert() else source))
                val result = try {
                    MultiFormatReader().decode(bitmap, hints)
                } catch (_: NotFoundException) {
                    continue
                }
                checkpoint()
                val text = display(result.text) ?: return null
                return Reading(result.barcodeFormat.name.replace('_', ' '), text)
            }
            return null
        }
        checkpoint()
        attempt(width, height, pixels)?.let { return it }
        // A vertical linear barcode may have no complete horizontal scan line.
        checkpoint()
        val rotated = IntArray(pixels.size)
        try {
            for (y in 0 until height) {
                if (y % 64 == 0) checkpoint()
                for (x in 0 until width) rotated[x * height + height - 1 - y] = pixels[y * width + x]
            }
            return attempt(height, width, rotated)
        } finally {
            rotated.fill(0)
        }
    }
}
