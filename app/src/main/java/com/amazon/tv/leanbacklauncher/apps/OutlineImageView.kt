package com.amazon.tv.leanbacklauncher.apps

import android.content.Context
import android.graphics.Canvas
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.util.AttributeSet
import androidx.appcompat.widget.AppCompatImageView

/** Preserve the same outline when a view is drawn into the carousel's software bitmap. */
class OutlineImageView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyle: Int = 0
) : AppCompatImageView(context, attrs, defStyle) {
    private val captureOutline = Outline()
    private val captureRect = Rect()
    private val captureBounds = RectF()
    private val outside = Path()
    private val mask = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
    }

    override fun draw(canvas: Canvas) {
        if (canvas.isHardwareAccelerated || !clipToOutline || outlineProvider == null) {
            super.draw(canvas)
            return
        }
        captureOutline.setEmpty()
        outlineProvider.getOutline(this, captureOutline)
        if (!captureOutline.getRect(captureRect)) {
            super.draw(canvas)
            return
        }
        captureBounds.set(0f, 0f, width.toFloat(), height.toFloat())
        val layer = canvas.saveLayer(captureBounds, null)
        super.draw(canvas)
        outside.reset()
        outside.fillType = Path.FillType.EVEN_ODD
        outside.addRect(captureBounds, Path.Direction.CW)
        outside.addRoundRect(RectF(captureRect), captureOutline.radius, captureOutline.radius, Path.Direction.CW)
        canvas.drawPath(outside, mask)
        canvas.restoreToCount(layer)
    }
}
