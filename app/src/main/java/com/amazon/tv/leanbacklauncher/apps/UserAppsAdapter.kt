package com.amazon.tv.leanbacklauncher.apps

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.amazon.tv.leanbacklauncher.HomeAppearance
import com.amazon.tv.leanbacklauncher.MainActivity
import com.amazon.tv.leanbacklauncher.R
import java.text.Collator

internal class UserAppsAdapter(private val context: Context) :
    RecyclerView.Adapter<AppsAdapter.AppBannerViewHolder>() {
    private var apps: List<LaunchPoint> = emptyList()
    val circular = HomeAppearance.appShape(context) == HomeAppearance.AppShape.CIRCLE

    fun loadApps(): List<LaunchPoint> {
        val packages = context.packageManager
        val activities = listOf(Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER)
            .flatMap { category ->
                packages.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(category), 0)
            }
            .filter {
                val app = it.activityInfo.applicationInfo
                app.enabled && it.activityInfo.enabled && app.packageName != context.packageName &&
                    app.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0
            }
            .distinctBy { it.activityInfo.packageName }
        val collator = Collator.getInstance()
        return activities.map { info ->
            LaunchPoint(context, packages, info).apply {
                iconDrawable = info.loadIcon(packages)
                loadRoundIcon(packages)
            }
        }.sortedWith { left, right -> collator.compare(left.title.orEmpty(), right.title.orEmpty()) }
    }

    fun submit(apps: List<LaunchPoint>) {
        this.apps = apps
        notifyDataSetChanged()
    }

    override fun getItemCount(): Int = apps.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): AppsAdapter.AppBannerViewHolder {
        val layout = if (circular) R.layout.home_app_tile else R.layout.app_banner
        return AppsAdapter.AppBannerViewHolder(
            LayoutInflater.from(context).inflate(layout, parent, false), null
        ).apply {
            itemView.setOnLongClickListener {
                val packageName = this.packageName ?: return@setOnLongClickListener false
                (context as MainActivity).showAppContextMenu(packageName)
                true
            }
        }
    }

    override fun onBindViewHolder(holder: AppsAdapter.AppBannerViewHolder, position: Int) {
        holder.clearBannerState()
        holder.itemView.isActivated = true
        holder.init(apps[position])
    }
}
