package com.amazon.tv.leanbacklauncher

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.widget.FrameLayout
import com.amazon.tv.leanbacklauncher.util.Util

/** Fade only the scrolling content into the unchanged backdrop, then clip it below the tabs. */
class ViewportEdgeLayout @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyle: Int = 0
) : FrameLayout(context, attrs, defStyle) {
    private val enabled = Util.isAmazonDev(context)
    private val topInset = resources.getDimension(R.dimen.home_navigation_height)
    private val topBand = resources.getDimension(R.dimen.home_viewport_fade_top)
    private val bottomBand = resources.getDimension(R.dimen.home_viewport_fade_bottom)
    private val maskPaint = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }
    private val bounds = RectF()
    private var topMask: LinearGradient? = null
    private var bottomMask: LinearGradient? = null

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        topMask = LinearGradient(0f, topInset, 0f, topInset + topBand,
            Color.TRANSPARENT, Color.WHITE, Shader.TileMode.CLAMP)
        bottomMask = LinearGradient(0f, h - bottomBand, 0f, h.toFloat(),
            Color.WHITE, Color.TRANSPARENT, Shader.TileMode.CLAMP)
    }

    override fun dispatchDraw(canvas: Canvas) {
        if (!enabled || height <= topInset + topBand + bottomBand) {
            super.dispatchDraw(canvas)
            return
        }
        // Disjoint clips: no sharp copy beneath the faded edges, and nothing above the viewport.
        val center = canvas.save()
        canvas.clipRect(0f, topInset + topBand, width.toFloat(), height - bottomBand)
        super.dispatchDraw(canvas)
        canvas.restoreToCount(center)
        drawEdge(canvas, topInset, topInset + topBand, topMask)
        drawEdge(canvas, height - bottomBand, height.toFloat(), bottomMask)
    }

    private fun drawEdge(canvas: Canvas, top: Float, bottom: Float, mask: Shader?) {
        bounds.set(0f, top, width.toFloat(), bottom)
        val clip = canvas.save()
        canvas.clipRect(bounds)
        // Only the narrow edge gets an offscreen layer; the rest keeps its normal render path.
        val layer = canvas.saveLayer(bounds, null)
        super.dispatchDraw(canvas)
        maskPaint.shader = mask
        canvas.drawRect(bounds, maskPaint)
        canvas.restoreToCount(layer)
        canvas.restoreToCount(clip)
    }
}
