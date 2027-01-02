package com.aadil.novaupdater

import com.aadil.novaupdater.core.ScreenshotLayout as L
import com.aadil.novaupdater.core.ScreenshotLayout.Size
import org.junit.Assert.*
import org.junit.Test

class ScreenshotLayoutTest {
    private val phone = Size(1080, 2400)

    @Test fun twoScreensPreserveNativePixels() {
        val plan = L.plan(listOf(phone, phone))!!
        assertEquals(1080, plan.width)
        assertEquals(4800, plan.height)
        assertEquals(listOf(0, 2400), plan.strips.map { it.top })
    }

    @Test fun sizeRange() {
        for (count in listOf(0, 1, 11)) assertNull(L.plan(List(count) { phone }))
        assertNotNull(L.plan(List(10) { phone }))
    }

    @Test fun invalidAndOverflowingDimensions() {
        for (n in listOf(-1, 0, 32769, Int.MAX_VALUE)) {
            assertNull(L.plan(listOf(Size(n, 30), phone)))
            assertNull(L.plan(listOf(phone, Size(30, n))))
        }
        assertNull(L.plan(listOf(Size(9000, 9000), phone)))
    }

    @Test fun commonWidthDoesNotStretchOrCrop() {
        val plan = L.plan(listOf(Size(600, 400), phone))!!
        assertEquals(600, plan.width)
        assertEquals(listOf(400, 1333), plan.strips.map { it.height })
    }

    @Test fun tallestInputsFailIfEvenOnePixelWouldOverflow() {
        assertNull(L.plan(listOf(Size(1, 16384), Size(1, 1))))
    }

    @Test fun thumbnailsFitAndNeverEnlarge() {
        assertEquals(Size(12, 6), Size(12, 6).thumbnail())
        assertEquals(Size(162, 360), phone.thumbnail())
        assertEquals(Size(180, 1), Size(32768, 1).thumbnail())
        assertEquals(Size(1, 360), Size(1, 32768).thumbnail())
    }

    @Test fun contiguousBoundedAndMaximal() {
        for (n in 2..10) for (width in listOf(320, 720, 1080, 1440, 2160)) {
            val sizes = List(n) { Size(width + 13 * it, width * 2 + it) }
            val plan = L.plan(sizes)!!
            var bottom = 0
            plan.strips.forEachIndexed { index, strip ->
                assertEquals(bottom, strip.top)
                assertEquals(sizes[index].atWidth(plan.width), strip.height)
                bottom += strip.height
            }
            assertEquals(bottom, plan.height)
            assertTrue(bottom <= L.MAX_HEIGHT && bottom.toLong() * plan.width <= L.MAX_PIXELS)
            assertTrue(plan.width <= minOf(width, 1440))
            if (plan.width < minOf(width, 1440)) {
                val wider = sizes.sumOf { it.atWidth(plan.width + 1) }
                assertTrue(wider > L.MAX_HEIGHT || wider.toLong() * (plan.width + 1) > L.MAX_PIXELS)
            }
        }
    }

    @Test fun movingKeepsEveryOriginal() {
        val items = listOf("A", "B", "C")
        val shifted = L.move(items, 1, -1)
        assertEquals(listOf("B", "A", "C"), shifted)
        assertEquals(items, L.move(shifted, 0, 1))
        assertEquals(listOf("A", "B", "C"), items)
    }

    @Test fun invalidMoveDoesNotWrap() {
        for ((index, delta) in listOf(0 to -1, 1 to 1, 0 to 2, -1 to 1)) {
            assertThrows(IllegalArgumentException::class.java) { L.move(listOf(1, 2), index, delta) }
        }
    }
}
