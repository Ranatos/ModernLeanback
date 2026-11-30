package com.amazon.tv.firetv.leanbacklauncher.util

import android.content.Context
import android.content.SharedPreferences
import android.content.SharedPreferences.OnSharedPreferenceChangeListener

/**
 * Created by rockon999 on 3/7/18.
 */
class SharedPreferencesUtil private constructor() {
    private var hiddenPref: SharedPreferences? = null
    private var shownPref: SharedPreferences? = null
    private var favPref: SharedPreferences? = null
    private var genPref: SharedPreferences? = null

    fun isFavorite(component: String?): Boolean {
        return favPref?.getBoolean(component, false) ?: false
    }

    fun favorite(component: String?) {
        component?.let {
            favPref?.edit()?.putBoolean(it, true)?.apply()
        }
    }

    fun unfavorite(component: String?) {
        component?.let {
            //favPref?.edit()?.putBoolean(it, false)?.apply()
            favPref?.edit()?.remove(it)?.apply()
        }
    }

    fun hiddenApps(): Set<String> {
        return hiddenPref?.all?.keys ?: emptySet()
    }

    fun isHidden(component: String?): Boolean {
        return hiddenPref?.getBoolean(component, false) ?: false
    }

    fun hide(component: String?) {
        component?.let {
            hiddenPref?.edit()?.putBoolean(it, true)?.apply()
        }
    }

    fun unhide(component: String?) {
        component?.let {
            //hiddenPref?.edit()?.putBoolean(it, false)?.apply()
            hiddenPref?.edit()?.remove(it)?.apply()
        }
    }

    fun isExplicitlyShown(packageName: String?): Boolean = shownPref?.getBoolean(packageName, false) ?: false

    fun setAppVisible(packageName: String, visible: Boolean) {
        if (visible) {
            unhide(packageName)
            shownPref?.edit()?.putBoolean(packageName, true)?.apply()
        } else {
            shownPref?.edit()?.remove(packageName)?.apply()
            hide(packageName)
        }
    }

    fun resetAppVisibility() {
        hiddenPref?.edit()?.clear()?.apply()
        shownPref?.edit()?.clear()?.apply()
        genPref?.edit()?.remove("show_all_apps")?.apply()
    }

    fun areFavoritesEnabled(): Boolean {
        return genPref?.getBoolean("enable_favorites_row", false) ?: false
    }

    // todo unregister too
    fun addFavoritesListener(listener: OnSharedPreferenceChangeListener?) {
        favPref?.registerOnSharedPreferenceChangeListener(listener)
    }

    fun addHiddenListener(listener: OnSharedPreferenceChangeListener?) {
        hiddenPref?.registerOnSharedPreferenceChangeListener(listener)
        shownPref?.registerOnSharedPreferenceChangeListener(listener)
    }

    companion object {
        private var instance: SharedPreferencesUtil? = null

        @JvmStatic
        fun instance(context: Context): SharedPreferencesUtil? {
            if (instance == null) instance = SharedPreferencesUtil()
            instance?.shownPref = context.getSharedPreferences("shown-apps", Context.MODE_PRIVATE)
            instance?.hiddenPref = context.getSharedPreferences("hidden-apps", Context.MODE_PRIVATE)
            instance?.favPref = context.getSharedPreferences("favorite-apps", Context.MODE_PRIVATE)
            instance?.genPref = context.getSharedPreferences(
                context.packageName + "_preferences",
                Context.MODE_PRIVATE
            )
            return instance
        }
    }
}