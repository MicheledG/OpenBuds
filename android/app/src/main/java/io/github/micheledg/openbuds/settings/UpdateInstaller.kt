// SPDX-License-Identifier: GPL-3.0-or-later
// "Update now": downloads the release's APK into the app's cache, checks its SHA-256 against the
// release's .sha256 asset, and installs it with a PackageInstaller session. No browser, no
// Downloads folder. The first update needs Android's one-time "install unknown apps" permission
// and one confirmation; from then on OpenBuds is the installer of record and later updates install
// without a prompt (Android 12+). Runs only while the app is open: no background work
// (adr/0010-negligible-battery-impact-on-android.md). See
// adr/0020-one-click-updates.md.
package io.github.micheledg.openbuds.settings

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.core.content.IntentCompat
import io.github.micheledg.openbuds.model.UpdateCheck
import io.github.micheledg.openbuds.ui.MainActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** Where an in-app update is. */
sealed interface InstallPhase {
    data object Idle : InstallPhase
    /** [percent] is null while the size is unknown. */
    data class Downloading(val percent: Int?) : InstallPhase
    data object Verifying : InstallPhase
    /** Handed to Android; it may ask for one confirmation. */
    data object Installing : InstallPhase
    /** Waiting for "Allow from this source" in the system screen. */
    data object NeedsPermission : InstallPhase
    data class Failed(val reason: Reason) : InstallPhase

    enum class Reason { Download, Checksum, NoChecksum, Install, Cancelled }
}

object UpdateInstaller {
    private const val TAG = "OpenBuds"
    private const val ACTION_STATUS = "io.github.micheledg.openbuds.action.INSTALL_STATUS"
    private const val PREFS = "update_install"
    private const val REOPEN = "reopen_after_update"

    /** Whether Android lets OpenBuds install packages; the one-time system switch. */
    fun canInstall(context: Context): Boolean = context.packageManager.canRequestPackageInstalls()

    /** The system screen with the "Allow from this source" switch for OpenBuds. */
    fun permissionIntent(context: Context): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))

    /** Unmetered Wi-Fi: the only network automatic updates use. */
    fun onWifi(context: Context): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }

    /**
     * Downloads, verifies and hands the APK to Android. Reports each phase through [phase].
     * Returns when the session is committed; Android ends this process when the update lands.
     */
    suspend fun install(context: Context, latest: UpdateCheck.Latest, phase: (InstallPhase) -> Unit) {
        val app = context.applicationContext
        val checksumUrl = latest.checksumUrl
        if (!latest.installable || checksumUrl == null) {
            phase(InstallPhase.Failed(InstallPhase.Reason.NoChecksum))
            return
        }
        val dir = File(app.cacheDir, "updates").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val apk = File(dir, "OpenBuds-${latest.version}.apk")
        try {
            phase(InstallPhase.Downloading(null))
            val expected = withContext(Dispatchers.IO) { UpdateCheck.checksum(fetchText(checksumUrl)) }
            if (expected == null) {
                phase(InstallPhase.Failed(InstallPhase.Reason.NoChecksum))
                return
            }
            withContext(Dispatchers.IO) { download(latest.downloadUrl, apk) { phase(InstallPhase.Downloading(it)) } }
            phase(InstallPhase.Verifying)
            val actual = withContext(Dispatchers.IO) { sha256(apk) }
            if (actual != expected) {
                Log.w(TAG, "update ${latest.version}: checksum mismatch, not installed")
                apk.delete()
                phase(InstallPhase.Failed(InstallPhase.Reason.Checksum))
                return
            }
            phase(InstallPhase.Installing)
            withContext(Dispatchers.IO) { commit(app, apk) }
        } catch (e: IOException) {
            Log.w(TAG, "update ${latest.version} failed", e)
            apk.delete()
            phase(InstallPhase.Failed(InstallPhase.Reason.Download))
        } catch (e: SecurityException) {
            Log.w(TAG, "update ${latest.version}: install refused", e)
            phase(InstallPhase.Failed(InstallPhase.Reason.Install))
        }
    }

    private fun commit(context: Context, apk: File) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setSize(apk.length())
            // Android 12+: no prompt when OpenBuds is already the installer of record.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
            // Android 14+: keep later updates with OpenBuds, so they stay silent.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) setRequestUpdateOwnership(true)
        }
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            session.openWrite("base.apk", 0, apk.length()).use { out ->
                apk.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(REOPEN, true).apply()
            val status = PendingIntent.getBroadcast(
                context,
                id,
                Intent(ACTION_STATUS).setPackage(context.packageName).setClass(context, InstallStatusReceiver::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            )
            session.commit(status.intentSender)
        }
    }

    /** The update landed: open the app again if the user started it from the app. */
    fun reopenAfterUpdate(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(REOPEN, false)) return
        prefs.edit().putBoolean(REOPEN, false).apply()
        File(context.cacheDir, "updates").deleteRecursively()
        try {
            context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {
            // Android may block an activity start from the background; the update is in place anyway.
            Log.i(TAG, "updated; could not reopen the app", e)
        }
    }

    internal fun statusChanged(context: Context, intent: Intent) {
        when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                // The first update: Android asks once. Show its confirmation.
                val confirm = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java) ?: return
                try {
                    context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (e: Exception) {
                    Log.w(TAG, "could not show the install confirmation", e)
                    Updates.installFinished(InstallPhase.Failed(InstallPhase.Reason.Install))
                }
            }
            PackageInstaller.STATUS_SUCCESS -> Log.i(TAG, "update installed")
            else -> {
                Log.w(TAG, "update not installed: status $status ${intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)}")
                context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(REOPEN, false).apply()
                val reason = if (status == PackageInstaller.STATUS_FAILURE_ABORTED) InstallPhase.Reason.Cancelled else InstallPhase.Reason.Install
                Updates.installFinished(InstallPhase.Failed(reason))
            }
        }
    }

    private fun connect(url: String): HttpURLConnection {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000
        c.readTimeout = 30_000
        c.instanceFollowRedirects = true
        c.setRequestProperty("User-Agent", "OpenBuds-Android")
        if (c.responseCode != 200) {
            c.disconnect()
            throw IOException("HTTP ${c.responseCode} for $url")
        }
        return c
    }

    private fun fetchText(url: String): String {
        val c = connect(url)
        return try { c.inputStream.bufferedReader().use { it.readText() } } finally { c.disconnect() }
    }

    private fun download(url: String, to: File, progress: (Int?) -> Unit) {
        val c = connect(url)
        try {
            val total = c.contentLengthLong.takeIf { it > 0 }
            var done = 0L
            var shown = -1
            c.inputStream.use { input ->
                to.outputStream().use { out ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                        done += n
                        val percent = total?.let { (done * 100 / it).toInt() }
                        if (percent != shown) {
                            shown = percent ?: -1
                            progress(percent)
                        }
                    }
                }
            }
        } finally {
            c.disconnect()
        }
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}

/** Android's answer to the install session: a confirmation to show, or the outcome. */
class InstallStatusReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = UpdateInstaller.statusChanged(context, intent)
}
