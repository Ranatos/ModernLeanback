package com.amazon.tv.leanbacklauncher.util

import android.content.Context
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import android.widget.Button
import android.widget.CheckedTextView
import android.widget.EditText
import android.widget.RadioButton
import android.widget.Switch
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.LayoutInflaterCompat
import androidx.leanback.widget.GuidedActionEditText
import com.amazon.tv.leanbacklauncher.R

internal object ProductSans {
    fun applyTo(view: TextView) {
        val face = when (view.typeface?.style) {
            Typeface.BOLD -> R.font.product_sans_bold
            Typeface.ITALIC -> R.font.product_sans_italic
            Typeface.BOLD_ITALIC -> R.font.product_sans_bold_italic
            else -> R.font.product_sans_regular
        }
        view.typeface = ResourcesCompat.getFont(view.context, face)
    }

    // Leanback settings use framework widgets, which cannot load font resources on Android 7.
    fun installSettingsInflater(inflater: LayoutInflater) {
        LayoutInflaterCompat.setFactory2(inflater, object : LayoutInflater.Factory2 {
            override fun onCreateView(parent: View?, name: String, context: Context, attrs: AttributeSet): View? =
                onCreateView(name, context, attrs)

            override fun onCreateView(name: String, context: Context, attrs: AttributeSet): View? {
                val view = when (name.removePrefix("android.widget.")) {
                    "TextView" -> TextView(context, attrs)
                    "Button" -> Button(context, attrs)
                    "EditText" -> EditText(context, attrs)
                    "CheckedTextView" -> CheckedTextView(context, attrs)
                    "RadioButton" -> RadioButton(context, attrs)
                    "Switch" -> Switch(context, attrs)
                    GuidedActionEditText::class.java.name -> GuidedActionEditText(context, attrs)
                    else -> return null
                }
                applyTo(view)
                return view
            }
        })
    }
}
