package com.amazon.tv.leanbacklauncher.integrations

import android.content.Context
import androidx.preference.PreferenceManager

internal object NetflixRecommendations {
    const val PACKAGE = "com.netflix.ninja"
    const val RESUME_ONLY = "netflix_recommendations_resume_only"
    private val resumeTitle = Regex("""\b(?:weiter\s*schauen|continue\s+watching)\b""", RegexOption.IGNORE_CASE)

    fun resumeOnly(context: Context): Boolean =
        PreferenceManager.getDefaultSharedPreferences(context).getBoolean(RESUME_ONLY, true)

    fun setResumeOnly(context: Context, value: Boolean) {
        PreferenceManager.getDefaultSharedPreferences(context).edit().putBoolean(RESUME_ONLY, value).apply()
    }

    fun isResumeTitle(title: CharSequence?): Boolean =
        title != null && resumeTitle.containsMatchIn(title)
}
