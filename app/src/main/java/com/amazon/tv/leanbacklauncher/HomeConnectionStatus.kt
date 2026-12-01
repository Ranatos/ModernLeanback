package com.amazon.tv.leanbacklauncher

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.wifi.WifiManager
import android.provider.Settings
import android.view.View
import android.widget.ImageButton

@Suppress("DEPRECATION")
internal class HomeConnectionStatus(private val activity: MainActivity) {
    private val wifi = activity.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    private val connectivity = activity.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    private val bluetooth = (activity.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter
    private var wifiButton: ImageButton? = null
    private var bluetoothButton: ImageButton? = null
    private var registered = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            update()
        }
    }

    fun bind(status: View) {
        wifiButton = status.findViewById(R.id.home_network_button)
        bluetoothButton = status.findViewById<ImageButton>(R.id.home_bluetooth_button).apply {
            val intent = Intent("android.settings.CONTROLLERS_SETTINGS")
                .setPackage("com.amazon.tv.settings.v2")
                .takeIf { it.resolveActivity(activity.packageManager) != null }
                ?: Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
                    .takeIf { it.resolveActivity(activity.packageManager) != null }
            visibility = if (HomeAppearance.showBluetooth(activity) && bluetooth != null && intent != null)
                View.VISIBLE else View.GONE
            setOnClickListener { intent?.let(activity::startActivity) }
        }
        update()
    }

    fun start() {
        if (!registered) {
            val filter = IntentFilter().apply {
                addAction(WifiManager.RSSI_CHANGED_ACTION)
                addAction(WifiManager.NETWORK_STATE_CHANGED_ACTION)
                addAction(WifiManager.WIFI_STATE_CHANGED_ACTION)
                addAction(ConnectivityManager.CONNECTIVITY_ACTION)
                addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            }
            activity.registerReceiver(receiver, filter)
            registered = true
        }
        update()
    }

    fun stop() {
        if (registered) {
            activity.unregisterReceiver(receiver)
            registered = false
        }
    }

    private fun update() {
        wifiButton?.takeIf { it.visibility == View.VISIBLE }?.apply {
            val wifiEnabled = try { wifi?.isWifiEnabled == true } catch (_: SecurityException) { false }
            val info = try { wifi?.connectionInfo } catch (_: SecurityException) { null }
            val connected = wifiEnabled && try {
                connectivity?.getNetworkInfo(ConnectivityManager.TYPE_WIFI)?.isConnected == true
            } catch (_: SecurityException) { false }
            if (connected && info != null) {
                val level = WifiManager.calculateSignalLevel(info.rssi, WIFI_ICONS.size)
                setImageResource(WIFI_ICONS[level])
                contentDescription = activity.getString(R.string.home_wifi_signal, level, WIFI_ICONS.lastIndex)
            } else {
                setImageResource(R.drawable.home_material_wifi_off)
                contentDescription = activity.getString(
                    if (wifiEnabled) R.string.home_wifi_disconnected else R.string.home_wifi_disabled
                )
            }
        }
        bluetoothButton?.takeIf { it.visibility == View.VISIBLE }?.apply {
            val enabled = try {
                bluetooth?.isEnabled
            } catch (_: SecurityException) {
                null
            }
            setImageResource(if (enabled == false) R.drawable.home_material_bluetooth_disabled
                else R.drawable.home_material_bluetooth)
            contentDescription = activity.getString(when (enabled) {
                true -> R.string.home_bluetooth_enabled
                false -> R.string.home_bluetooth_disabled
                null -> R.string.home_bluetooth_settings
            })
        }
    }

    companion object {
        private val WIFI_ICONS = intArrayOf(
            R.drawable.home_material_signal_wifi_0_bar,
            R.drawable.home_material_network_wifi_1_bar,
            R.drawable.home_material_network_wifi_2_bar,
            R.drawable.home_material_network_wifi_3_bar,
            R.drawable.home_material_signal_wifi_4_bar,
        )
    }
}
