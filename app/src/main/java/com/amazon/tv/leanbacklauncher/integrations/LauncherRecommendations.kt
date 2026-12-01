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
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.media.MediaMetadata
import android.media.session.MediaSessionManager
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import androidx.preference.PreferenceManager
import com.amazon.tv.firetv.leanbacklauncher.apps.RowPreferences
import com.amazon.tv.leanbacklauncher.R
import com.amazon.tv.leanbacklauncher.recommendations.NotificationsServiceV4
import com.bumptech.glide.Glide
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

@Suppress("DEPRECATION")
internal class LauncherRecommendations(context: Context) {
    private val app = context.applicationContext
    private val notifications = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    private data class PlaybackArtwork(
        val token: MediaSession.Token, val title: String, val uri: String?, val hasBitmap: Boolean,
        val subtitle: String?, val bitmapHash: Int?,
    )
    private data class PlaybackCard(val artwork: PlaybackArtwork, val state: Int, val progress: Int)
    private var lastPlayback: PlaybackCard? = null
    private var lastPlaybackSession: android.media.session.MediaController? = null
    private var lastPlaybackImage: Bitmap? = null
    private var lastPlaybackSeenAt = 0L

    companion object {
        const val EXTRA_SOURCE_PACKAGE = "com.amazon.tv.leanbacklauncher.extra.SOURCE_PACKAGE"
        private const val JELLYFIN_TAG = "jellyfin.resume"
        private const val LATEST_TAG = "jellyfin.latest"
        private const val MOVIES_TAG = "jellyfin.movies"
        private const val NOW_TAG = "launcher.now_playing"
        const val NOW_GROUP = "$NOW_TAG.0"
        private const val NOW_PREF = "recommendation_now_playing"
        private const val PLAYBACK_GRACE_MS = 15_000L

        fun showNowPlaying(context: Context) =
            PreferenceManager.getDefaultSharedPreferences(context).getBoolean(NOW_PREF, true)

        fun setShowNowPlaying(context: Context, show: Boolean) {
            PreferenceManager.getDefaultSharedPreferences(context).edit().putBoolean(NOW_PREF, show).apply()
            if (!show) (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(NOW_TAG, 0)
        }

        fun clearJellyfin(context: Context) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            for (tag in listOf(JELLYFIN_TAG, LATEST_TAG, MOVIES_TAG)) repeat(Jellyfin.LIMIT) { manager.cancel(tag, it) }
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
            Log.w("JellyfinCards", "Resume request failed: HTTP ${error.status}")
            if (error.status == 401 || error.status == 403) clearJellyfin(app)
            return
        } catch (error: Exception) {
            Log.w("JellyfinCards", "Resume request failed: ${error.javaClass.simpleName}")
            return
        }
        Log.i("JellyfinCards", "Resume snapshot: items=${titles.size}")
        if (Jellyfin.session(app) != session || !runnable()) return
        publishJellyfin(session, launch, JELLYFIN_TAG, titles, 7000)
        val preferences = PreferenceManager.getDefaultSharedPreferences(app)
        val seen = titles.map { it.id }.toMutableSet()
        for ((tag, key, requestBase) in listOf(Triple(LATEST_TAG, Jellyfin.LATEST_PREF, 7200), Triple(MOVIES_TAG, Jellyfin.MOVIES_PREF, 7300))) {
            if (!preferences.getBoolean(key, true)) {
                repeat(Jellyfin.LIMIT) { notifications.cancel(tag, it) }
                continue
            }
            try {
                val suggestions = Jellyfin.suggestions(app, session, tag == LATEST_TAG)
                    .filterNot { it.id in seen }
                publishJellyfin(session, launch, tag, suggestions, requestBase)
                seen.addAll(suggestions.map { it.id })
            } catch (_: Exception) {
                // A missing/temporarily unavailable suggestion endpoint must not clear resume cards.
            }
        }
    }

