package com.amazon.tv.leanbacklauncher.settings

import android.content.Intent
import android.os.Bundle
import androidx.core.content.res.ResourcesCompat
import androidx.leanback.app.GuidedStepSupportFragment
import androidx.leanback.widget.GuidanceStylist.Guidance
import androidx.leanback.widget.GuidedAction
import androidx.lifecycle.lifecycleScope
import com.amazon.tv.leanbacklauncher.R
import com.amazon.tv.leanbacklauncher.UpdateActivity
import com.amazon.tv.leanbacklauncher.util.Updater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Both settings interfaces use the same repository, version rules and APK installer. */
class LegacyUpdatePreferenceFragment : GuidedStepSupportFragment() {
    override fun onCreateGuidance(savedInstanceState: Bundle?): Guidance = Guidance(
        getString(R.string.update), getString(R.string.update_desc), null,
        ResourcesCompat.getDrawable(resources, R.drawable.ic_settings_home, null)
    )

    override fun onCreateActions(actions: MutableList<GuidedAction>, savedInstanceState: Bundle?) {
        super.onCreateActions(actions, savedInstanceState)
        actions.add(GuidedAction.Builder(requireContext()).id(1).title(R.string.update_in_progress).infoOnly(true).build())
        lifecycleScope.launch {
            val available = withContext(Dispatchers.IO) { Updater.check() }
            if (!isAdded) return@launch
            val context = requireContext()
            val updated = mutableListOf(GuidedAction.Builder(context).id(1)
                .title(if (available) "${getString(R.string.app_name)} ${Updater.getVersion()}" else getString(R.string.app_name))
                .description(if (available) R.string.update_new_version else R.string.update_no_updates)
                .infoOnly(true).build())
            if (available) {
                updated.add(GuidedAction.Builder(context).id(2).title(R.string.update_changes)
                    .description(Updater.getOverview()).multilineDescription(true).focusable(false).infoOnly(true).build())
                updated.add(GuidedAction.Builder(context).id(3).title(R.string.update_install).build())
            }
            this@LegacyUpdatePreferenceFragment.actions = updated
        }
    }

    override fun onGuidedActionClicked(action: GuidedAction) {
        super.onGuidedActionClicked(action)
        if (action.id == 3L) startActivity(Intent(requireContext(), UpdateActivity::class.java))
    }
}
