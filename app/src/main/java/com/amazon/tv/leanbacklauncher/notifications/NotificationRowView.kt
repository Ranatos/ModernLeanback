package com.amazon.tv.leanbacklauncher.notifications

import android.animation.ValueAnimator
import android.view.animation.AccelerateDecelerateInterpolator
import android.content.Context
import android.util.AttributeSet
import android.view.View
import android.view.ViewTreeObserver
import com.amazon.tv.leanbacklauncher.R
import androidx.leanback.widget.OnChildViewHolderSelectedListener
import androidx.recyclerview.widget.RecyclerView
import com.amazon.tv.leanbacklauncher.ActiveItemsRowView

class NotificationRowView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyle: Int = 0
) : ActiveItemsRowView(context, attrs, defStyle) {
    var compactMediaLayout = false
    private var animatedContentHeight = -1
    private var targetContentHeight = -1
    private var heightAnimator: ValueAnimator? = null
    private val rowFocusListener = ViewTreeObserver.OnGlobalFocusChangeListener { _, _ ->
        if (compactMediaLayout) updateContentHeight()
    }

    private fun updateContentHeight() {
        val imageHeight = resources.getDimensionPixelSize(R.dimen.notif_card_img_height)
        val target = (focusedChild as? RecView)?.requiredRowHeight() ?: imageHeight
        if (target == targetContentHeight) return
        targetContentHeight = target
        heightAnimator?.cancel()
        val start = if (animatedContentHeight >= 0) animatedContentHeight else imageHeight
        if (!isLaidOut || start == target) {
            animatedContentHeight = target
            requestLayout()
            return
        }
        heightAnimator = ValueAnimator.ofInt(start, target).apply {
            duration = resources.getInteger(R.integer.item_scale_anim_duration).toLong()
            interpolator = AccelerateDecelerateInterpolator()
            addUpdateListener {
                animatedContentHeight = it.animatedValue as Int
                requestLayout()
            }
            start()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        viewTreeObserver.addOnGlobalFocusChangeListener(rowFocusListener)
    }

    override fun onDetachedFromWindow() {
        viewTreeObserver.removeOnGlobalFocusChangeListener(rowFocusListener)
        heightAnimator?.cancel()
        heightAnimator = null
        animatedContentHeight = -1
        targetContentHeight = -1
        super.onDetachedFromWindow()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        if (!compactMediaLayout) {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
            return
        }
        // Leanback's horizontal grid cannot infer a reliable cross-axis size from wrap_content.
        // Supply the image height explicitly, adding metadata only for the focused card.
        val imageHeight = resources.getDimensionPixelSize(R.dimen.notif_card_img_height)
        val contentHeight = if (animatedContentHeight >= 0) animatedContentHeight else imageHeight
        val rowHeight = paddingTop + contentHeight + paddingBottom
        super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(rowHeight, MeasureSpec.EXACTLY))
    }

    private var mIgnoreActivateForBckChange = false
    private var mLastReportedBackground: String? = null
    private var mNotificationListener: NotificationRowListener? = null

    interface NotificationRowListener {
        fun onBackgroundImageChanged(str: String?, str2: String?)
        fun onSelectedRecommendationChanged(i: Int)
    }

    fun setListener(listener: NotificationRowListener?) {
        mNotificationListener = listener
    }

    fun refreshSelectedBackground() {
        updateLauncherBackground(1)
    }

    fun setIgnoreNextActivateBackgroundChange() {
        if (!isRowActive) {
            mIgnoreActivateForBckChange = true
        }
    }

    override fun setActivated(activated: Boolean) {
        val oldActivated = isRowActive
        super.setActivated(activated)
        if (oldActivated == activated) {
            return
        }
        if (mIgnoreActivateForBckChange) {
            updateLauncherBackground(2)
            mIgnoreActivateForBckChange = false
            return
        }
        updateLauncherBackground(0)
    }

    override fun setVisibility(visibility: Int) {
        super.setVisibility(visibility)
        if (visibility == 0 && mLastReportedBackground == null) {
            updateLauncherBackground(1)
        }
    }

    override fun requestChildFocus(child: View?, focused: View?) {
        if (!isRowActive && child is NotificationCardView) {
            child.isSelectedAnimationDelayed = false
        }
        super.requestChildFocus(child, focused)
    }

    private fun updateLauncherBackground(type: Int) {
        var backgroundUri: String? = null
        var signature: String? = null
        if (visibility == View.VISIBLE || mNotificationListener == null) {
            val rowActive = isRowActive
            if (mNotificationListener != null && (rowActive || type == 1) && adapter != null && adapter!!.itemCount > 0) {
                val holder = findViewHolderForLayoutPosition(selectedPosition)
                if (holder != null) {
                    val child = holder.itemView
                    if (child is RecView) {
                        backgroundUri = child.wallpaperUri
                        signature = child.signature
                    }
                }
            }
            if (type == 2) {
                mLastReportedBackground = backgroundUri
                return
            } else if (type == 1 || mLastReportedBackground != backgroundUri) {
                mLastReportedBackground = backgroundUri
                if ((rowActive || mLastReportedBackground != null) && mNotificationListener != null) {
                    mNotificationListener?.onBackgroundImageChanged(mLastReportedBackground, signature)
                    return
                }
                return
            } else if (mLastReportedBackground == null && backgroundUri == null && rowActive && mNotificationListener != null) {
                mNotificationListener?.onBackgroundImageChanged(null, signature)
                return
            } else {
                return
            }
        }
        mLastReportedBackground = null
        mNotificationListener?.onBackgroundImageChanged(null, null)
    }

    init {
        setOnChildViewHolderSelectedListener(object : OnChildViewHolderSelectedListener() {
            override fun onChildViewHolderSelected(
                parent: RecyclerView,
                child: ViewHolder?,
                position: Int,
                subposition: Int
            ) {
                updateLauncherBackground(0)
                mNotificationListener?.onSelectedRecommendationChanged(position)
            }
        })
    }
}