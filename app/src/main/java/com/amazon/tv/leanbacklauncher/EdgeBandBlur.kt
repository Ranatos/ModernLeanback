package com.amazon.tv.leanbacklauncher

/** Separable five-tap blur. Edge captures are opaque and only a few thousand pixels large. */
internal object EdgeBandBlur {
    fun apply(pixels: IntArray, scratch: IntArray, width: Int, height: Int) {
        require(width > 0 && height > 0 && pixels.size == width * height && scratch.size == pixels.size)
        for (y in 0 until height) {
            for (x in 0 until width) {
                var r = 0; var g = 0; var b = 0
                for (offset in -2..2) {
                    val color = pixels[y * width + (x + offset).coerceIn(0, width - 1)]
                    r += color ushr 16 and 255; g += color ushr 8 and 255; b += color and 255
                }
                scratch[y * width + x] = (255 shl 24) or (r / 5 shl 16) or (g / 5 shl 8) or (b / 5)
            }
        }
        for (y in 0 until height) {
            for (x in 0 until width) {
                var r = 0; var g = 0; var b = 0
                for (offset in -2..2) {
                    val color = scratch[(y + offset).coerceIn(0, height - 1) * width + x]
                    r += color ushr 16 and 255; g += color ushr 8 and 255; b += color and 255
                }
                pixels[y * width + x] = (255 shl 24) or (r / 5 shl 16) or (g / 5 shl 8) or (b / 5)
            }
        }
    }
}
