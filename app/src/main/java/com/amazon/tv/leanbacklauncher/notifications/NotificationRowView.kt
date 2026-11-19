package com.amazon.tv.leanbacklauncher.notifications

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
    private var targetContentHeight = -1
    private val rowFocusListener = ViewTreeObserver.OnGlobalFocusChangeListener { _, _ ->
        if (compactMediaLayout) {
            val imageHeight = resources.getDimensionPixelSize(R.dimen.notif_card_img_height)
            val target = if (hasFocus()) RecView.reservedRowHeight(context) else imageHeight
            if (target != targetContentHeight) {
                targetContentHeight = target
                // Final geometry is measured once; HomeRowsGridView animates direct jumps.
                requestLayout()
            }
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        viewTreeObserver.addOnGlobalFocusChangeListener(rowFocusListener)
    }

    override fun onDetachedFromWindow() {
        viewTreeObserver.removeOnGlobalFocusChangeListener(rowFocusListener)
        targetContentHeight = -1
        super.onDetachedFromWindow()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        if (!compactMediaLayout) {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
            return
        }
        // Leanback's horizontal grid cannot infer a reliable cross-axis size from wrap_content.
        // Supply final row geometry explicitly; only the active row reserves metadata space.
        val imageHeight = resources.getDimensionPixelSize(R.dimen.notif_card_img_height)
        val contentHeight = if (hasFocus()) RecView.reservedRowHeight(context) else imageHeight
        targetContentHeight = contentHeight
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
        updateLauncherBackground(1)
    }

    private fun updateLauncherBackground(type: Int) {
        // Only actual card focus may select artwork; null explicitly restores the user's base.
        if (!hasFocus() || mNotificationListener == null) return
        val card = (focusedChild as? RecView)
            ?: findViewHolderForLayoutPosition(selectedPosition)?.itemView as? RecView
        val uri = card?.wallpaperUri?.takeIf { it.isNotBlank() }
        val signature = if (uri != null) card?.signature else null
        if (type == 2) {
            mLastReportedBackground = uri
            return
        }
        if (type == 1 || mLastReportedBackground != uri || uri == null) {
            mLastReportedBackground = uri
            mNotificationListener?.onBackgroundImageChanged(uri, signature)
        }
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