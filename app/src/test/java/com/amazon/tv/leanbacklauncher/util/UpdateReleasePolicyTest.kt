package com.amazon.tv.leanbacklauncher.util

import com.amazon.tv.leanbacklauncher.util.model.Asset
import com.amazon.tv.leanbacklauncher.util.model.Release
import org.junit.Assert.*
import org.junit.Test

class UpdateReleasePolicyTest {
    private fun release(tag: String, draft: Boolean = false, prerelease: Boolean = false, apk: Boolean = true): Release {
        val name = if (apk) "ModernLeanback-${tag.removePrefix("v")}-release.apk" else "SHA256SUMS"
        val asset = Asset("", 1, "", name, null, null, "application/octet-stream", "uploaded", 100, 0, "", "",
            "https://github.com/Ranatos/ModernLeanback/releases/download/$tag/$name")
        return Release("", "", "", "", 1, null, "", tag, "modern", tag, draft, prerelease,
            "", "", arrayListOf(asset), "", "", "Release notes")
    }

    @Test fun comparesMajorMinorAndPatchNumerically() {
        assertTrue(UpdateReleasePolicy.compare("v2.0", "1.99")!! > 0)
        assertTrue(UpdateReleasePolicy.compare("1.10.0", "1.9.9")!! > 0)
        assertTrue(UpdateReleasePolicy.compare("v1.0.2", "1.0.1")!! > 0)
        assertEquals(0, UpdateReleasePolicy.compare("1.0", "1.0.0"))
        assertTrue(UpdateReleasePolicy.compare("1.0.1", "1.0.2")!! < 0)
    }

    @Test fun ignoresInvalidAndPrereleaseVersionNames() {
        for (tag in listOf("latest", "1.0-beta", "v1.0.1-rc1", "", "1.0.999999999999999999999"))
            assertNull(UpdateReleasePolicy.compare(tag, "1.0.1"))
    }

    @Test fun selectsHighestStablePublishedReleaseWithExpectedApk() {
        val latest = release("v1.10.0")
        val list = listOf(release("v9.0.0", draft = true), release("v8.0.0", prerelease = true),
            release("v7.0.0", apk = false), release("v1.0.2"), latest, release("v1.9.0"))
        assertSame(latest, UpdateReleasePolicy.latest(list, "1.0.1"))
    }

    @Test fun doesNotOfferCurrentOrOlderVersions() {
        assertNull(UpdateReleasePolicy.latest(listOf(release("v1.0.1"), release("v1.0.0")), "1.0.1"))
    }

    @Test fun neverTreatsChecksumsDebugApksOrOtherRepositoriesAsUpdates() {
        val name = "ModernLeanback-1.0.2-release.apk"
        val url = "https://github.com/Ranatos/ModernLeanback/releases/download/v1.0.2/$name"
        assertTrue(UpdateReleasePolicy.isApk("v1.0.2", name, url))
        assertFalse(UpdateReleasePolicy.isApk("v1.0.2", "$name.sha256", "$url.sha256"))
        assertFalse(UpdateReleasePolicy.isApk("v1.0.2", name.replace("release", "debug"), url))
        assertFalse(UpdateReleasePolicy.isApk("v1.0.2", name, url.replace("Ranatos/ModernLeanback", "tsynik/LeanbackLauncher")))
        assertFalse(UpdateReleasePolicy.isApk("v1.0.2", name, url.replace("https:", "http:")))
        assertFalse(UpdateReleasePolicy.isApk("v1.0.2", name, "$url?other=1"))
    }
}
