package com.amazon.tv.leanbacklauncher.util

import com.amazon.tv.leanbacklauncher.util.model.Release
import java.net.URI

/** Published, stable Modern Leanback APKs only; release assets may also contain checksums. */
internal object UpdateReleasePolicy {
    const val REPOSITORY = "Ranatos/ModernLeanback"
    const val API_URL = "https://api.github.com/repos/$REPOSITORY/releases"

    private fun version(value: String): List<Long>? {
        val normalized = value.removePrefix("v")
        if (!normalized.matches(Regex("[0-9]+(?:\\.[0-9]+){1,3}"))) return null
        return normalized.split('.').map { it.toLongOrNull() ?: return null }
    }

    fun compare(candidate: String, installed: String): Int? {
        val left = version(candidate) ?: return null
        val right = version(installed) ?: return null
        for (i in 0 until maxOf(left.size, right.size)) {
            val comparison = (left.getOrElse(i) { 0L }).compareTo(right.getOrElse(i) { 0L })
            if (comparison != 0) return comparison
        }
        return 0
    }

    fun apkName(tag: String): String? = if (version(tag) != null)
        "ModernLeanback-${tag.removePrefix("v")}-release.apk" else null

    fun isApk(tag: String, name: String, url: String): Boolean {
        val expected = apkName(tag) ?: return false
        if (name != expected) return false
        val uri = runCatching { URI(url) }.getOrNull() ?: return false
        return uri.scheme == "https" && uri.host == "github.com" && uri.userInfo == null &&
            uri.query == null && uri.fragment == null &&
            uri.path == "/$REPOSITORY/releases/download/$tag/$expected"
    }

    fun latest(releases: List<Release>, installed: String): Release? = releases.asSequence()
        .filter { !it.draft && !it.prerelease && compare(it.tag_name, installed)?.let { c -> c > 0 } == true }
        .filter { release -> release.assets.any { isApk(release.tag_name, it.name, it.browser_download_url) } }
        .maxWithOrNull { a, b -> compare(a.tag_name, b.tag_name) ?: 0 }
}
