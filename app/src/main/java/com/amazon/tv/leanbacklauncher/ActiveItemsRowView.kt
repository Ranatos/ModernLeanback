package com.amazon.tv.leanbacklauncher

import android.content.Context
import android.util.AttributeSet
import android.view.View
import android.view.KeyEvent
import androidx.leanback.widget.ViewHolderTask
import androidx.recyclerview.widget.RecyclerView
import android.view.ViewGroup
import android.view.ViewGroup.OnHierarchyChangeListener
import androidx.leanback.widget.HorizontalGridView
import com.amazon.tv.firetv.leanbacklauncher.apps.AppCategory
import com.amazon.tv.firetv.leanbacklauncher.apps.RowPreferences
import com.amazon.tv.firetv.leanbacklauncher.apps.RowPreferences.getAppsColumns
import com.amazon.tv.firetv.leanbacklauncher.apps.RowType
import com.amazon.tv.leanbacklauncher.animation.ParticipatesInScrollAnimation
import com.amazon.tv.leanbacklauncher.animation.ViewDimmer
import com.amazon.tv.leanbacklauncher.animation.ViewDimmer.DimState
import com.amazon.tv.leanbacklauncher.apps.AppsAdapter
import com.amazon.tv.leanbacklauncher.capabilities.LauncherConfiguration
import kotlin.math.abs

