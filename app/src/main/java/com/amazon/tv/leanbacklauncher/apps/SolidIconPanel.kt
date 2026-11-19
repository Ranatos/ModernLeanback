package com.amazon.tv.leanbacklauncher.apps

/** Finds the colored panel of an opaque rounded-square icon, excluding dark rims/shadows. */
internal object SolidIconPanel {
    data class Bounds(val left: Int, val top: Int, val right: Int, val bottom: Int)

    fun find(pixels: IntArray, width: Int, height: Int, bounds: Bounds): Bounds? {
        val spanX = bounds.right - bounds.left
        val spanY = bounds.bottom - bounds.top
        if (spanX < 8 || spanY < 8 || pixels.size != width * height) return null
        fun pixel(x: Float, y: Float) = pixels[
            (bounds.top + ((spanY - 1) * y).toInt()) * width + bounds.left + ((spanX - 1) * x).toInt()]
        fun alpha(color: Int) = color ushr 24
        fun channel(color: Int, shift: Int) = color ushr shift and 255
        fun matches(a: Int, b: Int) = kotlin.math.abs(channel(a, 0) - channel(b, 0)) <= 12 &&
            kotlin.math.abs(channel(a, 8) - channel(b, 8)) <= 12 &&
            kotlin.math.abs(channel(a, 16) - channel(b, 16)) <= 12
        val corners = intArrayOf(pixel(.12f, .12f), pixel(.88f, .12f), pixel(.12f, .88f), pixel(.88f, .88f))
        val color = corners[0]
        // Real circles and free-standing logos have transparent corners here; keep them intact.
        if (corners.any { alpha(it) < 240 || !matches(it, color) }) return null
        var left = bounds.right
        var top = bounds.bottom
        var right = bounds.left
        var bottom = bounds.top
        for (y in bounds.top until bounds.bottom) for (x in bounds.left until bounds.right) {
            val sample = pixels[y * width + x]
            if (alpha(sample) >= 240 && matches(sample, color)) {
                left = minOf(left, x); top = minOf(top, y)
                right = maxOf(right, x + 1); bottom = maxOf(bottom, y + 1)
            }
        }
        val panelWidth = right - left
        val panelHeight = bottom - top
        if (panelWidth < spanX * .8f || panelHeight < spanY * .8f ||
            minOf(panelWidth, panelHeight) < maxOf(panelWidth, panelHeight) * .9f) return null
        if (left == bounds.left && top == bounds.top && right == bounds.right && bottom == bounds.bottom) return null
        val baseMax = maxOf(channel(color, 0), channel(color, 8), channel(color, 16))
        fun isRim(sample: Int): Boolean {
            val sampleMax = maxOf(channel(sample, 0), channel(sample, 8), channel(sample, 16))
            if (sampleMax <= 64) return true
            if (baseMax == 0 || sampleMax > baseMax + 12) return false
            fun sameHue(shift: Int) = kotlin.math.abs(channel(sample, shift) -
                channel(color, shift) * sampleMax / baseMax) <= 16
            return sameHue(0) && sameHue(8) && sameHue(16)
        }
        // Discard only neutral shadows or darker pixels in the panel's own color family.
        // Distinct foreground artwork outside the panel must remain intact.
        for (y in bounds.top until bounds.bottom) for (x in bounds.left until bounds.right) {
            if (x in left until right && y in top until bottom) continue
            val sample = pixels[y * width + x]
            if (alpha(sample) >= 240 && !isRim(sample)) return null
        }
        return Bounds(left, top, right, bottom)
    }
}
