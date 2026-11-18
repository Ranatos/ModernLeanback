package com.amazon.tv.leanbacklauncher

import android.content.Context
import androidx.preference.PreferenceManager
import com.amazon.tv.leanbacklauncher.util.Util

internal object HomeAppearance {
    const val SHOW_WIFI = "home_show_wifi"
    const val SHOW_BLUETOOTH = "home_show_bluetooth"
    const val APP_SHAPE = "home_app_shape"
    const val RECOMMENDATION_SHAPE = "home_recommendation_shape"

    fun showWifi(context: Context): Boolean =
        PreferenceManager.getDefaultSharedPreferences(context).getBoolean(SHOW_WIFI, false)

    fun showBluetooth(context: Context): Boolean =
        PreferenceManager.getDefaultSharedPreferences(context).getBoolean(SHOW_BLUETOOTH, false)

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
        val radius = if (appShape(context) == AppShape.ROUNDED) R.dimen.home_app_banner_corner_radius
            else R.dimen.banner_corner_radius
        return context.resources.getDimension(radius)
    }

    fun hasRoundedRecommendations(context: Context): Boolean =
        Util.isAmazonDev(context) && PreferenceManager.getDefaultSharedPreferences(context)
            .getString(RECOMMENDATION_SHAPE, "rounded") == "rounded"
}
