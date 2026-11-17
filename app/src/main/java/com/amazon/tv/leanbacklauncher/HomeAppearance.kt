package com.amazon.tv.leanbacklauncher

import android.content.Context
import androidx.preference.PreferenceManager
import com.amazon.tv.firetv.leanbacklauncher.apps.RowPreferences
import com.amazon.tv.leanbacklauncher.util.Util

internal object HomeAppearance {
    const val APP_SHAPE = "home_app_shape"
    const val RECOMMENDATION_SHAPE = "home_recommendation_shape"

    enum class AppShape { CIRCLE, ROUNDED, ORIGINAL }

    fun appShape(context: Context): AppShape {
        if (!Util.isAmazonDev(context)) return AppShape.ORIGINAL
        return when (PreferenceManager.getDefaultSharedPreferences(context).getString(APP_SHAPE, "circle")) {
            "circle" -> AppShape.CIRCLE
            "rounded" -> AppShape.ROUNDED
            else -> AppShape.ORIGINAL
        }
    }

    fun appBannerRadius(context: Context): Float {
        val original = RowPreferences.getCorners(context).toFloat()
        val rounded = context.resources.getDimension(R.dimen.home_app_banner_corner_radius)
        return if (appShape(context) == AppShape.ROUNDED) maxOf(original, rounded) else original
    }

    fun hasRoundedRecommendations(context: Context): Boolean =
        Util.isAmazonDev(context) && PreferenceManager.getDefaultSharedPreferences(context)
            .getString(RECOMMENDATION_SHAPE, "rounded") == "rounded"
}
