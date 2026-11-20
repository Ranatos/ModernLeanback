package com.amazon.tv.leanbacklauncher.util

import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.text.Spanned
import androidx.core.content.FileProvider
import androidx.core.text.HtmlCompat
import com.amazon.tv.leanbacklauncher.BuildConfig
import com.amazon.tv.leanbacklauncher.LauncherApp
import com.amazon.tv.leanbacklauncher.R
import com.amazon.tv.leanbacklauncher.util.model.Release
import com.amazon.tv.leanbacklauncher.util.model.Releases
import com.google.gson.Gson
import java.io.File
import java.io.IOException
import java.net.URL
import javax.net.ssl.HttpsURLConnection

object Updater {
    @Volatile private var newVersion: Release? = null
    private val download = Any()

    @Synchronized
    fun check(): Boolean {
        newVersion = null
        val connection = URL(UpdateReleasePolicy.API_URL).openConnection() as HttpsURLConnection
        return try {
            connection.connectTimeout = 15_000
            connection.readTimeout = 30_000
            connection.setRequestProperty("Accept", "application/vnd.github+json")
            connection.setRequestProperty("User-Agent", "ModernLeanback/${BuildConfig.VERSION_NAME}")
            if (connection.responseCode != HttpsURLConnection.HTTP_OK) return false
            val releases = connection.inputStream.bufferedReader(Charsets.UTF_8).use {
                Gson().fromJson(it, Releases::class.java)
            } ?: return false
            newVersion = UpdateReleasePolicy.latest(releases, BuildConfig.VERSION_NAME)
            newVersion != null
        } catch (_: Exception) {
            false
        } finally {
            connection.disconnect()
        }
    }

    fun getVersion(): String = newVersion?.tag_name?.removePrefix("v").orEmpty()

    fun getOverview(): Spanned = HtmlCompat.fromHtml(
        android.text.TextUtils.htmlEncode(newVersion?.body.orEmpty()).replace("\n", "<br>"),
        HtmlCompat.FROM_HTML_MODE_LEGACY
    )

    private fun downloadApk(release: Release, file: File, onProgress: ((Int) -> Unit)?) {
        val asset = release.assets.firstOrNull {
            UpdateReleasePolicy.isApk(release.tag_name, it.name, it.browser_download_url)
        } ?: throw IOException("No compatible Modern Leanback APK in this release")
        val connection = URL(asset.browser_download_url).openConnection() as HttpsURLConnection
        try {
            connection.connectTimeout = 15_000
            connection.readTimeout = 60_000
            if (connection.responseCode != HttpsURLConnection.HTTP_OK) throw IOException("APK download failed")
            var total = 0L
            connection.inputStream.use { input ->
                file.outputStream().use { output ->
                    val buffer = ByteArray(65536)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                        total += count
                        if (asset.size > 0) onProgress?.invoke((total * 100 / asset.size).toInt().coerceIn(0, 100))
                    }
                }
            }
            if (total == 0L || (asset.size > 0 && total != asset.size.toLong())) throw IOException("Incomplete APK download")
            onProgress?.invoke(100)
        } catch (error: Exception) {
            file.delete()
            throw error
        } finally {
            connection.disconnect()
        }
    }

    @Suppress("DEPRECATION")
    private fun verifyDownloadedApk(file: File) {
        val manager = LauncherApp.context.packageManager
        val archive = manager.getPackageArchiveInfo(file.path, PackageManager.GET_SIGNATURES)
            ?: throw IOException("Downloaded file is not an APK")
        if (archive.packageName != BuildConfig.APPLICATION_ID || archive.versionCode <= BuildConfig.VERSION_CODE)
            throw IOException("Release APK does not match this app or has no newer versionCode")
        val installed = manager.getPackageInfo(BuildConfig.APPLICATION_ID, PackageManager.GET_SIGNATURES)
        val currentSigners = installed.signatures.orEmpty().map { it.toCharsString() }.toSet()
        val newSigners = archive.signatures.orEmpty().map { it.toCharsString() }.toSet()
        if (currentSigners.isEmpty() || currentSigners != newSigners)
            throw IOException("Release uses a different signing key. A debug installation cannot update to a release-signed APK.")
    }

    fun installNewVersion(onProgress: ((Int) -> Unit)?) = synchronized(download) {
        if (newVersion == null && !check()) return@synchronized
        val release = newVersion ?: return@synchronized
        val context = LauncherApp.context
        val directory = context.getExternalFilesDir(null) ?: context.filesDir
        directory.mkdirs()
        val destination = File(directory, "ModernLeanback-update.apk")
        downloadApk(release, destination, onProgress)
        try {
            verifyDownloadedApk(destination)
        } catch (error: Exception) {
            destination.delete()
            throw error
        }
        val uri = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) Uri.fromFile(destination)
            else FileProvider.getUriForFile(context, "${BuildConfig.APPLICATION_ID}.fileProvider", destination)
        val install = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        if (install.resolveActivity(context.packageManager) != null) context.startActivity(install)
        else LauncherApp.toast(R.string.error_app_not_found)
    }
}
