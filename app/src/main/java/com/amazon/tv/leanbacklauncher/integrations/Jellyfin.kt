package com.amazon.tv.leanbacklauncher.integrations

import android.content.Context
import android.net.Uri
import android.provider.Settings
import android.util.AtomicFile
import com.amazon.tv.leanbacklauncher.BuildConfig
import org.json.JSONObject
import java.io.File
import java.net.URI
import java.text.ParseException
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.UUID

internal object Jellyfin {
    const val PACKAGE = "org.jellyfin.androidtv"
    const val LIMIT = 5
    const val ARTWORK_WIDTH = 640
    const val ARTWORK_HEIGHT = 360
    const val BACKGROUND_WIDTH = 1920
    private val playedDatePattern = Regex("""(\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2})(?:\.(\d+))?(Z|[+-]\d{2}:\d{2})""")

    data class Session(val server: String, val token: String, val user: String, val enabled: Boolean = true)
    data class Pairing(val code: String, val secret: String)
    data class Title(
        val id: String, val name: String, val episode: String?, val percent: Int,
        val images: List<String>, val lastPlayedAt: Long, val backgroundImages: List<String>,
    )

    fun canonicalItemId(input: String): String? {
        val hex = input.replace("-", "")
        if (!hex.matches(Regex("[0-9a-fA-F]{32}"))) return null
        // Jellyfin's Android TV intents use UUID.toString(), while the HTTP API uses compact IDs.
        return UUID.fromString(hex.substring(0, 8) + "-" + hex.substring(8, 12) + "-" +
            hex.substring(12, 16) + "-" + hex.substring(16, 20) + "-" + hex.substring(20)).toString()
    }

    fun itemIntent(launch: android.content.Intent, itemId: String): android.content.Intent? {
        val id = canonicalItemId(itemId) ?: return null
        return android.content.Intent(launch).apply {
            action = android.content.Intent.ACTION_VIEW
            data = Uri.parse(id)
            removeCategory(android.content.Intent.CATEGORY_LAUNCHER)
            removeCategory(android.content.Intent.CATEGORY_LEANBACK_LAUNCHER)
            flags = android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("ItemId", id)
        }
    }

    fun serverAddress(input: String): String? {
        val value = input.trim().trimEnd('/')
        if (value.isBlank()) return null
        val uri = try { URI(value) } catch (_: Exception) { return null }
        if (uri.scheme !in listOf("https", "http") || uri.host == null ||
            uri.userInfo != null || uri.query != null || uri.fragment != null ||
            uri.port !in -1..65535
        ) return null
        return uri.toASCIIString()
    }

    private fun file(context: Context) = AtomicFile(File(context.noBackupFilesDir, "jellyfin-session.json"))

    fun session(context: Context): Session? = try {
        val data = JSONObject(String(file(context).readFully(), Charsets.UTF_8))
        Session(data.getString("server"), data.getString("token"), data.optString("user"), data.optBoolean("enabled", true))
    } catch (_: Exception) {
        null
    }

    fun save(context: Context, session: Session) {
        val target = file(context)
        val output = target.startWrite()
        try {
            val data = JSONObject().put("server", session.server).put("user", session.user)
                .put("token", session.token).put("enabled", session.enabled)
            output.write(data.toString().toByteArray(Charsets.UTF_8))
            target.finishWrite(output)
        } catch (failure: Exception) {
            target.failWrite(output)
            throw failure
        }
    }

    fun forget(context: Context) = file(context).delete()

    private fun authorization(context: Context, token: String? = null): String {
        val androidId = Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
        val deviceId = UUID.nameUUIDFromBytes(("Leanback-Jellyfin:" + androidId.orEmpty()).toByteArray())
        val prefix = "MediaBrowser Client=\"Leanback on Fire\", Device=\"Fire TV\", DeviceId=\"$deviceId\", Version=\"${BuildConfig.VERSION_NAME}\""
        return if (token == null) prefix else {
            require(token.isNotBlank() && token.all { it in '!'..'~' && it != '"' && it != '\\' })
            "$prefix, Token=\"$token\""
        }
    }

    fun initiate(context: Context, server: String): Pairing {
        val json = httpJson("$server/QuickConnect/Initiate", "POST", authorization(context))
        return Pairing(json.getString("Code"), json.getString("Secret"))
    }

    fun finishPairing(context: Context, server: String, pairing: Pairing): Session? {
        val state = httpJson("$server/QuickConnect/Connect?secret=${Uri.encode(pairing.secret)}", authorization = authorization(context))
        if (!state.optBoolean("Authenticated")) return null
        val result = httpJson("$server/Users/AuthenticateWithQuickConnect", "POST",
            authorization(context), JSONObject().put("Secret", pairing.secret))
        return Session(server, result.getString("AccessToken"), result.getJSONObject("User").getString("Name"))
    }

    fun logout(context: Context, session: Session) {
        httpJson("${session.server}/Sessions/Logout", "POST", authorization(context, session.token))
    }

