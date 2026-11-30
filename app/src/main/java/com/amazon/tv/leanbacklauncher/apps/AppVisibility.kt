package com.amazon.tv.leanbacklauncher.apps

import android.content.Context
import android.content.Intent
import android.content.pm.ResolveInfo
import com.amazon.tv.firetv.leanbacklauncher.util.SharedPreferencesUtil
import com.amazon.tv.leanbacklauncher.settings.SettingsFragment
import com.amazon.tv.leanbacklauncher.util.Util
import java.text.Collator

internal object AppVisibility {
    data class Entry(val info: ResolveInfo, val television: Boolean)

    fun entries(context: Context): List<Entry> {
        val pm = context.packageManager
        val tv = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER), 0)
        val normal = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
        val tvPackages = tv.map { it.activityInfo.packageName }.toSet()
        val collator = Collator.getInstance()
        return (tv + normal).filter {
            it.activityInfo.enabled && it.activityInfo.applicationInfo.enabled && it.activityInfo.packageName != context.packageName
        }.distinctBy { it.activityInfo.packageName }
            .map { Entry(it, it.activityInfo.packageName in tvPackages) }
            .sortedWith { a, b -> collator.compare(a.info.loadLabel(pm).toString(), b.info.loadLabel(pm).toString()) }
    }

    fun visible(context: Context, entry: Entry): Boolean {
        val preferences = SharedPreferencesUtil.instance(context)!!
        val packageName = entry.info.activityInfo.packageName
        return !preferences.isHidden(packageName) &&
            (preferences.isExplicitlyShown(packageName) || entry.television || !Util.isSystemApp(context, packageName))
    }

    fun changed(context: Context) {
        AppsManager.getInstance(context)?.refreshLaunchPointList()
        SettingsFragment.needRestartHome = true
        Util.refreshHome(context)
    }
}