    private fun publishJellyfin(session: Jellyfin.Session, launch: Intent, tag: String, titles: List<Jellyfin.Title>, requestBase: Int) {
        for (index in 0 until Jellyfin.LIMIT) {
            val title = titles.getOrNull(index)
            if (title == null) {
                notifications.cancel(tag, index)
                continue
            }
            val intent = Jellyfin.itemIntent(launch, title.id) ?: continue
            val action = PendingIntent.getActivity(app, requestBase + index, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val cover = title.images.firstNotNullOfOrNull { image ->
                artwork("$image?maxWidth=${Jellyfin.ARTWORK_WIDTH}")?.let { image to it }
            }
            val art = cover?.second ?: fallbackArtwork(Jellyfin.PACKAGE)
            val backgroundUri = title.backgroundImages.firstOrNull { image ->
                // Check the background before publishing so missing server artwork falls back to the cover.
                artwork(image)?.let { bitmap ->
                    bitmap.recycle()
                    true
                } == true
            } ?: cover?.first?.let { "$it?maxWidth=${Jellyfin.BACKGROUND_WIDTH}" }
            // The account or the switch may have changed during this request.
            if (Jellyfin.session(app) != session || !runnable()) return
            publish(tag, index, title.name,
                title.episode.orEmpty(),
                art, action, title.percent, Jellyfin.PACKAGE, title.lastPlayedAt, backgroundUri)
        }
    }

    suspend fun refreshNowPlaying() {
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
        fun usable(controller: android.media.session.MediaController): Boolean {
            val state = controller.playbackState ?: return false
            if (controller.metadata?.displayTitle().isNullOrBlank()) return false
            if (state.state == PlaybackState.STATE_PLAYING || state.state == PlaybackState.STATE_PAUSED) return true
            // Fire TV apps can clear their active session on Home without an explicit stop.
            return state.state == PlaybackState.STATE_NONE &&
                state.actions and (PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PLAY_PAUSE) != 0L &&
                (controller.metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0) > 0
        }
        val candidates = (sessions + listOfNotNull(lastPlaybackSession)).distinctBy { it.sessionToken }
        val session = candidates.filter(::usable).minByOrNull {
            when (it.playbackState?.state) {
                PlaybackState.STATE_PLAYING -> 0
                PlaybackState.STATE_PAUSED -> 1
                else -> 2
            }
        }
        val metadata = session?.metadata
        val state = session?.playbackState
        if (session == null || metadata == null || state == null) {
            clearStalePlayback()
            return
        }
        val launch = session.sessionActivity ?: tvIntent(session.packageName)?.let {
            PendingIntent.getActivity(app, 7100, it, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }
        if (launch == null) {
            clearStalePlayback()
            return
        }
        lastPlaybackSession = session
        val title = metadata.displayTitle() ?: return clearNowPlaying()
        val duration = metadata.getLong(MediaMetadata.METADATA_KEY_DURATION)
        val delta = if (state.state == PlaybackState.STATE_PLAYING && state.lastPositionUpdateTime > 0)
            (SystemClock.elapsedRealtime() - state.lastPositionUpdateTime).coerceAtLeast(0) * state.playbackSpeed else 0f
        val percent = if (duration > 0 && state.position >= 0)
            ((state.position + delta).toDouble() / duration * 100).toInt().coerceIn(0, 100) else 0
        val description = metadata.description
        val artist = metadata.getString(MediaMetadata.METADATA_KEY_ARTIST)?.takeIf { it.isNotBlank() }
            ?: description.subtitle?.toString()?.takeIf { it.isNotBlank() }
        val album = metadata.getString(MediaMetadata.METADATA_KEY_ALBUM)?.takeIf { it.isNotBlank() }
        val detail = listOfNotNull(artist, album).distinct().joinToString(" · ")
        val bitmap = metadata.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: metadata.getBitmap(MediaMetadata.METADATA_KEY_ART) ?: description.iconBitmap
        val imageUri = metadata.getString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI)
            ?: metadata.getString(MediaMetadata.METADATA_KEY_ART_URI) ?: description.iconUri?.toString()
        val artworkKey = PlaybackArtwork(session.sessionToken, title, imageUri,
            bitmap != null, detail, bitmap?.generationId)
        val key = PlaybackCard(artworkKey, state.state, percent)
        lastPlaybackSeenAt = SystemClock.elapsedRealtime()
        if (key == lastPlayback) return
        val label = applicationLabel(session.packageName)
        val stateLabel = when (state.state) {
            PlaybackState.STATE_NONE -> R.string.rec_recently_played
            PlaybackState.STATE_PAUSED -> R.string.rec_paused
            else -> R.string.rec_now_playing
        }
        val cachedImage = lastPlaybackImage.takeIf { lastPlayback?.artwork == artworkKey }
        val image = cachedImage ?: withContext(Dispatchers.IO) {
            bitmap?.let(::fitPlaybackArtwork)
                ?: artworkKey.uri?.let(::playbackArtwork)
                ?: fallbackArtwork(session.packageName)
        }
        if (!showNowPlaying(app) || !runnable()) {
            clearNowPlaying()
            return
        }
        val now = System.currentTimeMillis()
        val elapsed = SystemClock.elapsedRealtime()
        val eventTime = if (state.lastPositionUpdateTime in 1..elapsed)
            now - (elapsed - state.lastPositionUpdateTime) else now
        val subtitle = if (state.state == PlaybackState.STATE_NONE)
            listOfNotNull(app.getString(stateLabel), artist).joinToString(" · ")
            else detail.ifBlank { "${app.getString(stateLabel)} · $label" }
        publish(NOW_TAG, 0, title, subtitle,
            image, launch, percent,
            session.packageName, eventTime)
        lastPlayback = key
        lastPlaybackImage = image
    }

    private fun clearStalePlayback() {
        if (lastPlayback == null || SystemClock.elapsedRealtime() - lastPlaybackSeenAt >= PLAYBACK_GRACE_MS) {
            clearNowPlaying()
        }
    }

    fun clearNowPlaying() {
        notifications.cancel(NOW_TAG, 0)
        lastPlayback = null
        lastPlaybackImage = null
        lastPlaybackSession = null
    }

    private fun publish(
        tag: String, id: Int, title: String, subtitle: String, image: Bitmap,
        action: PendingIntent, percent: Int, sourcePackage: String, eventTime: Long,
        backgroundUri: String? = null,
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
            .addExtras(Bundle().apply {
                putString(EXTRA_SOURCE_PACKAGE, sourcePackage)
                backgroundUri?.let { putString(Notification.EXTRA_BACKGROUND_IMAGE_URI, it) }
            })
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
        val request = Glide.with(app).asBitmap().load(url).centerCrop()
            .submit(Jellyfin.ARTWORK_WIDTH, Jellyfin.ARTWORK_HEIGHT)
        return try {
            // Glide may recycle its bitmap after clear, so the notification owns a copy.
            request.get(6, java.util.concurrent.TimeUnit.SECONDS).copy(Bitmap.Config.ARGB_8888, false)
        } catch (_: Exception) {
            null
        } finally {
            Glide.with(app).clear(request)
        }
    }

    private fun playbackArtwork(url: String): Bitmap? {
        val request = Glide.with(app).asBitmap().load(url).fitCenter().submit(Jellyfin.ARTWORK_WIDTH, Jellyfin.ARTWORK_HEIGHT)
        return try { fitPlaybackArtwork(request.get(6, java.util.concurrent.TimeUnit.SECONDS)) }
        catch (_: Exception) { null } finally { Glide.with(app).clear(request) }
    }

    private fun fitPlaybackArtwork(source: Bitmap): Bitmap {
        val width = Jellyfin.ARTWORK_WIDTH
        val height = Jellyfin.ARTWORK_HEIGHT
        val result = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(result)
        canvas.drawColor(Color.rgb(32, 32, 32))
        val scale = minOf(width.toFloat() / source.width, height.toFloat() / source.height)
        val left = (width - source.width * scale) / 2f
        val top = (height - source.height * scale) / 2f
        canvas.drawBitmap(source, null, RectF(left, top, width - left, height - top), Paint(Paint.FILTER_BITMAP_FLAG))
        return result
    }

    private fun cropCardArtwork(source: Bitmap): Bitmap {
        val width = Jellyfin.ARTWORK_WIDTH
        val height = Jellyfin.ARTWORK_HEIGHT
        if (source.width == width && source.height == height) return source
        val scale = maxOf(width.toFloat() / source.width, height.toFloat() / source.height)
        val left = (width - source.width * scale) / 2f
        val top = (height - source.height * scale) / 2f
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).drawBitmap(source, null, RectF(left, top, width - left, height - top),
            Paint(Paint.FILTER_BITMAP_FLAG))
        return bitmap
    }

    private fun fallbackArtwork(packageName: String): Bitmap {
        val width = Jellyfin.ARTWORK_WIDTH
        val height = Jellyfin.ARTWORK_HEIGHT
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.rgb(29, 36, 52))
        val packages = app.packageManager
        val banner = tvIntent(packageName)?.resolveActivityInfo(packages, 0)?.loadBanner(packages)
        if (banner != null) {
            banner.setBounds(0, 0, width, height)
            banner.draw(canvas)
            return bitmap
        }
        val icon: Drawable = try { packages.getApplicationIcon(packageName) }
            catch (_: Exception) { app.getDrawable(R.drawable.ic_launcher) ?: return bitmap }
        val radius = height / 5
        icon.setBounds(width / 2 - radius, height / 2 - radius, width / 2 + radius, height / 2 + radius)
        icon.draw(canvas)
        return bitmap
    }
}
