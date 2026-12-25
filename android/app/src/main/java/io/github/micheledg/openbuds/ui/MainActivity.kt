// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.micheledg.openbuds.ui

import io.github.micheledg.openbuds.R
import io.github.micheledg.openbuds.bluetooth.Earbuds
import android.widget.Toast
import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings as SystemSettings
import androidx.activity.ComponentActivity
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import io.github.micheledg.openbuds.service.BudsController
import io.github.micheledg.openbuds.service.BudsRepository
import io.github.micheledg.openbuds.service.Presence
import io.github.micheledg.openbuds.service.StatusNotifier
import io.github.micheledg.openbuds.settings.AppSettings
import io.github.micheledg.openbuds.settings.InstallPhase
import io.github.micheledg.openbuds.settings.UpdateInstaller
import io.github.micheledg.openbuds.settings.Updates
import io.github.micheledg.openbuds.ui.theme.OpenBudsTheme
import io.github.micheledg.openbuds.widget.BudsWidgets
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        BudsController.init(this)
        setContent { OpenBudsTheme { App() } }
    }

    override fun onResume() {
        super.onResume()
        // A user who returns from system settings may have changed Live Updates or presence.
        systemRevision++
        // The only trigger of the automatic update check (and the automatic install, when on):
        // the app screen opening.
        lifecycleScope.launch {
            Updates.resumeIfAllowed(this@MainActivity)
            BudsWidgets.publishPreviews(this@MainActivity)
            Updates.onAppOpened(this@MainActivity)
        }
    }

    /** "Update now": in the app; the one-time permission screen first when Android needs it. */
    private fun installUpdate() {
        lifecycleScope.launch {
            if (!Updates.installNow(this@MainActivity) && Updates.state.value.install == InstallPhase.NeedsPermission) {
                runCatching { startActivity(UpdateInstaller.permissionIntent(this@MainActivity)) }
            }
        }
    }

    /** Nothing to connect to: says so over the Bluetooth settings, where the earbuds are paired. */
    private fun pairFirst() {
        Toast.makeText(this, R.string.error_not_paired, Toast.LENGTH_LONG).show()
        startActivity(Intent(SystemSettings.ACTION_BLUETOOTH_SETTINGS))
    }

    private fun openUrl(url: String) {
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // The shade closed: the tile may have been added or removed there.
        if (hasFocus) systemRevision++
    }

    override fun onStart() {
        super.onStart()
        // The controls stay on this phone while the app is on screen, and go a moment after.
        BudsController.uiVisible(this, true)
    }

    override fun onStop() {
        BudsController.uiVisible(this, false)
        super.onStop()
    }

    /** When the permission question was last sent. */
    private var askedAt = 0L

    /** What the permission question was asked for. */
    private var afterPermission: (() -> Unit)? = null
    private var systemRevision by mutableIntStateOf(0)

    @Composable
    private fun App() {
        val context = LocalContext.current
        val snapshot by BudsRepository.snapshot.collectAsStateWithLifecycle()
        val settings by AppSettings.settings.collectAsStateWithLifecycle()
        Updates.init(context)
        val updates by Updates.state.collectAsStateWithLifecycle()
        var onSettings by rememberSaveable { mutableStateOf(false) }
        val system = remember(systemRevision) {
            SystemStatus(
                bluetoothAllowed = BudsController.hasBluetoothPermission(context),
                presenceSupported = Presence.isSupported(context),
                presenceSetUp = Presence.isSetUp(context),
                canPromote = StatusNotifier.canPromote(context),
                canAddTile = HomeScreenShortcuts.canAddTile(context),
                canAddWidget = HomeScreenShortcuts.canAddWidget(context),
            )
        }

        val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
            systemRevision++
            val then = afterPermission
            afterPermission = null
            if (granted[Manifest.permission.BLUETOOTH_CONNECT] == true) {
                if (then != null) then() else BudsController.connectOrRefresh(context)
            } else if (askedAt.let { SystemClock.elapsedRealtime() - it < SILENT_REFUSAL_MS }) {
                // Refused for good: Android answers without asking, and only its settings can allow it.
                startActivity(Intent(SystemSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
            }
        }
        val associate = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
            systemRevision++
        }
        fun withPermissions(then: () -> Unit) {
            if (BudsController.hasBluetoothPermission(context)) {
                then()
            } else {
                askedAt = SystemClock.elapsedRealtime()
                afterPermission = then
                permissions.launch(arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.POST_NOTIFICATIONS))
            }
        }

        var backProgress by remember { mutableFloatStateOf(0f) }
        PredictiveBackHandler(enabled = onSettings) { events ->
            try {
                events.collect { backProgress = it.progress }
                onSettings = false
            } catch (e: CancellationException) {
                throw e
            } finally {
                backProgress = 0f
            }
        }

        AnimatedContent(
            targetState = onSettings,
            transitionSpec = {
                if (targetState) {
                    slideInHorizontally { it / 3 } togetherWith slideOutHorizontally { -it / 6 }
                } else {
                    slideInHorizontally { -it / 6 } togetherWith slideOutHorizontally { it / 3 }
                }
            },
            label = "screen",
        ) { showSettings ->
            if (showSettings) {
                SettingsScreen(
                    settings = settings,
                    system = system,
                    actions = SettingsActions(
                        back = { onSettings = false },
                        setPresence = { on ->
                            if (on) {
                                withPermissions {
                                    if (!Earbuds.anyPaired(context)) return@withPermissions pairFirst()
                                    Presence.setUp(
                                        context,
                                        onConfirm = { associate.launch(IntentSenderRequest.Builder(it).build()) },
                                        onDone = { systemRevision++ },
                                    )
                                }
                            } else {
                                Presence.remove(context)
                                systemRevision++
                            }
                        },
                        change = { AppSettings.update(context, it) },
                        checkForUpdates = { lifecycleScope.launch { Updates.check(context) } },
                        installUpdate = ::installUpdate,
                        setAutoInstall = { Updates.setAutoInstall(context, it) },
                        openUrl = ::openUrl,
                        addTile = { HomeScreenShortcuts.addTile(context) { systemRevision++ } },
                        addWidget = { HomeScreenShortcuts.addWidget(context, it) },
                        openLiveUpdateSettings = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
                                startActivity(
                                    Intent(StatusNotifier.ACTION_MANAGE_APP_PROMOTED_NOTIFICATIONS)
                                        .putExtra(SystemSettings.EXTRA_APP_PACKAGE, packageName),
                                )
                            }
                        },
                    ),
                    modifier = Modifier
                        .graphicsLayer {
                            // Predictive back: the screen shrinks and slides toward the edge as the gesture goes.
                            val scale = 1f - 0.1f * backProgress
                            scaleX = scale
                            scaleY = scale
                            translationX = 24.dp.toPx() * backProgress
                        }
                        .clip(RoundedCornerShape((32 * backProgress).dp)),
                    updates = updates,
                )
            } else {
                HomeScreen(
                    snapshot,
                    HomeActions(
                        connect = { withPermissions { BudsController.connectOrRefresh(context) } },
                        bluetoothAllowed = system.bluetoothAllowed,
                        setMode = BudsController::setMode,
                        setLevel = BudsController::setLevel,
                        setWearing = BudsController::setWearingDetection,
                        earbud = EarbudControlActions(
                            apply = BudsController::apply,
                            setDevice = BudsController::setDevice,
                            startFinding = BudsController::startFinding,
                            stopFinding = BudsController::stopFinding,
                            switchAudio = BudsController::switchAudio,
                            disconnectThisPhone = {
                                if (!BudsController.disconnectThisPhone()) {
                                    context.startActivity(android.content.Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS))
                                }
                            },
                            takeControl = { withPermissions { BudsController.connectOrRefresh(context) } },
                            giveControl = BudsController::giveControl,
                        ),
                        // From the snapshot, so the controls appear and go with the state, never stale.
                        canChangeSettings = BudsController.canChangeSettings(snapshot),
                        openSettings = { onSettings = true },
                        openUrl = ::openUrl,
                        dismissUpdate = { Updates.dismiss(context, it) },
                        installUpdate = ::installUpdate,
                        reconnectEarbuds = { context.startActivity(android.content.Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS)) },
                    ),
                    update = updates.banner,
                    updateState = updates,
                )
            }
        }
    }

    private companion object {
        /** Nobody reads and refuses a question faster than this. */
        const val SILENT_REFUSAL_MS = 400L
    }
}
