package com.amazon.tv.leanbacklauncher.settings

import android.content.Context
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import androidx.preference.CheckBoxPreference
import androidx.preference.PreferenceViewHolder
import com.amazon.tv.leanbacklauncher.R

internal class ConfigurableRecommendationPreference(
    context: Context,
    private val configure: () -> Unit,
) : CheckBoxPreference(context) {
    init {
        widgetLayoutResource = R.layout.recommendation_preference_widget
    }

    override fun onBindViewHolder(holder: PreferenceViewHolder) {
        super.onBindViewHolder(holder)
        val row = holder.itemView as ViewGroup
        row.setPaddingRelative(row.paddingStart, row.paddingTop, row.paddingStart, row.paddingBottom)
        row.descendantFocusability = ViewGroup.FOCUS_BEFORE_DESCENDANTS
        val button = holder.findViewById(R.id.recommendation_settings_button) as ImageButton
        button.contentDescription = context.getString(R.string.rec_configure_app, title)
        button.setOnClickListener { configure() }
        val rtl = row.layoutDirection == View.LAYOUT_DIRECTION_RTL
        val towardButton = if (rtl) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT
        val towardRow = if (rtl) KeyEvent.KEYCODE_DPAD_RIGHT else KeyEvent.KEYCODE_DPAD_LEFT
        row.setOnKeyListener { _, key, event ->
            key == towardButton && event.action == KeyEvent.ACTION_DOWN && button.requestFocus()
        }
        button.setOnKeyListener { _, key, event ->
            key == towardRow && event.action == KeyEvent.ACTION_DOWN && row.requestFocus()
        }
    }
}
