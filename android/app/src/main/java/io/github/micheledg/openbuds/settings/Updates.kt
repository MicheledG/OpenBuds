// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.micheledg.openbuds.settings

import android.content.Context
import android.content.SharedPreferences
import io.github.micheledg.openbuds.model.UpdateCheck
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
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
    /** "Update now" in progress, or how it ended. */
    val install: InstallPhase = InstallPhase.Idle,
    /** Install updates automatically when the app opens on Wi-Fi. */
    val autoInstall: Boolean = false,
) {
    /** The newer version can be installed in the app (its APK and checksum are attached). */
    val canInstallInApp: Boolean get() = isAvailable && latest?.installable == true
    val installing: Boolean get() =
        install !is InstallPhase.Idle && install !is InstallPhase.Failed && install !is InstallPhase.NeedsPermission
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
    private const val CHECKSUM = "latest_checksum"
    private const val AUTO_INSTALL = "auto_install"
    /** "Update now" waits for the permission; kept on disk because granting it can restart the app. */
    private const val PENDING = "pending_install"

    private val _state = MutableStateFlow(UpdateState())
    val state: StateFlow<UpdateState> = _state.asStateFlow()
    private var prefs: SharedPreferences? = null
    private val running = Mutex()

    /** A check or an install outlives the screen that started it: turning the phone closes that one. */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    fun init(context: Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        prefs = p
        val version = p.getString(VERSION, null)
        _state.value = UpdateState(
            installed = installedVersion(context),
            latest = version?.let {
                UpdateCheck.Latest(
                    it,
                    p.getString(DOWNLOAD, null) ?: UpdateCheck.RELEASES_PAGE,
                    p.getString(PAGE, null) ?: UpdateCheck.RELEASES_PAGE,
                    p.getString(NOTES, null).orEmpty(),
                    p.getString(CHECKSUM, null),
                )
            },
            autoInstall = p.getBoolean(AUTO_INSTALL, false),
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
        val app = context.applicationContext
        scope.launch { checkNow(app) }.join()
    }

    private suspend fun checkNow(context: Context) {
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
                            putString(CHECKSUM, latest.checksumUrl)
                        }
                    }.apply()
                    val state = _state.value.copy(latest = latest ?: _state.value.latest, lastCheckMs = now)
                    state.copy(
                        result = when {
                            state.isAvailable -> CheckResult.Available
                            // No Android release in the list: nothing says this one is the latest.
                            state.latest == null -> CheckResult.None
                            else -> CheckResult.UpToDate
                        },
                    )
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

    /**
     * The app screen opened: check when due, then, with "Install updates automatically" on and
     * the phone on Wi-Fi, install a newer version. Never runs in the background.
     */
    suspend fun onAppOpened(context: Context) {
        checkIfDue(context)
        val state = _state.value
        if (state.autoInstall && state.canInstallInApp && !state.installing &&
            UpdateInstaller.canInstall(context) && UpdateInstaller.onWifi(context)
        ) {
            installNow(context)
        }
    }

    /**
     * "Update now": download, verify and install. Without Android's "install unknown apps"
     * permission it opens that switch first and goes on once the user is back ([resumeIfAllowed]).
     */
    suspend fun installNow(context: Context): Boolean {
        init(context)
        val latest = _state.value.latest?.takeIf { _state.value.canInstallInApp } ?: return false
        if (_state.value.installing) return true
        if (!UpdateInstaller.canInstall(context)) {
            prefs!!.edit().putBoolean(PENDING, true).apply()
            _state.value = _state.value.copy(install = InstallPhase.NeedsPermission)
            return false
        }
        prefs!!.edit().putBoolean(PENDING, false).apply()
        val app = context.applicationContext
        scope.launch {
            UpdateInstaller.install(app, latest) { phase -> _state.value = _state.value.copy(install = phase) }
        }.join()
        return true
    }

    /** Back from the permission screen: go on with the update the user asked for. */
    suspend fun resumeIfAllowed(context: Context) {
        init(context)
        val waiting = _state.value.install == InstallPhase.NeedsPermission || prefs!!.getBoolean(PENDING, false)
        if (!waiting) return
        _state.value = _state.value.copy(install = InstallPhase.Idle)
        // Back without allowing it: the update can be asked for again.
        if (UpdateInstaller.canInstall(context)) installNow(context) else prefs!!.edit().putBoolean(PENDING, false).apply()
    }

    internal fun installFinished(phase: InstallPhase) {
        _state.value = _state.value.copy(install = phase)
    }

    fun setAutoInstall(context: Context, on: Boolean) {
        init(context)
        prefs!!.edit().putBoolean(AUTO_INSTALL, on).apply()
        _state.value = _state.value.copy(autoInstall = on)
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
