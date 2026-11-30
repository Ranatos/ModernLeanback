package com.amazon.tv.leanbacklauncher.settings

import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.os.Bundle
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.toDrawable
import androidx.leanback.app.GuidedStepSupportFragment
import androidx.leanback.widget.GuidanceStylist.Guidance
import androidx.leanback.widget.GuidedAction
import com.amazon.tv.firetv.leanbacklauncher.util.SharedPreferencesUtil
import com.amazon.tv.leanbacklauncher.apps.AppVisibility
import com.amazon.tv.leanbacklauncher.R
import com.amazon.tv.leanbacklauncher.util.Util.refreshHome

class LegacyHiddenPreferenceFragment : GuidedStepSupportFragment() {
    private var mActionToPackageMap: HashMap<Long, String>? = null

    companion object {
        private const val ACTION_ID_RESET = -1L
    }

    override fun onCreateGuidance(savedInstanceState: Bundle?): Guidance {
        return Guidance(
            getString(R.string.app_visibility_title),
            getString(R.string.app_visibility_description),
            getString(R.string.settings_dialog_title),
            ResourcesCompat.getDrawable(resources, R.drawable.ic_settings_home, null)
        )
    }

    override fun onResume() {
        super.onResume()
        loadHiddenApps()
    }

    private fun buildBannerFromIcon(icon: Drawable?): Drawable {
        val resources = resources
        val bannerWidth = resources.getDimensionPixelSize(R.dimen.preference_item_banner_width)
        val bannerHeight = resources.getDimensionPixelSize(R.dimen.preference_item_banner_height)
        val iconSize = resources.getDimensionPixelSize(R.dimen.preference_item_icon_size)
        val bitmap = createBitmap(bannerWidth, bannerHeight)
        val canvas = Canvas(bitmap)
        canvas.drawColor(
            ResourcesCompat.getColor(
                resources,
                R.color.preference_item_banner_background,
                null
            )
        )
        icon?.let {
            it.setBounds(
                (bannerWidth - iconSize) / 2,
                (bannerHeight - iconSize) / 2,
                (bannerWidth + iconSize) / 2,
                (bannerHeight + iconSize) / 2
            )
            it.draw(canvas)
        }
        return bitmap.toDrawable(resources)
    }

    override fun onGuidedActionClicked(action: GuidedAction) {
        val preferences = SharedPreferencesUtil.instance(requireContext())!!
        if (action.id == ACTION_ID_RESET) {
            preferences.resetAppVisibility()
            loadHiddenApps()
        } else {
            mActionToPackageMap?.get(action.id)?.let { preferences.setAppVisible(it, action.isChecked) }
        }
        AppVisibility.changed(requireContext())
    }

    private fun loadHiddenApps() {
        if (!isAdded) return
        val context = requireContext()
        val preferences = SharedPreferencesUtil.instance(context)!!
        mActionToPackageMap = HashMap()
        val actions = ArrayList<GuidedAction>()
        actions.add(GuidedAction.Builder(context).id(ACTION_ID_RESET)
            .title(getString(R.string.app_visibility_reset)).build())
        AppVisibility.entries(context).forEachIndexed { index, entry ->
            val packageName = entry.info.activityInfo.packageName
            mActionToPackageMap!![index.toLong()] = packageName
            actions.add(GuidedAction.Builder(context).id(index.toLong())
                .title(entry.info.loadLabel(context.packageManager))
                .description(packageName)
                .icon(buildBannerFromIcon(entry.info.loadIcon(context.packageManager)))
                .checkSetId(GuidedAction.CHECKBOX_CHECK_SET_ID)
                .checked(AppVisibility.visible(context, entry)).build())
        }
        setActions(actions)
    }
}
