package com.amazon.tv.leanbacklauncher

import android.content.Context
import android.util.AttributeSet
import android.view.KeyEvent
import android.view.View
import android.view.ViewTreeObserver
import android.view.animation.DecelerateInterpolator
import androidx.leanback.widget.VerticalGridView
import androidx.recyclerview.widget.RecyclerView
import com.amazon.tv.leanbacklauncher.util.Util

/** Animate focus-driven layout jumps that Leanback performs without a smooth scroll. */
class HomeRowsGridView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyle: Int = 0
) : VerticalGridView(context, attrs, defStyle) {
    private val modernHome = Util.isAmazonDev(context)
    private var previousTops: Map<View, Float>? = null
    private var pendingDraw = false
    private var scrolledSinceCapture = 0
    private val transitionDraw = object : ViewTreeObserver.OnPreDrawListener {
        override fun onPreDraw(): Boolean {
            viewTreeObserver.removeOnPreDrawListener(this)
            pendingDraw = false
            val before = previousTops
            previousTops = null
            // A real smooth scroll already supplies the movement. Only animate direct relayouts.
            if (before != null) {
                for (i in 0 until childCount) {
                    val row = getChildAt(i)
                    val oldTop = before[row] ?: continue
                    val offset = oldTop - scrolledSinceCapture - row.top
                    if (kotlin.math.abs(offset) > 0.5f) {
                        row.translationY = offset
                        row.animate().translationY(0f).setDuration(200L)
                            .setInterpolator(DecelerateInterpolator()).start()
                    }
                }
            }
            return true
        }
    }

    init {
        if (modernHome) {
            setSmoothScrollByBehavior(object : androidx.leanback.widget.BaseGridView.SmoothScrollByBehavior {
                override fun configSmoothScrollByDuration(dx: Int, dy: Int): Int = 220
                override fun configSmoothScrollByInterpolator(dx: Int, dy: Int) = DecelerateInterpolator()
            })
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val vertical = event.keyCode == KeyEvent.KEYCODE_DPAD_UP || event.keyCode == KeyEvent.KEYCODE_DPAD_DOWN
        if (modernHome && vertical && event.action == KeyEvent.ACTION_DOWN) {
            capturePositions()
        }
        val handled = super.dispatchKeyEvent(event)
        if (previousTops != null && !pendingDraw) {
            pendingDraw = true
            viewTreeObserver.addOnPreDrawListener(transitionDraw)
            invalidate()
        }
        return handled
    }

    private fun clearRowMotion() {
        for (i in 0 until childCount) {
            getChildAt(i).let { row ->
                row.animate().cancel()
                row.translationY = 0f
            }
        }
    }

    private fun capturePositions() {
        previousTops = (0 until childCount).associate { index ->
            val row = getChildAt(index)
            row to (row.top + row.translationY)
        }
        scrolledSinceCapture = 0
        clearRowMotion()
    }

    override fun requestChildFocus(child: View?, focused: View?) {
        if (modernHome && previousTops == null && hasFocus()) capturePositions()
        super.requestChildFocus(child, focused)
        if (previousTops != null && !pendingDraw) {
            pendingDraw = true
            viewTreeObserver.addOnPreDrawListener(transitionDraw)
            invalidate()
        }
    }

    override fun onScrolled(dx: Int, dy: Int) {
        if (previousTops != null) scrolledSinceCapture += dy
        super.onScrolled(dx, dy)
    }

    override fun onDetachedFromWindow() {
        if (pendingDraw) viewTreeObserver.removeOnPreDrawListener(transitionDraw)
        pendingDraw = false
        previousTops = null
        clearRowMotion()
        super.onDetachedFromWindow()
    }
}
