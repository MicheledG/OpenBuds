// SPDX-License-Identifier: GPL-3.0-or-later
// adr/0017-update-check-without-background-work.md: which release is newest,
// where to download it, and when the automatic check is due.
package io.github.micheledg.openbuds.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCheckTest {
    private val json = """
        [
          {"tag_name": "macos-v0.9.0", "draft": false, "prerelease": false, "html_url": "https://github.com/MicheledG/OpenBuds/releases/tag/macos-v0.9.0", "body": "mac", "assets": []},
          {"tag_name": "android-v0.8.0", "draft": true, "prerelease": false, "html_url": "", "body": null, "assets": []},
          {"tag_name": "android-v0.7.0", "draft": false, "prerelease": true, "html_url": "", "body": "", "assets": []},
          {"tag_name": "android-v0.6.10", "draft": false, "prerelease": false,
           "html_url": "https://github.com/MicheledG/OpenBuds/releases/tag/android-v0.6.10",
           "body": "## What changed\n- **Update check** in Settings\n- Fixes `x`\n- third\n- fourth",
           "assets": [
             {"name": "OpenBuds-0.6.10.apk.sha256", "browser_download_url": "https://github.com/MicheledG/OpenBuds/releases/download/android-v0.6.10/OpenBuds-0.6.10.apk.sha256"},
             {"name": "OpenBuds-0.6.10.apk", "browser_download_url": "https://github.com/MicheledG/OpenBuds/releases/download/android-v0.6.10/OpenBuds-0.6.10.apk"}
           ]},
          {"tag_name": "android-v0.6.9", "draft": false, "prerelease": false, "html_url": "x", "body": "", "assets": []}
        ]
    """.trimIndent()

    @Test
    fun picksTheNewestPublishedAndroidReleaseAndItsApk() {
        val latest = UpdateCheck.latest(UpdateCheck.parse(json))!!
        assertEquals("0.6.10", latest.version)
        assertEquals("https://github.com/MicheledG/OpenBuds/releases/download/android-v0.6.10/OpenBuds-0.6.10.apk", latest.downloadUrl)
        assertEquals("https://github.com/MicheledG/OpenBuds/releases/tag/android-v0.6.10", latest.pageUrl)
        assertEquals("What changed Update check in Settings Fixes x", latest.notes)
    }

    @Test
    fun fallsBackToTheReleasePageWithoutAnApk() {
        val releases = listOf(UpdateCheck.Release("android-v1.0.0", pageUrl = "https://github.com/MicheledG/OpenBuds/releases/tag/android-v1.0.0"))
        val latest = UpdateCheck.latest(releases)!!
        assertEquals(latest.pageUrl, latest.downloadUrl)
    }

    @Test
    fun noAndroidReleaseMeansNoResult() {
        assertNull(UpdateCheck.latest(listOf(UpdateCheck.Release("macos-v1.0.0"), UpdateCheck.Release("android-vX"))))
    }

    @Test
    fun comparesVersionsNumerically() {
        assertTrue(UpdateCheck.isNewer("0.6.10", "0.6.9"))
        assertTrue(UpdateCheck.isNewer("0.7", "0.6.1"))
        assertFalse(UpdateCheck.isNewer("0.6.1", "0.6.1"))
        assertFalse(UpdateCheck.isNewer("0.6.0", "0.6.1"))
        assertFalse(UpdateCheck.isNewer("0.7.0", "dev"))
    }

    @Test
    fun theAutomaticCheckRunsAtMostEverySixHours() {
        val now = 100L * 60 * 60 * 1000
        assertTrue(UpdateCheck.isDue(now, null))
        assertFalse(UpdateCheck.isDue(now, now - 60_000))
        assertTrue(UpdateCheck.isDue(now, now - UpdateCheck.MIN_INTERVAL_MS))
        assertTrue(UpdateCheck.isDue(now, now + 60_000))
    }

    @Test
    fun longNotesAreCut() {
        val notes = UpdateCheck.shortNotes("a".repeat(500))
        assertEquals(UpdateCheck.NOTES_MAX, notes.length)
        assertTrue(notes.endsWith("…"))
    }

    @Test
    fun theChecksumAssetMakesTheApkInstallableInTheApp() {
        val latest = UpdateCheck.latest(UpdateCheck.parse(json))!!
        assertEquals("https://github.com/MicheledG/OpenBuds/releases/download/android-v0.6.10/OpenBuds-0.6.10.apk.sha256", latest.checksumUrl)
        assertTrue(latest.installable)
        val noChecksum = UpdateCheck.latest(listOf(UpdateCheck.Release("android-v1.0.0", assets = listOf(UpdateCheck.Asset("OpenBuds-1.0.0.apk", "https://x/OpenBuds-1.0.0.apk")))))!!
        assertNull(noChecksum.checksumUrl)
        assertFalse("no checksum, no in-app install", noChecksum.installable)
    }

    @Test
    fun readsTheShasumLine() {
        val hex = "d62edc7eae6551fa0fb6316f0569a44026947e9d95ae58fdfc9122af1cccda14"
        assertEquals(hex, UpdateCheck.checksum("$hex  OpenBuds-0.10.0.apk\n"))
        assertEquals(hex, UpdateCheck.checksum(hex.uppercase()))
        assertNull(UpdateCheck.checksum("not a checksum"))
        assertNull(UpdateCheck.checksum(""))
    }
}