open class ActiveItemsRowView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyle: Int = 0
) : HorizontalGridView(context, attrs, defStyle), OnHierarchyChangeListener {
    //    private val TAG by lazy { if (BuildConfig.DEBUG) ("[*]" + javaClass.simpleName).take(21) else javaClass.simpleName }
    protected open val circularNavigationEnabled: Boolean get() = true
    private var keepAtListStart = true
    private var circularTransitionInProgress = false
    private var carouselSnapshot: android.graphics.Bitmap? = null
    private var carouselIncoming: android.graphics.Bitmap? = null
    private var carouselClipLeft = 0f
    private var carouselClipRight = 0f
    private var carouselAnimationsDisabled = false
    private var carouselAnimator: android.animation.ValueAnimator? = null
    private var carouselOffset = 0f
    private var carouselDistance = 0f
    private var carouselWaiting = false
    private var carouselSeam = 0f
    private var carouselLayoutReady: android.view.ViewTreeObserver.OnPreDrawListener? = null
    private val cancelCarousel = Runnable { clearCarousel() }

    private fun clearCarousel() {
        carouselLayoutReady?.let { viewTreeObserver.removeOnPreDrawListener(it) }
        carouselLayoutReady = null
        carouselAnimator?.cancel()
        suppressLayout(false)
        carouselAnimator = null
        carouselSnapshot?.recycle()
        carouselSnapshot = null
        carouselIncoming?.recycle()
        carouselIncoming = null
        restoreCarouselAnimations()
        carouselOffset = 0f
        carouselWaiting = false
        circularTransitionInProgress = false
        removeCallbacks(cancelCarousel)
        invalidate()
    }

    private fun carouselFrame(): android.graphics.Bitmap {
        val bitmap = android.graphics.Bitmap.createBitmap(width, height, android.graphics.Bitmap.Config.ARGB_8888)
        // Bypass our transition layers and capture the actual, settled card geometry.
        super.dispatchDraw(android.graphics.Canvas(bitmap))
        return bitmap
    }

    private fun setCarouselAnimations(view: View, enabled: Boolean) {
        if (view is ParticipatesInScrollAnimation) view.setAnimationsEnabled(enabled)
        if (!enabled) when (view) {
            is com.amazon.tv.leanbacklauncher.apps.BannerView -> view.settleFocusForCarousel()
            is com.amazon.tv.leanbacklauncher.notifications.RecView -> view.settleFocusForCarousel()
        }
        if (view is ViewGroup) for (index in 0 until view.childCount)
            setCarouselAnimations(view.getChildAt(index), enabled)
    }

    private fun restoreCarouselAnimations() {
        if (carouselAnimationsDisabled) {
            // Geometry was settled before the transition; settling again requests another layout.
            carouselAnimationsDisabled = false
            setCarouselAnimations(this, true)
        }
    }

    private fun visibleCardBounds(card: View): android.graphics.RectF =
        android.graphics.RectF(0f, 0f, card.width.toFloat(), card.height.toFloat()).apply {
            card.matrix.mapRect(this)
            offset(card.left.toFloat(), card.top.toFloat())
        }

    override fun dispatchDraw(canvas: android.graphics.Canvas) {
        val outgoing = carouselSnapshot
        if (outgoing == null) { super.dispatchDraw(canvas); return }
        if (carouselWaiting) { canvas.drawBitmap(outgoing, 0f, 0f, null); return }

        // Both sides use one offset and one clock; focus and layout remain frozen.
        val seam = carouselSeam + carouselOffset
        val saved = canvas.save()
        canvas.clipRect(carouselClipLeft, -height.toFloat(), carouselClipRight, height * 2f)
        val oldLayer = canvas.save()
        if (carouselDistance > 0) canvas.clipRect(carouselClipLeft, -height.toFloat(), seam, height * 2f)
        else canvas.clipRect(seam, -height.toFloat(), carouselClipRight, height * 2f)
        canvas.drawBitmap(outgoing, carouselOffset - carouselDistance, 0f, null)
        canvas.restoreToCount(oldLayer)
        val newLayer = canvas.save()
        if (carouselDistance > 0) canvas.clipRect(seam, -height.toFloat(), carouselClipRight, height * 2f)
        else canvas.clipRect(carouselClipLeft, -height.toFloat(), seam, height * 2f)
        canvas.translate(carouselOffset, 0f)
        // Render the actual incoming cards throughout the transition. Software snapshots can
        // rasterize focus outlines/images differently and visibly resize at the final handoff.
        super.dispatchDraw(canvas)
        canvas.restoreToCount(newLayer)
        canvas.restoreToCount(saved)
    }

    private fun animateCircularTransition(forward: Boolean) {
        if (width <= 0 || height <= 0) return
        val oldCard = findViewHolderForAdapterPosition(selectedPosition)?.itemView ?: return
        carouselAnimationsDisabled = true
        setCarouselAnimations(this, false)
        itemAnimator?.endAnimations()
        val oldBounds = visibleCardBounds(oldCard)
        val snapshot = carouselFrame()
        circularTransitionInProgress = true
        carouselSnapshot = snapshot
        carouselWaiting = true
        val count = adapter?.itemCount ?: 0
        if (count == 0) { clearCarousel(); return }
        val target = if (forward) 0 else count - 1
        keepAtListStart = target == 0
        itemAnimator?.endAnimations()
        setSelectedPosition(target, object : ViewHolderTask {
            override fun run(viewHolder: RecyclerView.ViewHolder) {
                if (!circularTransitionInProgress) return
                setCarouselAnimations(viewHolder.itemView, false)
                if (hasFocus()) viewHolder.itemView.requestFocus()
                setCarouselAnimations(this@ActiveItemsRowView, false)
                // Wait for final bounds, then place the target directly beyond the outgoing card.
                val ready = object : android.view.ViewTreeObserver.OnPreDrawListener {
                    override fun onPreDraw(): Boolean {
                    if (!circularTransitionInProgress) {
                        viewTreeObserver.removeOnPreDrawListener(this)
                        carouselLayoutReady = null
                        return true
                    }
                    // Focus can request a second measure pass from inside Leanback's layout.
                    // Do not freeze the pre-focus card height and resize it after the slide.
                    if (viewHolder.itemView.isLayoutRequested || this@ActiveItemsRowView.isLayoutRequested) {
                        postInvalidateOnAnimation()
                        return false
                    }
                    viewTreeObserver.removeOnPreDrawListener(this)
                    carouselLayoutReady = null
                    // Target bounds are final now; keep feed updates from moving them mid-transition.
                    suppressLayout(true)
                    val card = viewHolder.itemView
                    val newBounds = visibleCardBounds(card)
                    val gap = resources.getDimensionPixelSize(R.dimen.inter_card_spacing)
                    val rightward = forward != (layoutDirection == LAYOUT_DIRECTION_RTL)
                    carouselDistance = if (rightward) oldBounds.right + gap - newBounds.left
                        else oldBounds.left - gap - newBounds.right
                    carouselSeam = if (rightward) newBounds.left - gap / 2f else newBounds.right + gap / 2f
                    carouselClipLeft = minOf(paddingLeft.toFloat(), oldBounds.left, newBounds.left) - gap / 2f
                    carouselClipRight = maxOf((width - paddingRight).toFloat(), oldBounds.right, newBounds.right) + gap / 2f
                    carouselOffset = carouselDistance
                    carouselWaiting = false
                    carouselAnimator = android.animation.ValueAnimator.ofFloat(carouselDistance, 0f).apply {
                        duration = 240L
                        interpolator = android.view.animation.DecelerateInterpolator()
                        addUpdateListener { carouselOffset = it.animatedValue as Float; invalidate() }
                        addListener(object : android.animation.AnimatorListenerAdapter() {
                            override fun onAnimationEnd(animation: android.animation.Animator) {
                                carouselSnapshot?.recycle()
                                carouselSnapshot = null
                                carouselIncoming?.recycle()
                                carouselIncoming = null
                                restoreCarouselAnimations()
                                circularTransitionInProgress = false
                                suppressLayout(false)
                                removeCallbacks(cancelCarousel)
                                invalidate()
                            }
                        })
                        start()
                    }
                    return true
                    }
                }
                carouselLayoutReady = ready
                viewTreeObserver.addOnPreDrawListener(ready)
                invalidate()
            }
        })
        postDelayed(cancelCarousel, 1500L)
    }

    override fun onDetachedFromWindow() {
        clearCarousel()
        removeCallbacks(restoreListStart)
        super.onDetachedFromWindow()
    }
    private val restoreListStart = Runnable {
        if (keepAtListStart && (adapter?.itemCount ?: 0) > 0) selectedPosition = 0
    }

    private fun keepStartAfterUpdate() {
        if (keepAtListStart) {
            removeCallbacks(restoreListStart)
            post(restoreListStart)
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val horizontal = event.keyCode == KeyEvent.KEYCODE_DPAD_LEFT ||
            event.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT
        if (event.action == KeyEvent.ACTION_DOWN && horizontal && hasFocus()) {
            if (circularTransitionInProgress) return true
            keepAtListStart = false
            removeCallbacks(restoreListStart)
            val count = adapter?.itemCount ?: 0
            val forward = (event.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) !=
                (layoutDirection == LAYOUT_DIRECTION_RTL)
            val target = when {
                circularNavigationEnabled && aNumRows <= 1 && count > 1 &&
                    forward && selectedPosition == count - 1 -> 0
                circularNavigationEnabled && aNumRows <= 1 && count > 1 &&
                    !forward && selectedPosition == 0 -> count - 1
                else -> -1
            }
            if (target >= 0) {
                keepAtListStart = target == 0
                animateCircularTransition(forward)
                return true
            }
            val handled = super.dispatchKeyEvent(event)
            keepAtListStart = selectedPosition == 0
            return handled
        }
        return super.dispatchKeyEvent(event)
    }

    private val mCardElevationSupported: Boolean
    private var mCardSpacing = 0
    private var mChangeObserver: AdapterDataObserver
    protected var mDimState: DimState
    private var mIsAdjustable = false
    var aNumRows = 0
        private set
    private var mRowHeight = 0
    private var rowType: RowType? = null

    init {
        mChangeObserver = object : AdapterDataObserver() {
            override fun onChanged() {
                val adapter = this@ActiveItemsRowView.adapter
                if (adapter is AppsAdapter)
                    rowType = adapter.getRowType()
                //if (BuildConfig.DEBUG) Log.d(TAG, "onChanged() rowType: $rowType aNumRows: $aNumRows")
                //this@ActiveItemsRowView.adjustNumRows()
                this@ActiveItemsRowView.adjustNumRows(rowType)
                keepStartAfterUpdate()
                if (adapter is AppsAdapter && adapter.takeItemsHaveBeenSorted()) {
                    this@ActiveItemsRowView.selectedPosition = 0
                    //if (BuildConfig.DEBUG) Log.d(TAG, "onChanged() setSelectedPosition(0)")
                }
            }

            override fun onItemRangeInserted(positionStart: Int, itemCount: Int) {
                val adapter = this@ActiveItemsRowView.adapter
                if (adapter is AppsAdapter)
                    rowType = adapter.getRowType()
                //if (BuildConfig.DEBUG) Log.d(TAG, "rowType: $rowType onItemRangeInserted(positionStart $positionStart, itemCount $itemCount)")
                //this@ActiveItemsRowView.adjustNumRows()
                this@ActiveItemsRowView.adjustNumRows(rowType)
                keepStartAfterUpdate()
            }

            override fun onItemRangeRemoved(positionStart: Int, itemCount: Int) {
                val adapter = this@ActiveItemsRowView.adapter
                if (adapter is AppsAdapter)
                    rowType = adapter.getRowType()
                //if (BuildConfig.DEBUG) Log.d(TAG, "rowType: $rowType onItemRangeRemoved(positionStart $positionStart, itemCount $itemCount)")
                //this@ActiveItemsRowView.adjustNumRows()
                this@ActiveItemsRowView.adjustNumRows(rowType)
            }
        }
        isChildrenDrawingOrderEnabled = true
        setAnimateChildLayout(true)
        mDimState = DimState.INACTIVE
        mCardElevationSupported = LauncherConfiguration.getInstance().isCardElevationEnabled
    }

    override fun hasOverlappingRendering(): Boolean {
        return hasFocus() && super.hasOverlappingRendering()
    }

    override fun setAdapter(adapter: Adapter<*>?) {
        removeCallbacks(restoreListStart)
        keepAtListStart = true
        getAdapter()?.unregisterAdapterDataObserver(mChangeObserver)
        super.setAdapter(adapter)
        adapter?.registerAdapterDataObserver(mChangeObserver)
    }

    override fun onChildAttachedToWindow(child: View) {
        super.onChildAttachedToWindow(child)
        if (carouselAnimationsDisabled) setCarouselAnimations(child, false)
        child.isActivated = ViewDimmer.dimStateToActivated(mDimState)
        if (child is DimmableItem) {
            (child as DimmableItem).setDimState(mDimState, false)
        }
        if (mCardElevationSupported) {
            child.z = resources.getDimensionPixelOffset(R.dimen.unselected_item_z).toFloat()
        }
    }

    override fun setActivated(activated: Boolean) {
        if (ViewDimmer.dimStateToActivated(mDimState) != activated) {
            mDimState = ViewDimmer.activatedToDimState(activated)
            val count = childCount
            for (i in 0 until count) {
                val view = getChildAt(i)
                if (view is DimmableItem) {
                    (view as DimmableItem).setDimState(mDimState, false)
                }
            }
        }
        super.setActivated(activated)
    }

    val isRowActive: Boolean
        get() = ViewDimmer.dimStateToActivated(mDimState)

    fun setIsNumRowsAdjustable(isAdjustable: Boolean) {
        mIsAdjustable = isAdjustable
        setOnHierarchyChangeListener(if (isAdjustable) this else null)
    }

    // called on HomeScreenAdapter initAppRow
    fun adjustNumRows(numRows: Int, cardSpacing: Int, rowHeight: Int) {
        if (mIsAdjustable && this.aNumRows != numRows) {
            //if (BuildConfig.DEBUG) Log.w(TAG, "adjustNumRows[$numRows] was $aNumRows")
            this.aNumRows = numRows
            mCardSpacing = cardSpacing
            mRowHeight = rowHeight
            post {
                val lp = this@ActiveItemsRowView.layoutParams
                lp.height =
                    this@ActiveItemsRowView.aNumRows * mRowHeight + (this@ActiveItemsRowView.aNumRows - 1) * mCardSpacing + (this@ActiveItemsRowView.paddingTop + this@ActiveItemsRowView.paddingBottom)
                //if (BuildConfig.DEBUG) Log.w(TAG, "new height: ${this@ActiveItemsRowView.layoutParams.height}")
                setNumRows(this@ActiveItemsRowView.aNumRows)
                //if (BuildConfig.DEBUG) Log.w(TAG, "call setNumRows($aNumRows)")
                this@ActiveItemsRowView.setRowHeight(mRowHeight)
                //if (BuildConfig.DEBUG) Log.w(TAG, "set RowHeight($mRowHeight)")
            }
        }
    }

    // called on onChanged / onItemRangeInserted / onItemRangeRemoved / onChildViewAdded / onChildViewRemoved
    private fun adjustNumRows(type: RowType?) {
        type?.let {
            // calculate number of rows based on maxApps:
            // always fill a least one full row of maxApps
            val curApps = adapter?.itemCount ?: 0
            val maxCols = getAppsColumns(context)
            var base = abs(curApps / maxCols)
            val lost = (maxCols * (base + 1)) - curApps
            if (lost < base + 1) base += 1
            val userMax: Int = when (type) {
                RowType.APPS -> RowPreferences.getRowMax(AppCategory.OTHER, context)
                RowType.VIDEO -> RowPreferences.getRowMax(AppCategory.VIDEO, context)
                RowType.MUSIC -> RowPreferences.getRowMax(AppCategory.MUSIC, context)
                RowType.GAMES -> RowPreferences.getRowMax(AppCategory.GAME, context)
                RowType.FAVORITES -> RowPreferences.getFavoriteRowMax(context)
                else -> context.resources.getInteger(R.integer.max_num_banner_rows)
            }
            //if (BuildConfig.DEBUG) Log.d(TAG, "adjustNumRows($type) curApps:$curApps maxCols:$maxCols userMax:$userMax")
            // numRows
            val maxRows =
                if (base > 0) base.coerceAtMost(userMax) else resources.getInteger(R.integer.min_num_banner_rows)
            // apply numRows
            adjustNumRows(maxRows, mCardSpacing, mRowHeight)
        }
    }

//    private fun adjustNumRows() { // UNUSED
//        val integer: Int = if (aNumRows > 0) aNumRows else {
//            if (adapter!!.itemCount > getAppsColumns(context)) {
//                resources.getInteger(R.integer.max_num_banner_rows)
//            } else {
//                resources.getInteger(R.integer.min_num_banner_rows)
//            }
//        }
//        // apply
//        adjustNumRows(integer, mCardSpacing, mRowHeight)
//    }

    override fun childHasTransientStateChanged(child: View, hasTransientState: Boolean) {}

    override fun onChildViewAdded(parent: View, child: View) {
        //if (BuildConfig.DEBUG) Log.d(TAG, "onChildViewAdded() adjustNumRows($rowType)")
        //adjustNumRows()
        adjustNumRows(rowType)
    }

    override fun onChildViewRemoved(parent: View, child: View) {
        //if (BuildConfig.DEBUG) Log.d(TAG, "onChildViewRemoved() adjustNumRows($rowType)")
        //adjustNumRows()
        adjustNumRows(rowType)
    }

    override fun onScrollStateChanged(state: Int) {
        super.onScrollStateChanged(state)
        if (!carouselAnimationsDisabled && !circularTransitionInProgress) enableAnimations(this)
    }

    private fun enableAnimations(view: View) {
        if (view is ParticipatesInScrollAnimation) {
            (view as ParticipatesInScrollAnimation).setAnimationsEnabled(true)
        }
        if (view is ViewGroup) {
            val count = view.childCount
            for (i in 0 until count) {
                enableAnimations(view.getChildAt(i))
            }
        }
    }

    override fun focusSearch(focused: View, direction: Int): View {
        if (direction == FOCUS_LEFT || direction == FOCUS_RIGHT) {
            if (!carouselAnimationsDisabled && !circularTransitionInProgress) enableAnimations(this)
        }
        return super.focusSearch(focused, direction)
    }

}