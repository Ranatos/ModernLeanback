package com.amazon.tv.leanbacklauncher

import android.content.Context
import java.util.*

class HomeScrollManager(context: Context) {
    private var mFractionFromTop = 0f
    private val mScrollListeners: ArrayList<HomeScrollFractionListener?> = arrayListOf()
    private var mScrollPosition = 0
    private val mScrollThreshold: Int

    init {
        val resources = context.resources
        mScrollThreshold = resources.getDimensionPixelOffset(R.dimen.home_scroll_size_search)
    }

    interface HomeScrollFractionListener {
        fun onScrollPositionChanged(i: Int, f: Float)
    }

    fun addHomeScrollListener(listener: HomeScrollFractionListener) {
        if (!mScrollListeners.contains(listener)) {
            mScrollListeners.add(listener)
            listener.onScrollPositionChanged(mScrollPosition, mFractionFromTop)
        }
    }

    fun removeHomeScrollListener(listener: HomeScrollFractionListener) {
        for (i in mScrollListeners.indices) {
            if (mScrollListeners[i] === listener) {
                mScrollListeners.removeAt(i)
                return
            }
        }
    }

    fun onScrolled(scrollPosition: Int) {
        if (mScrollPosition != scrollPosition) {
            mScrollPosition = scrollPosition
            mFractionFromTop = if (mScrollThreshold > 0) {
                0.0f.coerceAtLeast(1.0f.coerceAtMost(Math.abs(mScrollPosition.toFloat() / mScrollThreshold.toFloat())))
            } else {
                0.0f
            }
            updateListeners()
        }
    }

    private fun updateListeners() {
        for (i in mScrollListeners.indices) {
            mScrollListeners[i]!!.onScrollPositionChanged(mScrollPosition, mFractionFromTop)
        }
    }
}
