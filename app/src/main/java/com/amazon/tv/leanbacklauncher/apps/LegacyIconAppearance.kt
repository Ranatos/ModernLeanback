package com.amazon.tv.leanbacklauncher.apps

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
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

        fun fitBackgroundIcon(icon: Drawable?, declaredRound: Boolean, resources: Resources): Drawable? {
            val bitmap = (icon as? BitmapDrawable)?.bitmap
            if (bitmap == null || !canReadPixels(bitmap) || !bitmap.hasAlpha() || hasOpaqueCorners(bitmap)) {
                return icon.takeIf { declaredRound }
            }
            if (minOf(bitmap.width, bitmap.height) < 0.9f * maxOf(bitmap.width, bitmap.height)) return null

            val visible = visibleBounds(bitmap)
            val pixels = IntArray(bitmap.width * bitmap.height)
            bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
            val panel = SolidIconPanel.find(pixels, bitmap.width, bitmap.height,
                SolidIconPanel.Bounds(visible.left, visible.top, visible.right, visible.bottom))
            val bounds = panel?.let { Rect(it.left, it.top, it.right, it.bottom) } ?: visible
            val width = bounds.width()
            val height = bounds.height()
            if (width < 8 || height < 8 || minOf(width, height) < 0.9f * maxOf(width, height)) return null

            fun alphaAt(x: Float, y: Float): Int = Color.alpha(bitmap.getPixel(
                bounds.left + ((width - 1) * x).toInt(),
                bounds.top + ((height - 1) * y).toInt()
            ))

            // Filled circles and rounded squares both cover these points.
            // Transparent foreground logos such as cones still need room around them.
            val hasDisk = alphaAt(0.5f, 0.1f) >= 240 && alphaAt(0.9f, 0.5f) >= 240 &&
                alphaAt(0.5f, 0.9f) >= 240 && alphaAt(0.1f, 0.5f) >= 240 &&
                alphaAt(0.2f, 0.2f) >= 240 && alphaAt(0.8f, 0.2f) >= 240 &&
                alphaAt(0.8f, 0.8f) >= 240 && alphaAt(0.2f, 0.8f) >= 240
            if (!hasDisk) return null
            if (width == bitmap.width && height == bitmap.height) return icon

            return BitmapDrawable(resources, Bitmap.createBitmap(bitmap, bounds.left, bounds.top, width, height))
        }

        private fun visibleBounds(bitmap: Bitmap): Rect {
            val row = IntArray(bitmap.width)
            var left = bitmap.width
            var top = bitmap.height
            var right = 0
            var bottom = 0
            for (y in 0 until bitmap.height) {
                bitmap.getPixels(row, 0, bitmap.width, 0, y, bitmap.width, 1)
                for (x in row.indices) {
                    if (Color.alpha(row[x]) < 32) continue
                    left = minOf(left, x)
                    top = minOf(top, y)
                    right = maxOf(right, x + 1)
                    bottom = y + 1
                }
            }
            return Rect(left, top, right, bottom)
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
