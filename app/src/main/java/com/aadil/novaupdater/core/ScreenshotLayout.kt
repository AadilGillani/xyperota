package com.aadil.novaupdater.core

import kotlin.math.roundToInt

/** Pixel budget for a single output canvas and one scaled source at a time. */
internal object ScreenshotLayout {
    const val MAX_COUNT = 10
    const val MAX_PIXELS = 8_000_000L
    const val MAX_HEIGHT = 16_384
    data class Size(val width: Int, val height: Int) {
        val readable: Boolean get() = width in 1..32768 && height in 1..32768 &&
            width.toLong() * height <= 64_000_000L

        fun atWidth(target: Int): Int {
            require(readable && target in 1..width)
            return (height.toDouble() * target / width).roundToInt().coerceAtLeast(1)
        }

        fun thumbnail(): Size {
            require(readable)
            val scale = minOf(1.0, 180.0 / width, 360.0 / height)
            return Size((width * scale).roundToInt().coerceAtLeast(1),
                (height * scale).roundToInt().coerceAtLeast(1))
        }
    }

    data class Strip(val top: Int, val height: Int)
    data class Plan(val width: Int, val height: Int, val strips: List<Strip>)

    /** Find the widest common width that fits without enlarging or cropping any image. */
    fun plan(images: List<Size>): Plan? {
        if (images.size !in 2..MAX_COUNT || images.any { !it.readable }) return null
        var low = 1
        var high = minOf(1440, images.minOf { it.width })
        var best: Plan? = null
        while (low <= high) {
            val width = (low + high) / 2
            var top = 0
            val strips = images.map {
                val h = it.atWidth(width)
                Strip(top, h).also { top += h }
            }
            if (top <= MAX_HEIGHT && top.toLong() * width <= MAX_PIXELS) {
                best = Plan(width, top, strips)
                low = width + 1
            } else high = width - 1
        }
        return best
    }

    fun <T> move(items: List<T>, index: Int, delta: Int): List<T> {
        require(index in items.indices && (delta == -1 || delta == 1) && index + delta in items.indices)
        return items.toMutableList().apply { add(index + delta, removeAt(index)) }
    }
}