    fun resume(context: Context, session: Session): List<Title> {
        val response = httpJson(
            "${session.server}/UserItems/Resume?limit=$LIMIT&includeItemTypes=Movie,Episode&enableUserData=true",
            authorization = authorization(context, session.token),
        )
        val items = response.getJSONArray("Items")
        return (0 until minOf(items.length(), LIMIT)).mapNotNull {
            parseTitle(context, session, items.getJSONObject(it), true)
        }.sortedByDescending { it.lastPlayedAt }
    }

    const val LATEST_PREF = "jellyfin_for_you_latest"
    const val MOVIES_PREF = "jellyfin_for_you_movies"

    fun suggestions(context: Context, session: Session, latest: Boolean): List<Title> {
        val route = if (latest) "/Items/Latest?limit=$LIMIT&includeItemTypes=Movie,Episode&groupItems=true&enableUserData=true"
            else "/Movies/Recommendations?categoryLimit=3&itemLimit=$LIMIT"
        val response = httpJson(session.server + route, authorization = authorization(context, session.token))
        val items = response.optJSONArray("Items") ?: return emptyList()
        val flat = if (latest) (0 until items.length()).mapNotNull { items.optJSONObject(it) }
            else (0 until items.length()).flatMap { index ->
                val group = items.optJSONObject(index)?.optJSONArray("Items") ?: org.json.JSONArray()
                (0 until group.length()).mapNotNull { group.optJSONObject(it) }
            }
        return flat.mapNotNull { parseTitle(context, session, it, false) }.distinctBy { it.id }.take(LIMIT)
    }

    private fun parseTitle(context: Context, session: Session, item: JSONObject, resume: Boolean): Title? {
        val id = item.getString("Id")
        if (!id.matches(Regex("[0-9a-fA-F]{32}|[0-9a-fA-F-]{36}"))) return null
        val userData = item.optJSONObject("UserData") ?: JSONObject()
        val position = userData.optLong("PlaybackPositionTicks")
        if (resume && position <= 0) return null
        val duration = item.optLong("RunTimeTicks")
        val percent = if (resume && duration > 0) (position.toDouble() * 100 / duration).toInt().coerceIn(1, 100) else 0
        val name = item.getString("Name")
        val series = item.optString("SeriesName").takeUnless { it.isBlank() || it == "null" }
        val tags = item.optJSONObject("ImageTags")
        val imageTypes = buildList {
            if (!tags?.optString("Thumb").isNullOrBlank()) add("Thumb")
            if (series == null && (item.optJSONArray("BackdropImageTags")?.length() ?: 0) > 0) add("Backdrop")
            add("Primary")
        }
        val images = imageTypes.map { "${session.server}/Items/$id/Images/$it" }
        val backgrounds = buildList {
            val ownTag = item.optJSONArray("BackdropImageTags")?.optString(0).orEmpty()
            if (ownTag.isNotBlank()) {
                add("${session.server}/Items/$id/Images/Backdrop/0?maxWidth=$BACKGROUND_WIDTH&tag=${Uri.encode(ownTag)}")
            }
            val parentId = item.optString("ParentBackdropItemId")
            val parentTag = item.optJSONArray("ParentBackdropImageTags")?.optString(0).orEmpty()
            if (parentId.matches(Regex("[0-9a-fA-F]{32}|[0-9a-fA-F-]{36}")) && parentTag.isNotBlank()) {
                add("${session.server}/Items/$parentId/Images/Backdrop/0?maxWidth=$BACKGROUND_WIDTH&tag=${Uri.encode(parentTag)}")
            }
        }
        val detail = if (series != null) {
            val season = item.optInt("ParentIndexNumber", -1)
            val episode = item.optInt("IndexNumber", -1)
            val number = listOfNotNull(
                season.takeIf { it >= 0 }?.let { "S%02d".format(Locale.ROOT, it) },
                episode.takeIf { it >= 0 }?.let { "E%02d".format(Locale.ROOT, it) }).joinToString(" · ")
            listOf(number, name).filter { it.isNotBlank() }.joinToString(" — ")
        } else {
            val year = item.optInt("ProductionYear", 0).takeIf { it > 0 }?.toString()
            val minutes = ((duration - position).coerceAtLeast(0) / 600_000_000.0).let { kotlin.math.ceil(it).toInt() }
            val remaining = if (resume && minutes > 0) context.getString(com.amazon.tv.leanbacklauncher.R.string.jellyfin_remaining_minutes, minutes) else null
            listOfNotNull(year, remaining).joinToString(" · ")
        }
        return Title(id, series ?: name, detail.takeIf { it.isNotBlank() }, percent, images,
            parsePlayedDate(userData.optString("LastPlayedDate")), backgrounds)
    }

    private fun parsePlayedDate(value: String): Long {
        val (time, fraction, offset) = playedDatePattern.matchEntire(value)?.destructured ?: return 0L
        val millis = fraction.take(3).padEnd(3, '0')
        val zone = if (offset == "Z") "+0000" else offset.replace(":", "")
        val format = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSZ", Locale.ROOT).apply { isLenient = false }
        return try {
            format.parse("$time.$millis$zone")?.time ?: 0L
        } catch (_: ParseException) {
            0L
        }
    }
}
