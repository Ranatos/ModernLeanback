package com.amazon.tv.firetv.tvrecommendations

import android.app.*
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.graphics.Color
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.util.Log
import androidx.core.app.NotificationCompat
import com.amazon.tv.leanbacklauncher.BuildConfig
import com.amazon.tv.leanbacklauncher.MainActivity
import com.amazon.tv.leanbacklauncher.R
import com.amazon.tv.leanbacklauncher.recommendations.NotificationsServiceV4
import com.amazon.tv.leanbacklauncher.util.Util

class NotificationListenerMonitor : Service() {
    private var mReconnectAttempts = 0
    private val reconnectHandler = Handler(Looper.getMainLooper())
    private var monitoring = false
    private val reconnect = object : Runnable {
        override fun run() {
            if (NotificationsServiceV4.isListenerConnected ||
                mReconnectAttempts >= MAXIMUM_RECONNECT_ATTEMPTS
            ) {
                stopSelf()
                return
            }
            ensureNotificationPermissions(applicationContext)
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && mReconnectAttempts % 2 == 0) {
                    NotificationListenerService.requestRebind(
                        ComponentName(this@NotificationListenerMonitor, NotificationsServiceV4::class.java)
                    )
                } else {
                    toggleNotificationListenerService()
                }
            } catch (error: SecurityException) {
                Log.w(TAG, "Unable to reconnect notification listener", error)
            }
            mReconnectAttempts++
            reconnectHandler.postDelayed(this, 5_000)
        }
    }

    companion object {
        private val TAG =
            if (BuildConfig.DEBUG) "[*]NotificationsMonitor" else "NotificationsMonitor"
        private const val MAXIMUM_RECONNECT_ATTEMPTS = 12
    }

    override fun onCreate() {
        super.onCreate()
        Log.d(TAG, "Notification listener monitor created.")
    }

    override fun onDestroy() {
        reconnectHandler.removeCallbacks(reconnect)
        monitoring = false
        stopForeground(true)
        super.onDestroy()
    }

    private fun toggleNotificationListenerService() {
        Log.d(TAG, "Toggling notification listener...")
        val thisComponent = ComponentName(this, NotificationsServiceV4::class.java)
        val pm = packageManager
        pm.setComponentEnabledSetting(
            thisComponent,
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            PackageManager.DONT_KILL_APP
        )
        pm.setComponentEnabledSetting(
            thisComponent,
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
            PackageManager.DONT_KILL_APP
        )
    }

    private fun ensureNotificationPermissions(context: Context) {
        Log.d(TAG, "Checking permissions...")
        val permission = "android.permission.WRITE_SECURE_SETTINGS"
        if (context.packageManager.checkPermission(
                permission,
                context.packageName
            ) != PackageManager.PERMISSION_DENIED
        ) {
            Log.d(TAG, "$permission GRANTED")
            val current = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
            val listeners = current.orEmpty().split(':')
                .mapNotNull { ComponentName.unflattenFromString(it.trim()) }
                .toMutableSet()
            listeners.add(ComponentName(context, NotificationsServiceV4::class.java))
            val normalized = listeners.joinToString(":") { it.flattenToString() }
            if (current != normalized) {
                Settings.Secure.putString(context.contentResolver, "enabled_notification_listeners", normalized)
            }
        } else {
            Log.d(TAG, "$permission DENIED")
        }
    }

    override fun onBind(intent: Intent?): IBinder? {
        return null
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (NotificationsServiceV4.isListenerConnected) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        if (!monitoring) {
            monitoring = true
            mReconnectAttempts = 0
            reconnectHandler.post(reconnect)
        }
        val channelId = NotificationsServiceV4::class.qualifiedName.toString()
        val channelName = getString(R.string.app_name)
        val notificationId = 1111
        val requestCode = 0

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val notificationChannel: NotificationChannel?
            notificationChannel = NotificationChannel(
                channelId,
                channelName, NotificationManager.IMPORTANCE_HIGH
            ).also {
                it.enableLights(true)
                it.lightColor = Color.RED
                it.setShowBadge(true)
                it.lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(notificationChannel)
        }
        val builder = NotificationCompat.Builder(this, channelId)
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle(channelName)
            .setContentText(resources.getString(R.string.notification_text))
        if (Util.isAmazonDev(this))
            builder.setLargeIcon(
                BitmapFactory.decodeResource(
                    applicationContext.resources,
                    R.drawable.ic_notification
                )
            )
        val notificationIntent = Intent(this, MainActivity::class.java)
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        val contentIntent = PendingIntent.getActivity(
            this,
            requestCode,
            notificationIntent,
            flags
        )
        builder.setContentIntent(contentIntent)
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(notificationId, builder.build())
        startForeground(notificationId, builder.build())
        return START_NOT_STICKY
    }
}