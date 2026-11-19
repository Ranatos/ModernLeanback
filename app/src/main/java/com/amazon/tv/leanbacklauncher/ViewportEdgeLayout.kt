package com.amazon.tv.leanbacklauncher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.os.SystemClock
import android.util.AttributeSet
import android.view.View
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import com.amazon.tv.leanbacklauncher.util.Util
import kotlin.math.ceil

/** Small, downsampled edge bands provide backdrop blur on Android 5–7 without full-screen capture. */
class ViewportEdgeLayout @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyle: Int = 0
) : FrameLayout(context, attrs, defStyle) {
    private val enabled = Util.isAmazonDev(context)
    private val band = 24f * resources.displayMetrics.density
    private val topInset = resources.getDimension(R.dimen.home_navigation_height)
    private val imagePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val maskPaint = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }
    private val shadePaint = Paint()
    private val src = Rect()
    private val dst = RectF()
    private var topBitmap: Bitmap? = null
    private var bottomBitmap: Bitmap? = null
    private var pixels = IntArray(0)
    private var scratch = IntArray(0)
    private var sampleScale = 1f
    private var lastCapture = -1000L
    private var wallpaper: View? = null
    private var wallpaperScrim: View? = null
    private var topMask: LinearGradient? = null
    private var bottomMask: LinearGradient? = null
    private var topShade: LinearGradient? = null
    private var bottomShade: LinearGradient? = null
    private var observedTree: ViewTreeObserver? = null
    private val beforeDraw = ViewTreeObserver.OnPreDrawListener {
        // Sibling wallpaper fades and child RenderNode animations can bypass our display list.
        // Join frames that already exist; do not run a permanent blur timer while Home is idle.
        if (isShown && SystemClock.uptimeMillis() - lastCapture >= FRAME_INTERVAL) invalidate()
        true
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        wallpaper = rootView.findViewById(R.id.background_container)
        wallpaperScrim = rootView.findViewById(R.id.home_wallpaper_scrim)
        if (enabled) {
            observedTree = viewTreeObserver.also { it.addOnPreDrawListener(beforeDraw) }
            if (width > 0 && height > 0 && topBitmap == null) prepareBuffers(width, height)
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        prepareBuffers(w, h)
    }

    private fun prepareBuffers(w: Int, h: Int) {
        releaseBuffers()
        if (!enabled || w <= 0 || h <= topInset + band * 2) return
        // Two ~192×10 bitmaps instead of a 4K screenshot; buffers are reused between frames.
        val sampleWidth = minOf(w, 192)
        sampleScale = sampleWidth.toFloat() / w
        val sampleHeight = ceil(band * sampleScale).toInt().coerceAtLeast(2) + BORDER * 2
        topBitmap = Bitmap.createBitmap(sampleWidth, sampleHeight, Bitmap.Config.ARGB_8888)
        bottomBitmap = Bitmap.createBitmap(sampleWidth, sampleHeight, Bitmap.Config.ARGB_8888)
        pixels = IntArray(sampleWidth * sampleHeight)
        scratch = IntArray(pixels.size)
        topMask = gradient(topInset, topInset + band, Color.WHITE, Color.TRANSPARENT)
        bottomMask = gradient(h - band, h.toFloat(), Color.TRANSPARENT, Color.WHITE)
        topShade = gradient(topInset, topInset + band, 0x70121212, 0x00121212)
        bottomShade = gradient(h - band, h.toFloat(), 0x00121212, 0x90121212.toInt())
        lastCapture = -1000L
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        val top = topBitmap ?: return
        val bottom = bottomBitmap ?: return
        val now = SystemClock.uptimeMillis()
        val elapsed = now - lastCapture
        if (elapsed >= FRAME_INTERVAL) {
            captureBand(top, topInset)
            captureBand(bottom, height - band)
            lastCapture = now
        } else {
            // Finish with a current capture after motion stops, without an idle redraw loop.
            postInvalidateDelayed(FRAME_INTERVAL - elapsed)
        }
        drawBand(canvas, top, topInset, topMask, topShade)
        drawBand(canvas, bottom, height - band, bottomMask, bottomShade)
    }

    private fun captureBand(bitmap: Bitmap, y: Float) {
        bitmap.eraseColor(0xff121212.toInt())
        val capture = Canvas(bitmap)
        capture.scale(sampleScale, sampleScale)
        capture.translate(0f, -y + BORDER / sampleScale)
        // Include the backdrop, but never capture this layout's own blur overlay or the pinned tabs.
        wallpaper?.takeIf { it.visibility == View.VISIBLE }?.draw(capture)
        wallpaperScrim?.takeIf { it.visibility == View.VISIBLE }?.draw(capture)
        super.dispatchDraw(capture)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        EdgeBandBlur.apply(pixels, scratch, bitmap.width, bitmap.height)
        bitmap.setPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
    }

    private fun drawBand(canvas: Canvas, bitmap: Bitmap, y: Float, mask: Shader?, shade: Shader?) {
        src.set(0, BORDER, bitmap.width, bitmap.height - BORDER)
        dst.set(0f, y, width.toFloat(), y + band)
        val layer = canvas.saveLayer(dst, null)
        canvas.drawBitmap(bitmap, src, dst, imagePaint)
        maskPaint.shader = mask
        canvas.drawRect(dst, maskPaint)
        canvas.restoreToCount(layer)
        shadePaint.shader = shade
        canvas.drawRect(dst, shadePaint)
    }

    private fun gradient(y0: Float, y1: Float, from: Int, to: Int) =
        LinearGradient(0f, y0, 0f, y1, from, to, Shader.TileMode.CLAMP)

    private fun releaseBuffers() {
        topBitmap?.recycle()
        bottomBitmap?.recycle()
        topBitmap = null
        bottomBitmap = null
        pixels = IntArray(0)
        scratch = IntArray(0)
    }

    override fun onDetachedFromWindow() {
        observedTree?.takeIf { it.isAlive }?.removeOnPreDrawListener(beforeDraw)
        observedTree = null
        releaseBuffers()
        wallpaper = null
        wallpaperScrim = null
        super.onDetachedFromWindow()
    }

    private companion object {
        const val BORDER = 2
        const val FRAME_INTERVAL = 40L
    }
}
