// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.micheledg.openbuds.settings

import android.content.Context
import android.content.SharedPreferences
import io.github.micheledg.openbuds.model.UpdateCheck
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** What the last check found. */
enum class CheckResult { None, Checking, UpToDate, Available, RateLimited, Offline }

data class UpdateState(
    val installed: String = "",
    val latest: UpdateCheck.Latest? = null,
    val lastCheckMs: Long? = null,
    val dismissedVersion: String? = null,
    val result: CheckResult = CheckResult.None,
) {
    val isAvailable: Boolean get() = latest != null && UpdateCheck.isNewer(latest.version, installed)
    /** The home screen banner: a newer version the user has not dismissed. */
    val banner: UpdateCheck.Latest? get() = latest?.takeIf { isAvailable && it.version != dismissedVersion }
}

/**
 * The update check: runs only when the app screen opens (at most every six
 * hours, cached here) or when the user taps "Check for updates". No
 * background work of any kind. See adr/0017-update-check-without-background-work.md.
 */
object Updates {
    private const val FILE = "updates"
    private const val LAST_CHECK = "last_check"
    private const val VERSION = "latest_version"
    private const val DOWNLOAD = "latest_download"
    private const val PAGE = "latest_page"
    private const val NOTES = "latest_notes"
    private const val DISMISSED = "dismissed_version"

    private val _state = MutableStateFlow(UpdateState())
    val state: StateFlow<UpdateState> = _state.asStateFlow()
    private var prefs: SharedPreferences? = null
    private val running = Mutex()

    fun init(context: Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        prefs = p
        val version = p.getString(VERSION, null)
        _state.value = UpdateState(
            installed = installedVersion(context),
            latest = version?.let {
                UpdateCheck.Latest(it, p.getString(DOWNLOAD, null) ?: UpdateCheck.RELEASES_PAGE, p.getString(PAGE, null) ?: UpdateCheck.RELEASES_PAGE, p.getString(NOTES, null).orEmpty())
            },
            lastCheckMs = if (p.contains(LAST_CHECK)) p.getLong(LAST_CHECK, 0) else null,
            dismissedVersion = p.getString(DISMISSED, null),
        )
    }

    /** The app screen opened: check if the last check is old enough. */
    suspend fun checkIfDue(context: Context) {
        init(context)
        if (UpdateCheck.isDue(System.currentTimeMillis(), _state.value.lastCheckMs)) check(context)
    }

    /** "Check for updates" in Settings, and the automatic check when due. */
    suspend fun check(context: Context) {
        init(context)
        if (!running.tryLock()) return
        try {
            _state.value = _state.value.copy(result = CheckResult.Checking)
            val outcome = withContext(Dispatchers.IO) { fetch(_state.value.installed) }
            val now = System.currentTimeMillis()
            val next = when (outcome) {
                is Fetched -> {
                    val latest = UpdateCheck.latest(outcome.releases)
                    prefs!!.edit().apply {
                        putLong(LAST_CHECK, now)
                        if (latest != null) {
                            putString(VERSION, latest.version)
                            putString(DOWNLOAD, latest.downloadUrl)
                            putString(PAGE, latest.pageUrl)
                            putString(NOTES, latest.notes)
                        }
                    }.apply()
                    val state = _state.value.copy(latest = latest ?: _state.value.latest, lastCheckMs = now)
                    state.copy(result = if (state.isAvailable) CheckResult.Available else CheckResult.UpToDate)
                }
                // Rate limited: wait the full interval before the next automatic check.
                Limited -> {
                    prefs!!.edit().putLong(LAST_CHECK, now).apply()
                    _state.value.copy(lastCheckMs = now, result = CheckResult.RateLimited)
                }
                // Offline: keep what is cached; the next app open tries again.
                Failed -> _state.value.copy(result = CheckResult.Offline)
            }
            _state.value = next
        } finally {
            running.unlock()
        }
    }

    /** Hide the banner for this version; a newer one shows it again. */
    fun dismiss(context: Context, version: String) {
        init(context)
        prefs!!.edit().putString(DISMISSED, version).apply()
        _state.value = _state.value.copy(dismissedVersion = version)
    }

    private sealed interface Outcome
    private class Fetched(val releases: List<UpdateCheck.Release>) : Outcome
    private data object Limited : Outcome
    private data object Failed : Outcome

    private fun fetch(installed: String): Outcome {
        val connection = URL(UpdateCheck.RELEASES_API).openConnection() as HttpURLConnection
        return try {
            connection.connectTimeout = 10_000
            connection.readTimeout = 10_000
            connection.setRequestProperty("Accept", "application/vnd.github+json")
            connection.setRequestProperty("User-Agent", "OpenBuds-Android/$installed")
            when (connection.responseCode) {
                200 -> Fetched(UpdateCheck.parse(connection.inputStream.bufferedReader().use { it.readText() }))
                403, 429 -> Limited
                else -> Failed
            }
        } catch (e: IOException) {
            Failed
        } catch (e: org.json.JSONException) {
            Failed
        } finally {
            connection.disconnect()
        }
    }

    private fun installedVersion(context: Context): String =
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: ""
}
