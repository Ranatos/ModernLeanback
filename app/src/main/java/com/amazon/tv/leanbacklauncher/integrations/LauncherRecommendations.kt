package com.amazon.tv.leanbacklauncher.integrations

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.media.MediaMetadata
import android.media.session.MediaSessionManager
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import androidx.preference.PreferenceManager
import com.amazon.tv.firetv.leanbacklauncher.apps.RowPreferences
import com.amazon.tv.leanbacklauncher.R
import com.amazon.tv.leanbacklauncher.recommendations.NotificationsServiceV4
import com.bumptech.glide.Glide
import java.util.Locale

@Suppress("DEPRECATION")
internal class LauncherRecommendations(context: Context) {
    private val app = context.applicationContext
    private val notifications = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    private data class PlaybackCard(val token: MediaSession.Token, val title: String, val state: Int, val progress: Int)
    private var lastPlayback: PlaybackCard? = null

    companion object {
        const val EXTRA_SOURCE_PACKAGE = "com.amazon.tv.leanbacklauncher.extra.SOURCE_PACKAGE"
        private const val JELLYFIN_TAG = "jellyfin.resume"
        private const val NOW_TAG = "launcher.now_playing"
        private const val NOW_PREF = "recommendation_now_playing"

        fun showNowPlaying(context: Context) =
            PreferenceManager.getDefaultSharedPreferences(context).getBoolean(NOW_PREF, true)

        fun setShowNowPlaying(context: Context, show: Boolean) {
            PreferenceManager.getDefaultSharedPreferences(context).edit().putBoolean(NOW_PREF, show).apply()
            if (!show) (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(NOW_TAG, 0)
        }

        fun clearJellyfin(context: Context) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            repeat(Jellyfin.LIMIT) { manager.cancel(JELLYFIN_TAG, it) }
        }
    }

    private fun runnable() = Build.VERSION.SDK_INT < Build.VERSION_CODES.O &&
        RowPreferences.areRecommendationsEnabled(app)

