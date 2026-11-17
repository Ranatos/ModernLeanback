package com.amazon.tv.leanbacklauncher.integrations

import android.os.Bundle
import android.text.InputType
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.amazon.tv.leanbacklauncher.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class JellyfinSettingsActivity : AppCompatActivity() {
    private var task: Job? = null
    private lateinit var address: EditText
    private lateinit var status: TextView
    private lateinit var connect: Button
    private lateinit var disconnect: Button
    private lateinit var enabled: Switch

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val padding = (32 * resources.displayMetrics.density).toInt()
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(padding, padding, padding, padding)
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
        panel.addView(TextView(this).apply {
            setText(R.string.jellyfin_resume_cards)
            textSize = 26f
        })
        address = EditText(this).apply {
            id = android.R.id.edit
            setSingleLine()
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            setHint(R.string.jellyfin_server)
        }
        status = TextView(this)
        connect = Button(this).apply {
            setText(R.string.jellyfin_connect)
            setOnClickListener { pair() }
        }
        enabled = Switch(this).apply { setText(R.string.jellyfin_show_cards) }
        disconnect = Button(this).apply {
            setText(R.string.jellyfin_disconnect)
            setOnClickListener { disconnect() }
        }
        panel.addView(address)
        panel.addView(connect)
        panel.addView(status)
        panel.addView(enabled)
        panel.addView(disconnect)
        setContentView(panel)
        render()
        connect.requestFocus()
    }

    private fun render() {
        val session = Jellyfin.session(this)
        enabled.setOnCheckedChangeListener(null)
        enabled.isEnabled = session != null
        enabled.isChecked = session?.enabled == true
        disconnect.isEnabled = session != null
        status.text = if (session == null) getString(R.string.jellyfin_disconnected)
            else getString(R.string.jellyfin_connected, session.user)
        if (session != null) address.setText(session.server)
        enabled.setOnCheckedChangeListener { _, value ->
            val active = Jellyfin.session(this) ?: return@setOnCheckedChangeListener
            Jellyfin.save(this, active.copy(enabled = value))
            if (!value) LauncherRecommendations.clearJellyfin(this)
        }
    }

    private fun pair() {
        val server = Jellyfin.serverAddress(address.text.toString())
        if (server == null) {
            address.error = getString(R.string.jellyfin_invalid_server)
            address.requestFocus()
            return
        }
        task?.cancel()
        task = lifecycleScope.launch {
            connect.isEnabled = false
            disconnect.isEnabled = false
            enabled.isEnabled = false
            status.setText(R.string.jellyfin_connecting)
            var codeDialog: AlertDialog? = null
            var problem: Int? = null
            try {
                val pairing = withContext(Dispatchers.IO) { Jellyfin.initiate(applicationContext, server) }
                codeDialog = AlertDialog.Builder(this@JellyfinSettingsActivity)
                    .setTitle(R.string.jellyfin_connect)
                    .setMessage(getString(R.string.jellyfin_code, pairing.code))
                    .setNegativeButton(android.R.string.cancel) { _, _ -> task?.cancel() }
                    .setOnCancelListener { task?.cancel() }
                    .show()
                for (attempt in 0 until 36) {
                    delay(5_000)
                    val session = withContext(Dispatchers.IO) {
                        Jellyfin.finishPairing(applicationContext, server, pairing)
                    } ?: continue
                    LauncherRecommendations.clearJellyfin(this@JellyfinSettingsActivity)
                    Jellyfin.save(this@JellyfinSettingsActivity, session)
                    return@launch
                }
                problem = R.string.jellyfin_code_expired
            } catch (canceled: CancellationException) {
                throw canceled
            } catch (error: HttpStatus) {
                problem = if (codeDialog == null && error.status in listOf(401, 403))
                    R.string.jellyfin_connect_disabled else R.string.jellyfin_connection_failed
            } catch (_: Exception) {
                problem = R.string.jellyfin_connection_failed
            } finally {
                codeDialog?.dismiss()
                if (!isFinishing && !isDestroyed) {
                    connect.isEnabled = true
                    render()
                    problem?.let { status.setText(it) }
                }
            }
        }
    }

    private fun disconnect() {
        task?.cancel()
        val session = Jellyfin.session(this)
        Jellyfin.forget(this)
        LauncherRecommendations.clearJellyfin(this)
        render()
        if (session != null) lifecycleScope.launch(Dispatchers.IO) {
            runCatching { Jellyfin.logout(applicationContext, session) }
        }
    }
}
