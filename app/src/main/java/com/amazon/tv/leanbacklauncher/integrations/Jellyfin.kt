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
        return (0 until minOf(items.length(), LIMIT)).mapNotNull { index ->
            val item = items.getJSONObject(index)
            val id = item.getString("Id")
            if (!id.matches(Regex("[0-9a-fA-F]{32}|[0-9a-fA-F-]{36}"))) return@mapNotNull null
            val userData = item.optJSONObject("UserData") ?: return@mapNotNull null
            val position = userData.optLong("PlaybackPositionTicks")
            if (position <= 0) return@mapNotNull null
            val duration = item.optLong("RunTimeTicks")
            val percent = if (duration > 0) (position.toDouble() * 100 / duration).toInt().coerceIn(1, 100) else 0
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
            Title(id, series ?: name, if (series != null) name else null, percent, images,
                parsePlayedDate(userData.optString("LastPlayedDate")), backgrounds)
        }.sortedByDescending { it.lastPlayedAt }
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
