package com.amazon.tv.leanbacklauncher.integrations

import android.content.Context
import androidx.preference.PreferenceManager
import com.amazon.tv.firetv.leanbacklauncher.apps.RowPreferences
import com.amazon.tv.tvrecommendations.TvRecommendation

internal object RecommendationRows {
    const val PREFIX = "recommendation_rows."
    const val FOR_YOU_ARGUMENT = "for_you"
    val primePackages = setOf("com.amazon.amazonvideo.livingroom", "com.amazon.avod")
    private val primeResume = Regex(
        """\b(?:weiter\s*(?:schauen|ansehen|abspielen)|fortsetzen|continue\s+watching|resume|watch\s+next)\b""",
        RegexOption.IGNORE_CASE,
    )

    fun enabledKey(forYou: Boolean): String = PREFIX + (if (forYou) "for_you" else "continue") + ".enabled"
    fun sourceKey(forYou: Boolean, packageName: String): String =
        PREFIX + (if (forYou) "for_you" else "continue") + ".source." + packageName

    fun enabled(context: Context, forYou: Boolean): Boolean {
        val legacyEnabled = RowPreferences.areRecommendationsEnabled(context)
        return legacyEnabled && PreferenceManager.getDefaultSharedPreferences(context)
            .getBoolean(enabledKey(forYou), legacyEnabled)
    }

    fun setEnabled(context: Context, forYou: Boolean, enabled: Boolean) {
        val preferences = PreferenceManager.getDefaultSharedPreferences(context)
        val legacyEnabled = RowPreferences.areRecommendationsEnabled(context)
        val editor = preferences.edit()
        for (row in listOf(false, true)) {
            if (!preferences.contains(enabledKey(row))) editor.putBoolean(enabledKey(row), legacyEnabled)
        }
        editor.putBoolean(enabledKey(forYou), enabled).apply()
        if (enabled) RowPreferences.setRecommendationsEnabled(context, true)
    }

    fun accepts(context: Context, rec: TvRecommendation, forYou: Boolean): Boolean {
        val source = rec.sourcePackageName ?: rec.packageName
        if (!PreferenceManager.getDefaultSharedPreferences(context).getBoolean(sourceKey(forYou, source), true)) {
            return false
        }
        // Prime resume is deliberately hidden for this release; discovery remains available.
        if (!forYou && source in primePackages && rec.group != LauncherRecommendations.NOW_GROUP) return false
        val continuing = when {
            rec.sourcePackageName != null && rec.group == LauncherRecommendations.NOW_GROUP -> true
            rec.sourcePackageName == Jellyfin.PACKAGE -> rec.group.orEmpty().startsWith("jellyfin.resume.")
            source == NetflixRecommendations.PACKAGE -> NetflixRecommendations.isResumeTitle(rec.title)
            source in primePackages -> primeResume.containsMatchIn(rec.group.orEmpty()) ||
                primeResume.containsMatchIn(rec.title?.toString().orEmpty()) ||
                (rec.progressMax > 0 && rec.progress > 0)
            else -> false
        }
        return continuing != forYou
    }
}
