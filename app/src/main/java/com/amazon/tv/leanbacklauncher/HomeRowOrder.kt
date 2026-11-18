package com.amazon.tv.leanbacklauncher

import android.content.Context
import androidx.preference.PreferenceManager
import com.amazon.tv.firetv.leanbacklauncher.apps.RowType

internal object HomeRowOrder {
    private const val KEY = "home_content_row_order"
    val defaults = listOf(RowType.NOTIFICATIONS, RowType.FOR_YOU, RowType.FAVORITES,
        RowType.VIDEO, RowType.MUSIC, RowType.GAMES, RowType.APPS, RowType.INPUTS, RowType.SETTINGS)

    fun read(context: Context): List<RowType> {
        val stored = PreferenceManager.getDefaultSharedPreferences(context).getString(KEY, "").orEmpty()
        val known = stored.split(',').mapNotNull { name -> defaults.find { it.name == name } }.distinct()
        return known + defaults.filterNot { it in known }
    }

    fun save(context: Context, rows: List<RowType>) {
        PreferenceManager.getDefaultSharedPreferences(context).edit()
            .putString(KEY, rows.joinToString(",") { it.name }).apply()
    }

    fun title(type: RowType): Int = when (type) {
        RowType.NOTIFICATIONS -> R.string.row_continue_title
        RowType.FOR_YOU -> R.string.modern_home_recommendations
        RowType.FAVORITES -> R.string.category_label_favorites
        RowType.VIDEO -> R.string.category_label_videos
        RowType.MUSIC -> R.string.category_label_music
        RowType.GAMES -> R.string.category_label_games
        RowType.INPUTS -> R.string.category_label_inputs
        RowType.SETTINGS -> R.string.category_label_settings
        else -> R.string.category_label_apps
    }
}
