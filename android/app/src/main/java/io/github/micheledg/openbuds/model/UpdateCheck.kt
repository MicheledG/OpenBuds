// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.micheledg.openbuds.model

import org.json.JSONArray

/**
 * Which Android release is the newest, from the project's GitHub releases.
 * The Android app is tagged android-vX.Y.Z; macOS tags, drafts and
 * prereleases are ignored. Pure: the app fetches the JSON and stores the
 * result. See adr/0017-update-check-without-background-work.md.
 */
object UpdateCheck {
    const val RELEASES_API = "https://api.github.com/repos/MicheledG/OpenBuds/releases?per_page=100"
    const val RELEASES_PAGE = "https://github.com/MicheledG/OpenBuds/releases"
    const val TAG_PREFIX = "android-v"

    /** The automatic check runs at most this often, when the app is opened. */
    const val MIN_INTERVAL_MS = 6 * 60 * 60 * 1000L

    /** Release notes shown in the banner are cut to this many characters. */
    const val NOTES_MAX = 160

    data class Asset(val name: String, val url: String)

    data class Release(
        val tag: String,
        val draft: Boolean = false,
        val prerelease: Boolean = false,
        val pageUrl: String = "",
        val notes: String = "",
        val assets: List<Asset> = emptyList(),
    )

    /** The newest Android release: its version, where to download it, and short notes. */
    data class Latest(
        val version: String,
        val downloadUrl: String,
        val pageUrl: String,
        val notes: String,
        /** The release's "<apk>.sha256" asset; without it the app does not install in place. */
        val checksumUrl: String? = null,
    ) {
        /** The APK itself is attached (not just the release page): it can be installed in the app. */
        val installable: Boolean get() = downloadUrl.endsWith(".apk") && checksumUrl != null
    }

    fun parse(json: String): List<Release> {
        val array = JSONArray(json)
        return (0 until array.length()).map { i ->
            val o = array.getJSONObject(i)
            val assets = o.optJSONArray("assets")
            Release(
                tag = o.optString("tag_name"),
                draft = o.optBoolean("draft"),
                prerelease = o.optBoolean("prerelease"),
                pageUrl = o.optString("html_url"),
                notes = if (o.isNull("body")) "" else o.optString("body"),
                assets = (0 until (assets?.length() ?: 0)).map { j ->
                    val a = assets!!.getJSONObject(j)
                    Asset(a.optString("name"), a.optString("browser_download_url"))
                },
            )
        }
    }

    /** The version in an Android release tag ("android-v0.6.1" → "0.6.1"), or null. */
    fun version(tag: String): String? {
        if (!tag.startsWith(TAG_PREFIX)) return null
        val version = tag.removePrefix(TAG_PREFIX)
        return if (components(version) == null) null else version
    }

    fun latest(releases: List<Release>): Latest? {
        val release = releases
            .filter { !it.draft && !it.prerelease && version(it.tag) != null }
            .maxWithOrNull { a, b -> compare(version(a.tag)!!, version(b.tag)!!) } ?: return null
        val page = release.pageUrl.ifEmpty { "$RELEASES_PAGE/tag/${release.tag}" }
        // The signed APK; the release page when the asset is missing.
        val apk = release.assets.firstOrNull { it.name.endsWith(".apk") && it.url.startsWith("https://") }
        val checksum = apk?.let { a -> release.assets.firstOrNull { it.name == a.name + ".sha256" && it.url.startsWith("https://") } }
        return Latest(version(release.tag)!!, apk?.url ?: page, page, shortNotes(release.notes), checksum?.url)
    }

    /**
     * The SHA-256 in a `shasum -a 256` line ("<64 hex>  OpenBuds-0.11.0.apk"), lower case, or null
     * when the text holds none.
     */
    fun checksum(text: String): String? {
        val token = text.trim().split(Regex("\\s+")).firstOrNull()?.lowercase() ?: return null
        return token.takeIf { it.length == 64 && it.all { c -> c in '0'..'9' || c in 'a'..'f' } }
    }

    /** Whether [candidate] is newer than [current], numerically per component. */
    fun isNewer(candidate: String, current: String): Boolean {
        if (components(candidate) == null || components(current) == null) return false
        return compare(candidate, current) > 0
    }

    /** Whether the automatic check is due: never checked, or [MIN_INTERVAL_MS] passed (or the clock went back). */
    fun isDue(nowMs: Long, lastCheckMs: Long?): Boolean =
        lastCheckMs == null || nowMs - lastCheckMs >= MIN_INTERVAL_MS || nowMs < lastCheckMs

    /** The first lines of the release notes as plain text, without Markdown markers. */
    fun shortNotes(body: String): String {
        val text = body.lineSequence()
            .map { it.trim().trimStart('#', '-', '*', '>', ' ').replace("`", "").replace("**", "").trim() }
            .filter { it.isNotEmpty() }
            .take(3)
            .joinToString(" ")
        return if (text.length <= NOTES_MAX) text else text.take(NOTES_MAX - 1).trimEnd() + "…"
    }

    private fun compare(a: String, b: String): Int {
        val x = components(a) ?: return 0
        val y = components(b) ?: return 0
        for (i in 0 until maxOf(x.size, y.size)) {
            val c = (x.getOrNull(i) ?: 0).compareTo(y.getOrNull(i) ?: 0)
            if (c != 0) return c
        }
        return 0
    }

    private fun components(version: String): List<Int>? {
        val parts = version.split(".").map { it.toIntOrNull() }
        return if (parts.isEmpty() || parts.any { it == null }) null else parts.map { it!! }
    }
}