    // Called on the IO dispatcher so the server and artwork cannot block Home.
    fun refreshJellyfin() {
        val session = Jellyfin.session(app)
        val launch = tvIntent(Jellyfin.PACKAGE)
        if (!runnable() || session?.enabled != true || launch == null) {
            clearJellyfin(app)
            return
        }
        val titles = try {
            Jellyfin.resume(app, session)
        } catch (error: HttpStatus) {
            if (error.status == 401 || error.status == 403) clearJellyfin(app)
            return
        } catch (_: Exception) {
            return
        }
        if (Jellyfin.session(app) != session || !runnable()) return
        for (index in 0 until Jellyfin.LIMIT) {
            val title = titles.getOrNull(index)
            if (title == null) {
                notifications.cancel(JELLYFIN_TAG, index)
                continue
            }
            val intent = Intent(launch).putExtra("ItemId", title.id)
            val action = PendingIntent.getActivity(app, 7000 + index, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val art = artwork(title.image) ?: fallbackArtwork(Jellyfin.PACKAGE)
            // The account or the switch may have changed during this request.
            if (Jellyfin.session(app) != session || !runnable()) return
            publish(JELLYFIN_TAG, index, title.name,
                listOfNotNull(app.getString(R.string.jellyfin_resume_cards), title.episode).joinToString(" · "),
                art, action, title.percent, Jellyfin.PACKAGE, title.lastPlayedAt)
        }
    }

    fun refreshNowPlaying() {
        if (!runnable() || !showNowPlaying(app)) {
            clearNowPlaying()
            return
        }
        val service = ComponentName(app, NotificationsServiceV4::class.java)
        val sessions = try {
            (app.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager).getActiveSessions(service)
        } catch (_: SecurityException) {
            emptyList()
        }
        val session = sessions
            .filter { it.playbackState?.state in listOf(PlaybackState.STATE_PLAYING, PlaybackState.STATE_PAUSED) &&
                !it.metadata?.displayTitle().isNullOrBlank() }
            .minByOrNull { if (it.playbackState?.state == PlaybackState.STATE_PLAYING) 0 else 1 }
        val metadata = session?.metadata
        val state = session?.playbackState
        if (session == null || metadata == null || state == null) {
            clearNowPlaying()
            return
        }
        val launch = session.sessionActivity ?: tvIntent(session.packageName)?.let {
            PendingIntent.getActivity(app, 7100, it, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }
        if (launch == null) {
            clearNowPlaying()
            return
        }
        val title = metadata.displayTitle() ?: return clearNowPlaying()
        val duration = metadata.getLong(MediaMetadata.METADATA_KEY_DURATION)
        val delta = if (state.state == PlaybackState.STATE_PLAYING && state.lastPositionUpdateTime > 0)
            (SystemClock.elapsedRealtime() - state.lastPositionUpdateTime).coerceAtLeast(0) * state.playbackSpeed else 0f
        val percent = if (duration > 0 && state.position >= 0)
            ((state.position + delta).toDouble() / duration * 100).toInt().coerceIn(0, 100) else 0
        val key = PlaybackCard(session.sessionToken, title, state.state, percent)
        if (key == lastPlayback) return
        val label = applicationLabel(session.packageName)
        val stateLabel = if (state.state == PlaybackState.STATE_PAUSED) R.string.rec_paused else R.string.rec_now_playing
        val bitmap = metadata.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
            ?: metadata.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: metadata.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
        val now = System.currentTimeMillis()
        val elapsed = SystemClock.elapsedRealtime()
        val eventTime = if (state.lastPositionUpdateTime in 1..elapsed)
            now - (elapsed - state.lastPositionUpdateTime) else now
        publish(NOW_TAG, 0, title, "${app.getString(stateLabel)} · $label",
            bitmap?.bounded() ?: fallbackArtwork(session.packageName), launch, percent,
            session.packageName, eventTime)
        lastPlayback = key
    }

    fun clearNowPlaying() {
        notifications.cancel(NOW_TAG, 0)
        lastPlayback = null
    }

    private fun publish(
        tag: String, id: Int, title: String, subtitle: String, image: Bitmap,
        action: PendingIntent, percent: Int, sourcePackage: String, eventTime: Long,
    ) {
        val card = Notification.Builder(app)
            .setCategory(Notification.CATEGORY_RECOMMENDATION)
            .setSmallIcon(R.drawable.ic_launcher)
            .setLargeIcon(image)
            .setContentTitle(title)
            .setContentText(subtitle)
            .setContentInfo(applicationLabel(sourcePackage))
            .setContentIntent(action)
            .setWhen(eventTime)
            .addExtras(Bundle().apply { putString(EXTRA_SOURCE_PACKAGE, sourcePackage) })
            .setPriority(Notification.PRIORITY_HIGH)
            .setGroup("$tag.$id")
            .setSortKey(String.format(Locale.ROOT, "%02d", id))
            .setOnlyAlertOnce(true)
            .setLocalOnly(true)
        if (percent in 1..100) card.setProgress(100, percent, false)
        notifications.notify(tag, id, card.build())
    }

    private fun applicationLabel(packageName: String): CharSequence = try {
        val manager = app.packageManager
        manager.getApplicationLabel(manager.getApplicationInfo(packageName, 0))
    } catch (_: PackageManager.NameNotFoundException) {
        packageName
    }

    private fun tvIntent(packageName: String): Intent? =
        app.packageManager.getLeanbackLaunchIntentForPackage(packageName)
            ?: app.packageManager.getLaunchIntentForPackage(packageName)

    private fun MediaMetadata.displayTitle(): String? =
        getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)?.takeIf(String::isNotBlank)
            ?: getString(MediaMetadata.METADATA_KEY_TITLE)?.takeIf(String::isNotBlank)

    private fun artwork(url: String): Bitmap? {
        val request = Glide.with(app).asBitmap().load(url).centerCrop().submit(320, 180)
        return try {
            // Glide may recycle its bitmap after clear, so the notification owns a copy.
            request.get(6, java.util.concurrent.TimeUnit.SECONDS).copy(Bitmap.Config.ARGB_8888, false)
        } catch (_: Exception) {
            null
        } finally {
            Glide.with(app).clear(request)
        }
    }

    private fun Bitmap.bounded(): Bitmap {
        val scale = minOf(1f, 320f / width, 180f / height)
        return if (scale == 1f) this else Bitmap.createScaledBitmap(this,
            (width * scale).toInt().coerceAtLeast(1), (height * scale).toInt().coerceAtLeast(1), true)
    }

    private fun fallbackArtwork(packageName: String): Bitmap {
        val bitmap = Bitmap.createBitmap(320, 180, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.rgb(29, 36, 52))
        val icon: Drawable = try { app.packageManager.getApplicationIcon(packageName) }
            catch (_: Exception) { app.getDrawable(R.drawable.ic_launcher) ?: return bitmap }
        icon.setBounds(124, 54, 196, 126)
        icon.draw(canvas)
        return bitmap
    }
}
