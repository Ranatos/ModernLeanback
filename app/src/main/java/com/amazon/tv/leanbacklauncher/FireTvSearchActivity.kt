package com.amazon.tv.leanbacklauncher

import android.content.ActivityNotFoundException
import android.os.Bundle
import android.text.InputType
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.widget.doAfterTextChanged
import com.amazon.tv.leanbacklauncher.apps.AppsManager
import com.amazon.tv.leanbacklauncher.apps.LaunchPoint
import java.text.Collator

class FireTvSearchActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setTitle(R.string.fire_tv_search_apps)
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE or
            WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)

        val apps = AppsManager.getInstance(this)?.allLaunchPoints.orEmpty()
            .filter { !it.title.isNullOrBlank() && it.packageName != packageName && it.launchIntent != null }
            .distinctBy { it.componentName }
            .sortedWith(compareBy(Collator.getInstance()) { it.title.orEmpty() })
        var matches: List<LaunchPoint> = emptyList()
        val results = ArrayAdapter<String>(this, android.R.layout.simple_list_item_1)
        val list = ListView(this).apply {
            adapter = results
            setOnItemClickListener { _, _, position, _ -> openApp(matches[position]) }
        }
        val empty = TextView(this)
        val query = EditText(this).apply {
            id = android.R.id.edit
            setSingleLine()
            setHint(R.string.fire_tv_search_apps)
            inputType = InputType.TYPE_CLASS_TEXT
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            doAfterTextChanged { input ->
                val text = input.toString().trim()
                matches = if (text.isEmpty()) emptyList() else apps.filter {
                    it.title.orEmpty().contains(text, ignoreCase = true)
                }
                results.clear()
                results.addAll(matches.map { it.title.orEmpty() })
                empty.setText(if (text.isEmpty()) R.string.fire_tv_search_apps else R.string.fire_tv_search_no_apps)
            }
            setOnEditorActionListener { _, action, _ ->
                if (action != EditorInfo.IME_ACTION_SEARCH || matches.isEmpty()) {
                    false
                } else {
                    if (matches.size == 1) openApp(matches.first()) else list.requestFocus()
                    true
                }
            }
        }
        val padding = (32 * resources.displayMetrics.density).toInt()
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(padding, padding, padding, padding)
            addView(query)
            addView(empty)
            addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        }
        setContentView(panel)
        empty.setText(R.string.fire_tv_search_apps)
        list.emptyView = empty
        query.requestFocus()
    }

    private fun openApp(app: LaunchPoint) {
        val intent = app.launchIntent ?: return
        try {
            startActivity(intent)
            finish()
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, R.string.failed_launch, Toast.LENGTH_SHORT).show()
        } catch (_: SecurityException) {
            Toast.makeText(this, R.string.failed_launch, Toast.LENGTH_SHORT).show()
        }
    }
}
