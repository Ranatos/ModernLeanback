package com.amazon.tv.leanbacklauncher.apps

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import kotlin.math.abs

internal data class LegacyIconAppearance(val scale: Float, val backgroundColor: Int? = null) {
    companion object {
        private const val SAMPLE_SIZE = 32
        private const val COLOR_TOLERANCE = 32
        private const val MAX_MARK_SPAN = 0.78f
        private const val TARGET_MARK_SPAN = 0.68f
        private val fullTile = LegacyIconAppearance(1f)
        private val insetTile = LegacyIconAppearance(2f / 3f)

        fun hasRoundBackground(icon: Drawable): Boolean {
            val bitmap = (icon as? BitmapDrawable)?.bitmap ?: return true
            if (!bitmap.hasAlpha() || !canReadPixels(bitmap)) return true

            // Probe inside the edge of a circular mask. A transparent logo may be declared
            // as a round icon too, but it needs room around its artwork.
            val width = bitmap.width - 1
            val height = bitmap.height - 1
            fun isOpaque(x: Float, y: Float): Boolean =
                Color.alpha(bitmap.getPixel((width * x).toInt(), (height * y).toInt())) >= 240
            return isOpaque(0.5f, 0.1f) && isOpaque(0.9f, 0.5f) &&
                isOpaque(0.5f, 0.9f) && isOpaque(0.1f, 0.5f) &&
                isOpaque(0.2f, 0.2f) && isOpaque(0.8f, 0.2f) &&
                isOpaque(0.8f, 0.8f) && isOpaque(0.2f, 0.8f)
        }

        @Suppress("DEPRECATION")
        fun from(icon: Drawable?): LegacyIconAppearance {
            val bitmap = (icon as? BitmapDrawable)?.bitmap
                ?: return if (icon?.opacity == PixelFormat.OPAQUE) fullTile else insetTile
            if (!canReadPixels(bitmap) || !hasOpaqueCorners(bitmap)) return insetTile
            if (minOf(bitmap.width, bitmap.height) < 0.9f * maxOf(bitmap.width, bitmap.height)) {
                return fullTile
            }

            val sample = Bitmap.createScaledBitmap(bitmap, SAMPLE_SIZE, SAMPLE_SIZE, true)
            val pixels = IntArray(SAMPLE_SIZE * SAMPLE_SIZE)
            sample.getPixels(pixels, 0, SAMPLE_SIZE, 0, 0, SAMPLE_SIZE, SAMPLE_SIZE)
            val background = pixels.first()
            val last = SAMPLE_SIZE - 1
            var left = SAMPLE_SIZE
            var top = SAMPLE_SIZE
            var right = -1
            var bottom = -1
            for (y in 0..last) {
                for (x in 0..last) {
                    if (matchesBackground(pixels[y * SAMPLE_SIZE + x], background)) continue
                    // Preserve the original artwork if color or transparency reaches its edge.
                    if (x == 0 || y == 0 || x == last || y == last) return fullTile
                    left = minOf(left, x)
                    top = minOf(top, y)
                    right = maxOf(right, x)
                    bottom = maxOf(bottom, y)
                }
            }

            val markSpan = maxOf(right - left + 1, bottom - top + 1).toFloat() / SAMPLE_SIZE
            return if (markSpan > MAX_MARK_SPAN) LegacyIconAppearance(TARGET_MARK_SPAN / markSpan, background)
                else fullTile
        }

        private fun canReadPixels(bitmap: Bitmap): Boolean =
            Build.VERSION.SDK_INT < Build.VERSION_CODES.O || bitmap.config != Bitmap.Config.HARDWARE

        private fun hasOpaqueCorners(bitmap: Bitmap): Boolean {
            if (!bitmap.hasAlpha()) return true
            val right = bitmap.width - 1
            val bottom = bitmap.height - 1
            return Color.alpha(bitmap.getPixel(0, 0)) == 255 &&
                Color.alpha(bitmap.getPixel(right, 0)) == 255 &&
                Color.alpha(bitmap.getPixel(0, bottom)) == 255 &&
                Color.alpha(bitmap.getPixel(right, bottom)) == 255
        }

        private fun matchesBackground(pixel: Int, background: Int): Boolean =
            Color.alpha(pixel) >= 245 &&
                abs(Color.red(pixel) - Color.red(background)) <= COLOR_TOLERANCE &&
                abs(Color.green(pixel) - Color.green(background)) <= COLOR_TOLERANCE &&
                abs(Color.blue(pixel) - Color.blue(background)) <= COLOR_TOLERANCE
    }
}
