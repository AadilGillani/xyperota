package com.aadil.novaupdater

import com.aadil.novaupdater.core.ImageCodes
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatWriter
import java.util.concurrent.CancellationException
import org.junit.Assert.*
import org.junit.Test

class ImageCodesTest {
    private fun roundTrip(value: String, format: BarcodeFormat, inverted: Boolean = false, vertical: Boolean = false) {
        val qr = format == BarcodeFormat.QR_CODE
        val matrix = MultiFormatWriter().encode(value, format, if (qr) 256 else 520, if (qr) 256 else 120,
            mapOf(EncodeHintType.CHARACTER_SET to "UTF-8"))
        val w = matrix.width
        val h = matrix.height
        val pixels = IntArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            val index = if (vertical) (w - 1 - x) * h + y else y * w + x
            pixels[index] = if (matrix[x, y] != inverted) 0xff000000.toInt() else -1
        }
        val before = pixels.clone()
        val result = if (vertical) ImageCodes.read(h, w, pixels) else ImageCodes.read(w, h, pixels)
        assertEquals(format.name.replace('_', ' '), result?.format)
        assertEquals(value, result?.text)
        assertArrayEquals(before, pixels)
    }

    @Test fun unicodeQr() = roundTrip("لاہور · 京都", BarcodeFormat.QR_CODE)
    @Test fun urlRemainsPlainText() = roundTrip("https://sample.invalid/scan?q=2", BarcodeFormat.QR_CODE)
    @Test fun invertedQr() = roundTrip("inverted sample", BarcodeFormat.QR_CODE, inverted = true)
    @Test fun retailBarcode() = roundTrip("5901234123457", BarcodeFormat.EAN_13)
    @Test fun code128() = roundTrip("ABC-135", BarcodeFormat.CODE_128)
    @Test fun verticalBarcode() = roundTrip("ABC-135", BarcodeFormat.CODE_128, vertical = true)

    @Test fun blankImageHasNoResult() {
        assertNull(ImageCodes.read(160, 160, IntArray(160 * 160) { -1 }))
    }

    @Test fun downsizeOnlyAndKeepAspectRatio() {
        assertEquals(1600 to 1200, ImageCodes.target(4000, 3000))
        assertEquals(1200 to 1600, ImageCodes.target(3000, 4000))
        assertEquals(1 to 1600, ImageCodes.target(1, 32768))
        assertEquals(241 to 121, ImageCodes.target(241, 121))
    }

    @Test fun rejectInvalidAndOversizedInputs() {
        for ((w, h) in listOf(0 to 5, -1 to 8, 8000 to 8001, 32769 to 1, 2 to Int.MAX_VALUE)) {
            assertThrows(IllegalArgumentException::class.java) { ImageCodes.target(w, h) }
        }
        assertThrows(IllegalArgumentException::class.java) { ImageCodes.read(5, 5, IntArray(24)) }
        assertThrows(IllegalArgumentException::class.java) { ImageCodes.read(1601, 1, IntArray(1601)) }
    }

    @Test fun cancellationStopsFallbacks() {
        var count = 0
        assertThrows(CancellationException::class.java) {
            ImageCodes.read(100, 80, IntArray(8000) { -1 }) {
                if (++count == 3) throw CancellationException()
            }
        }
        assertEquals(3, count)
    }

    @Test fun normalizeControlsAndRejectEmptyOrOversize() {
        assertEquals("ab\ufffdc\ufffdd\ufffd\n好", ImageCodes.display("ab\u202ec\u2067d\u0000\n好"))
        assertNull(ImageCodes.display(" \t"))
        assertNull(ImageCodes.display("x".repeat(4097)))
        assertEquals(4096, ImageCodes.display("x".repeat(4096))?.length)
    }

    @Test fun disableHistoryDropsAllReadings() {
        val item = ImageCodes.Reading("QR CODE", "hidden example")
        assertTrue(ImageCodes.recent(listOf(item), item, false).isEmpty())
        assertFalse(item.toString().contains(item.text))
    }

    @Test fun historyIsBoundedAndRepeatsMoveToFront() {
        fun sample(i: Int) = ImageCodes.Reading("QR CODE", i.toString())
        var list = emptyList<ImageCodes.Reading>()
        for (i in 1..8) list = ImageCodes.recent(list, sample(i), true)
        assertEquals(listOf("8", "7", "6", "5", "4"), list.map { it.text })
        list = ImageCodes.recent(list, sample(6), true)
        assertEquals(listOf("6", "8", "7", "5", "4"), list.map { it.text })
        list = ImageCodes.recent(list, ImageCodes.Reading("CODE 128", "6"), true)
        assertEquals(listOf("CODE 128", "QR CODE"), list.take(2).map { it.format })
    }
}
