package com.amazon.tv.leanbacklauncher

import android.content.Context
import android.util.AttributeSet
import android.view.KeyEvent
import android.view.View
import android.view.ViewTreeObserver
import android.view.animation.AccelerateDecelerateInterpolator
import android.animation.ObjectAnimator
import android.os.SystemClock
import androidx.leanback.widget.VerticalGridView
import androidx.recyclerview.widget.RecyclerView
import com.amazon.tv.leanbacklauncher.util.Util
import com.amazon.tv.firetv.leanbacklauncher.apps.RowPreferences
import kotlin.math.ceil

/** Animate focus-driven layout jumps that Leanback performs without a smooth scroll. */
class HomeRowsGridView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyle: Int = 0
) : VerticalGridView(context, attrs, defStyle) {
    private val modernHome = Util.isAmazonDev(context)
    private var previousTops: Map<View, Float>? = null
    private var pendingDraw = false
    private var scrolledSinceCapture = 0
    private var transitionStartedAt = 0L
    private val rowMotions = mutableMapOf<View, ObjectAnimator>()
    private var checkedFocusRow: View? = null
    private var checkedFocusHeight = -1
    private val focusDuration get() = resources.getInteger(R.integer.item_scale_anim_duration).toLong()
    private val ensureExpandedRowVisible = Runnable {
        val row = focusedChild
        // Also fit app rows (including multi-line groups), whose titles grow with focus.
        // Oversized groups keep native scrolling to the individual focused item.
        if (hasFocus() && row != null && row.height <= height - paddingTop - paddingBottom) {
            // Use final layout bounds, not the temporary visual translation during focus animation.
            val overflow = when {
                row.bottom > height - paddingBottom -> row.bottom - (height - paddingBottom)
                row.top < paddingTop -> row.top - paddingTop
                else -> 0
            }
            if (overflow != 0) {
                stopScroll()
                smoothScrollBy(0, overflow)
            }
        }
    }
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
                        rowMotions[row]?.cancel()
                        val motion = ObjectAnimator.ofFloat(row, View.TRANSLATION_Y, offset, 0f).apply {
                            duration = focusDuration
                            interpolator = AccelerateDecelerateInterpolator()
                        }
                        rowMotions[row] = motion
                        motion.start()
                        // Focus/text animation began at the key event, before this layout pass.
                        motion.currentPlayTime = (SystemClock.uptimeMillis() - transitionStartedAt)
                            .coerceIn(0L, focusDuration)
                    }
                }
            }
            return true
        }
    }

    init {
        if (modernHome) {
            val tileHeight = maxOf(resources.getDimension(R.dimen.home_app_tile_height),
                resources.getDimension(R.dimen.banner_height)) * RowPreferences.getBannersSize(context) / 100f
            val zoom = resources.getFraction(R.fraction.lb_focus_zoom_factor_medium, 1, 1)
            val focusOverhang = ceil(tileHeight * (zoom - 1f).coerceAtLeast(0f) / 2f).toInt()
            val bottomClearance = resources.getDimensionPixelSize(R.dimen.home_viewport_fade_bottom) +
                focusOverhang + ceil(2f * resources.displayMetrics.density).toInt()
            // This is one inset at the end of the outer list, never extra spacing between rows.
            setPaddingRelative(paddingStart, paddingTop, paddingEnd, maxOf(paddingBottom, bottomClearance))
            setSmoothScrollByBehavior(object : androidx.leanback.widget.BaseGridView.SmoothScrollByBehavior {
                override fun configSmoothScrollByDuration(dx: Int, dy: Int): Int = focusDuration.toInt()
                override fun configSmoothScrollByInterpolator(dx: Int, dy: Int) = AccelerateDecelerateInterpolator()
            })
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val vertical = event.keyCode == KeyEvent.KEYCODE_DPAD_UP || event.keyCode == KeyEvent.KEYCODE_DPAD_DOWN
        if (modernHome && vertical && event.action == KeyEvent.ACTION_DOWN) {
            beginFocusTransition()
        }
        val handled = super.dispatchKeyEvent(event)
        if (previousTops != null && !pendingDraw) {
            pendingDraw = true
            viewTreeObserver.addOnPreDrawListener(transitionDraw)
            invalidate()
        }
        return handled
    }

    fun beginFocusTransition() {
        if (!modernHome || previousTops != null) return
        capturePositions()
        if (!pendingDraw) {
            pendingDraw = true
            viewTreeObserver.addOnPreDrawListener(transitionDraw)
        }
        invalidate()
    }

    private fun clearRowMotion() {
        rowMotions.values.forEach { it.cancel() }
        rowMotions.clear()
        for (i in 0 until childCount) {
            getChildAt(i).let { row ->
                row.animate().cancel()
                row.translationY = 0f
            }
        }
    }

    private fun capturePositions() {
        transitionStartedAt = SystemClock.uptimeMillis()
        previousTops = (0 until childCount).associate { index ->
            val row = getChildAt(index)
            row to (row.top + row.translationY)
        }
        scrolledSinceCapture = 0
        clearRowMotion()
    }

    override fun requestChildFocus(child: View?, focused: View?) {
        // Repeated requests inside the same row must not cancel/restart its in-flight motion.
        if (modernHome && child !== focusedChild) beginFocusTransition()
        super.requestChildFocus(child, focused)
        if (modernHome) {
            removeCallbacks(ensureExpandedRowVisible)
            postOnAnimation(ensureExpandedRowVisible)
        }
        if (previousTops != null && !pendingDraw) {
            pendingDraw = true
            viewTreeObserver.addOnPreDrawListener(transitionDraw)
            invalidate()
        }
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        if (modernHome && hasFocus()) {
            val row = focusedChild
            if (row !== checkedFocusRow || row?.height != checkedFocusHeight) {
                checkedFocusRow = row
                checkedFocusHeight = row?.height ?: -1
                removeCallbacks(ensureExpandedRowVisible)
                postOnAnimation(ensureExpandedRowVisible)
            }
        }
    }

    override fun onScrolled(dx: Int, dy: Int) {
        if (previousTops != null) scrolledSinceCapture += dy
        super.onScrolled(dx, dy)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(ensureExpandedRowVisible)
        checkedFocusRow = null
        checkedFocusHeight = -1
        if (pendingDraw) viewTreeObserver.removeOnPreDrawListener(transitionDraw)
        pendingDraw = false
        previousTops = null
        clearRowMotion()
        super.onDetachedFromWindow()
    }
}
