package com.amazon.tv.leanbacklauncher.wallpaper

import android.content.Context
import android.graphics.drawable.Drawable
import android.util.AttributeSet

open class WallpaperImage @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyle: Int = 0
) : androidx.appcompat.widget.AppCompatImageView(context, attrs, defStyle) {
    private var mZoom = 0.0f
    override fun setFrame(l: Int, t: Int, r: Int, b: Int): Boolean {
        val changed = super.setFrame(l, t, r, b)
        setScaleMatrix(drawable)
        return changed
    }

    fun setZoomLevel(zoom: Float) {
        mZoom = zoom
        setScaleMatrix(drawable)
        invalidate()
    }

    override fun setImageDrawable(drawable: Drawable?) {
        super.setImageDrawable(drawable)
        setScaleMatrix(drawable)
    }

    private fun setScaleMatrix(drawable: Drawable?) {
        if (drawable == null) return
        val viewWidth = width - paddingLeft - paddingRight
        val viewHeight = height - paddingTop - paddingBottom
        val imageWidth = drawable.intrinsicWidth
        val imageHeight = drawable.intrinsicHeight
        if (viewWidth <= 0 || viewHeight <= 0 || imageWidth <= 0 || imageHeight <= 0) return
        val scale = maxOf(viewWidth.toFloat() / imageWidth, viewHeight.toFloat() / imageHeight) * (1f + mZoom)
        val dx = (viewWidth - imageWidth * scale) * 0.5f
        val dy = (viewHeight - imageHeight * scale) * 0.5f
        imageMatrix = imageMatrix.apply {
            setScale(scale, scale)
            postTranslate(dx, dy)
        }
    }
}
