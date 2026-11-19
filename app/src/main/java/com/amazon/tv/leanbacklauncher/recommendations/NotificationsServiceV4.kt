package com.amazon.tv.leanbacklauncher.recommendations

import android.os.Build
import android.service.notification.StatusBarNotification
import android.util.Log
import com.amazon.tv.leanbacklauncher.BuildConfig
import com.amazon.tv.leanbacklauncher.integrations.LauncherRecommendations
import com.amazon.tv.tvrecommendations.service.BaseNotificationsService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class NotificationsServiceV4 :
    BaseNotificationsService(false, GservicesRankerParameters.Factory()) {
    private val mDelegate: NotificationServiceDelegate? = null
    private val TAG by lazy { if (BuildConfig.DEBUG) ("[*]" + javaClass.simpleName).take(21) else javaClass.simpleName }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val launcherRecommendations by lazy { LauncherRecommendations(this) }
    private var playbackUpdates: Job? = null

    companion object {
        @Volatile
        var isListenerConnected = false
            private set
    }

    interface NotificationServiceDelegate {
        fun onFetchExistingNotifications(statusBarNotificationArr: Array<StatusBarNotification>?)
        fun onNotificationPosted(statusBarNotification: StatusBarNotification?)
        fun onNotificationRemoved(statusBarNotification: StatusBarNotification?)
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        isListenerConnected = true
        if (BuildConfig.DEBUG) Log.d(TAG, "onListenerConnected()")
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            playbackUpdates?.cancel()
            playbackUpdates = scope.launch {
                while (isActive) {
                    try {
                        launcherRecommendations.refreshNowPlaying()
                    } catch (cancelled: kotlinx.coroutines.CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        Log.w("PlaybackCards", "Playback refresh failed: ${error.javaClass.simpleName}")
                    }
                    delay(4_000)
                }
            }
        }
    }

    override fun onListenerDisconnected() {
        isListenerConnected = false
        playbackUpdates?.cancel()
        launcherRecommendations.clearNowPlaying()
        super.onListenerDisconnected()
    }

    override fun onDestroy() {
        isListenerConnected = false
        scope.cancel()
        launcherRecommendations.clearNowPlaying()
        super.onDestroy()
    }

    override fun onFetchExistingNotifications(notifications: Array<StatusBarNotification>) {
        if (isEnabled) {
            super.onFetchExistingNotifications(notifications)
            mDelegate?.onFetchExistingNotifications(notifications)
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (isEnabled) {
            super.onNotificationPosted(sbn)
            mDelegate?.onNotificationPosted(sbn)
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        if (isEnabled) {
            super.onNotificationRemoved(sbn)
            mDelegate?.onNotificationRemoved(sbn)
        }
    }

    private val isEnabled: Boolean
        get() = true
}
