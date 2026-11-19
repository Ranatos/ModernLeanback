package com.amazon.tv.leanbacklauncher

import android.util.Log
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.TextView
import androidx.leanback.widget.BaseGridView
import androidx.leanback.widget.VerticalGridView
import androidx.leanback.widget.ViewHolderTask
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.RecyclerView
import com.amazon.tv.firetv.leanbacklauncher.apps.RowPreferences
import com.amazon.tv.leanbacklauncher.apps.UserAppsAdapter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class HomeNavigation(
    private val activity: MainActivity,
    private val home: VerticalGridView,
) {
    private val header: View = activity.findViewById(R.id.home_navigation_bar)
    private val homeButton: View = header.findViewById(R.id.home_start_button)
    private val appsButton: View = header.findViewById(R.id.home_apps_button)
    private val appsGrid: VerticalGridView = activity.findViewById(R.id.home_all_apps)
    private val emptyMessage: TextView = activity.findViewById(R.id.home_apps_empty)
    private val appsAdapter = UserAppsAdapter(activity)
    private var loadJob: Job? = null
    private var homeFocus: View? = null
    private var pendingContentFocus = false
    private var appsColumns = 1
    private var appMessage = R.string.home_apps_loading
    var showingApps = false
        private set

    init {
        header.visibility = View.VISIBLE
        header.viewTreeObserver.addOnGlobalFocusChangeListener { _, focused ->
            if (focused != null) {
                val card = focused as? com.amazon.tv.leanbacklauncher.notifications.RecView
                if (card?.wallpaperUri.isNullOrBlank()) activity.restoreDefaultBackground()
            }
            if (!showingApps && home.hasFocus() && isContentCard(focused)) {
                homeFocus = focused
                pendingContentFocus = false
            }
            if (showingApps && appsGrid.hasFocus()) pendingContentFocus = false
        }
        homeButton.isActivated = true
        home.setOnKeyInterceptListener { event ->
            if (event.keyCode == KeyEvent.KEYCODE_DPAD_UP && home.selectedPosition <= 0) {
                if (event.action == KeyEvent.ACTION_DOWN) homeButton.requestFocus()
                true
            } else false
        }
        appsGrid.setOnKeyInterceptListener { event ->
            val position = appsGrid.selectedPosition
            val topRow = position >= 0 && position < appsColumns
            if (event.keyCode == KeyEvent.KEYCODE_DPAD_UP && topRow) {
                if (event.action == KeyEvent.ACTION_DOWN) appsButton.requestFocus()
                true
            } else false
        }
        homeButton.setOnClickListener {
            showHome(restoreFocus = false)
            activity.homeAdapter?.focusFirstRecommendation(home)
        }
        appsButton.setOnClickListener { showApps() }
        for (button in listOf(homeButton, appsButton)) {
            button.setOnKeyListener { _, keyCode, event ->
                if (keyCode != KeyEvent.KEYCODE_DPAD_DOWN) false
                else {
                    if (event.action == KeyEvent.ACTION_DOWN) focusContent()
                    true
                }
            }
        }
        appsGrid.adapter = appsAdapter
        appsGrid.focusScrollStrategy = BaseGridView.FOCUS_SCROLL_ITEM
        appsGrid.setVerticalSpacing(activity.resources.getDimensionPixelSize(R.dimen.home_app_grid_spacing))
        appsGrid.setHorizontalSpacing(activity.resources.getDimensionPixelSize(R.dimen.home_app_grid_spacing))
        appsGrid.addOnLayoutChangeListener { _, left, _, right, _, oldLeft, _, oldRight, _ ->
            if (right - left != oldRight - oldLeft) updateColumns()
        }
        appsGrid.nextFocusUpId = R.id.home_apps_button
        focusHomeTab()
        home.adapter?.registerAdapterDataObserver(object : RecyclerView.AdapterDataObserver() {
            override fun onChanged() = onHomeContentChanged()
            override fun onItemRangeInserted(positionStart: Int, itemCount: Int) = onHomeContentChanged()
        })
        refreshApps()
    }

    private fun isContentCard(view: View?): Boolean =
        view is com.amazon.tv.leanbacklauncher.notifications.RecView ||
            view is com.amazon.tv.leanbacklauncher.apps.BannerView

    fun onHomeContentChanged() {
        if (pendingContentFocus && header.hasFocus()) header.post {
            if (pendingContentFocus && header.hasFocus()) focusContent()
        }
    }

    fun refreshApps() {
        if (loadJob?.isActive == true) return
        loadJob = activity.lifecycleScope.launch {
            try {
                val apps = withContext(Dispatchers.IO) { appsAdapter.loadApps() }
                appsAdapter.submit(apps)
                appMessage = R.string.home_no_user_apps
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w("HomeNavigation", "Unable to load user apps", error)
                appMessage = R.string.home_apps_load_failed
            }
            updateAppMessage()
            onHomeContentChanged()
        }
    }

    private fun updateAppMessage() {
        emptyMessage.setText(appMessage)
        emptyMessage.visibility = if (showingApps && appsAdapter.itemCount == 0) View.VISIBLE else View.GONE
    }

    fun showHome(restoreFocus: Boolean): Boolean {
        if (!showingApps) return false
        showingApps = false
        emptyMessage.visibility = View.GONE
        transitionTo(home, appsGrid)
        homeButton.isActivated = true
        appsButton.isActivated = false
        if (restoreFocus && homeFocus?.requestFocus() != true) homeButton.requestFocus()
        return true
    }

    fun focusHomeTab() {
        homeButton.requestFocus()
    }

    private fun showApps() {
        if (!showingApps) {
            home.findFocus()?.let { homeFocus = it }
            showingApps = true
            transitionTo(appsGrid, home)
            homeButton.isActivated = false
            appsButton.isActivated = true
            updateColumns()
            updateAppMessage()
            refreshApps()
        }
        appsButton.requestFocus()
    }

    private fun transitionTo(incoming: VerticalGridView, outgoing: VerticalGridView) {
        incoming.animate().withEndAction(null).cancel()
        outgoing.animate().withEndAction(null).cancel()
        val wasVisible = incoming.visibility == View.VISIBLE
        incoming.visibility = View.VISIBLE
        incoming.descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
        outgoing.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        val direction = (if (showingApps) 1f else -1f) *
            (if (header.layoutDirection == View.LAYOUT_DIRECTION_RTL) -1f else 1f)
        val distance = maxOf(incoming.width, outgoing.width).toFloat()
        if (!wasVisible) {
            incoming.alpha = 0.5f
            incoming.translationX = direction * distance
        }

        incoming.animate()
            .translationX(0f)
            .alpha(1f)
            .setDuration(240L)
            .setInterpolator(DecelerateInterpolator())
            .start()
        outgoing.animate()
            .translationX(-direction * distance)
            .alpha(0f)
            .setDuration(240L)
            .setInterpolator(DecelerateInterpolator())
            .withEndAction {
                outgoing.visibility = View.INVISIBLE
                outgoing.alpha = 1f
                outgoing.translationX = 0f
            }
            .start()
    }

    private fun updateColumns() {
        val resources = activity.resources
        val size = RowPreferences.getBannersSize(activity)
        val width = resources.getDimensionPixelSize(
            if (appsAdapter.circular) R.dimen.home_app_tile_width else R.dimen.banner_width
        ) * size / 100
        val spacing = resources.getDimensionPixelSize(R.dimen.home_app_grid_spacing)
        val available = appsGrid.width - appsGrid.paddingLeft - appsGrid.paddingRight
        appsColumns = ((available + spacing) / (width + spacing)).coerceAtLeast(1)
        appsGrid.setNumColumns(appsColumns)
    }

    private fun focusContent() {
        pendingContentFocus = true
        val content = if (showingApps) appsGrid else home
        content.visibility = View.VISIBLE
        content.descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
        if (!showingApps) (home as? HomeRowsGridView)?.beginFocusTransition()
        if (showingApps) {
            if (appsAdapter.itemCount == 0) return
            appsGrid.setSelectedPosition(appsGrid.selectedPosition.coerceIn(0, appsAdapter.itemCount - 1), object : ViewHolderTask {
                override fun run(viewHolder: RecyclerView.ViewHolder) {
                    viewHolder.itemView.requestFocus()
                }
            })
        } else {
            val previous = homeFocus?.takeIf { isContentCard(it) && it.isAttachedToWindow && it.isShown }
            if (previous?.requestFocus() != true || !home.hasFocus()) {
                homeFocus = null
                activity.homeAdapter?.focusFirstContent(home)
            }
        }
    }
}
