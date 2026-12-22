// SPDX-License-Identifier: GPL-3.0-or-later
// Owns the control channel while the earbuds are connected. Two hosts keep the
// process alive while it is open: the companion presence service, bound by the
// system while the earbuds are connected (no notification needed), or, without
// a companion association, the connected-device foreground service.
// See adr/0009-android-pixel-style-experience.md.
package io.github.micheledg.openbuds.service

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.media.AudioRecordingConfiguration
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat
import io.github.micheledg.openbuds.R
import io.github.micheledg.openbuds.bluetooth.AudioLink
import io.github.micheledg.openbuds.bluetooth.BudsConnection
import io.github.micheledg.openbuds.bluetooth.Earbuds
import io.github.micheledg.openbuds.bluetooth.LinkChange
import io.github.micheledg.openbuds.model.CallTransparency
import io.github.micheledg.openbuds.model.CaseResume
import io.github.micheledg.openbuds.model.ControlLiveness
import io.github.micheledg.openbuds.model.ControlSession
import io.github.micheledg.openbuds.model.DevicePresence
import io.github.micheledg.openbuds.model.RefreshGate
import io.github.micheledg.openbuds.protocol.AudioSwitch import io.github.micheledg.openbuds.protocol.Command
import io.github.micheledg.openbuds.protocol.Direction
import io.github.micheledg.openbuds.protocol.ListeningMode
import io.github.micheledg.openbuds.protocol.Packet
import io.github.micheledg.openbuds.protocol.SoundModes
import io.github.micheledg.openbuds.protocol.WritePolicy
import io.github.micheledg.openbuds.protocol.DeviceProfile
import io.github.micheledg.openbuds.protocol.FindTarget
import io.github.micheledg.openbuds.protocol.Multipoint
import io.github.micheledg.openbuds.protocol.MultipointState
import io.github.micheledg.openbuds.protocol.SettingsWrite
import io.github.micheledg.openbuds.protocol.settingsWritesEnabled
import io.github.micheledg.openbuds.protocol.allowsChange
import io.github.micheledg.openbuds.protocol.SupportStatus
import io.github.micheledg.openbuds.protocol.wearingDetectionPacket
import io.github.micheledg.openbuds.protocol.wearingDetectionQueryPacket
import io.github.micheledg.openbuds.settings.AppSettings
import io.github.micheledg.openbuds.ui.ConnectSheetActivity
import io.github.micheledg.openbuds.widget.BudsWidgets
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@SuppressLint("StaticFieldLeak") // Holds the application context only.
object BudsController {
    private const val TAG = "OpenBuds"

    private lateinit var app: Context
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var connection: BudsConnection? = null

    /** Counts channel opens; a [disconnect] makes the one still running stale. */
    private var attempt = 0

    /** One writer, so packets leave in the order they were asked for, a last one before the close. */
    private val writer = Dispatchers.IO.limitedParallelism(1)
    private val freshness = RefreshGate()
    private var screenReceiver: BroadcastReceiver? = null
    private var refreshJob: Job? = null
    private var callJob: Job? = null
    /** The earbuds' audio link just came up here: the connect sheet shows with the first state read. */
    private var sheetDue = false
    private val calls = CallTransparency()
    private var audioListener: AudioManager.OnModeChangedListener? = null
    private const val RESUME_TAG = "OpenBuds/resume"
    private val caseResume = CaseResume().apply { onNote = { Log.i(RESUME_TAG, it) } }
    private var playbackCallback: AudioManager.AudioPlaybackCallback? = null
    private var playbackJob: Job? = null
    private var shownPresence: DevicePresence? = null
    private var devicesJob: Job? = null
    private var findJob: Job? = null
    /**
     * Who holds the earbuds' one control channel, and when this phone takes it or lets it go:
     * adr/0019-control-handover-between-devices.md. No automatic retries.
     */
    private val session = ControlSession()
    private var tickJob: Job? = null
    private var claimJob: Job? = null
    /** Actions that need the channel, run once it is open and the state is read. */
    private val pendingActions = mutableListOf<() -> Unit>()
    private var freshState = false
    private var uiCount = 0
    private var otherDeviceName: String? = null
    /** True while the channel is opening. */
    @Volatile var opening = false
        private set
    /** Every send must be answered; silence means the controls are lost. */
    private val liveness = ControlLiveness()
    private var livenessJob: Job? = null
    private var device: BluetoothDevice? = null

    /** True while the companion presence service is bound, so no foreground service is needed. */
    @Volatile var presenceBound = false

    val isOpen: Boolean get() = connection != null

    fun init(context: Context) {
        if (::app.isInitialized) return
        app = context.applicationContext
        AppSettings.init(app)
        UntestedControls.load(app)
        StatusNotifier.createChannels(app)
        scope.launch {
            var previous = BudsRepository.snapshot.value
            BudsRepository.snapshot.collect { snapshot ->
                StatusNotifier.update(app, previous, snapshot)
                previous = snapshot
                BudsWidgets.refreshAll(app)
                snapshot.state?.listeningMode?.let(calls::onModeReported)
                presenceChanged(DevicePresence.of(snapshot))
                maybeShowConnectSheet(snapshot)
            }
        }
        // Every screen follows the audio link at once, whoever brought it up or down: a Connect
        // whose first attempt failed while the link was still coming up ends as Connected.
        AudioLink.watchLink(app, matches = Earbuds::looksSupported) { linked, change -> scope.launch { linkChanged(linked, change) } }
        scope.launch {
            AppSettings.settings.map { it.transparencyDuringCalls }.distinctUntilChanged().collect { watchCalls(it && device != null) }
        }
        scope.launch {
            AppSettings.settings.map { it.resumeFromCase }.distinctUntilChanged().collect { watchPlayback(it && device != null) }
        }
        scope.launch {
            AppSettings.settings.map { it.liveUpdates }.distinctUntilChanged().collect {
                StatusNotifier.update(app, BudsRepository.snapshot.value, BudsRepository.snapshot.value)
            }
        }
    }

    /**
     * The tile is listening: the shade is open (a normal tile listens only then; an active tile
     * would not hear the shade open at all). Someone looks at the earbuds, so the tile counts as
     * a visible screen: the controls are taken when free and the state is read from the earbuds
     * (adr/0021-tile-reads-the-earbuds-when-the-shade-opens.md).
     */
    fun tileLookStarted(context: Context) {
        Log.i(TAG, "shade open: reading the earbuds")
        uiVisible(context, true)
        refreshIfStale()
    }

    /** The shade closed after [tileLookStarted]. */
    fun tileLookEnded(context: Context) = uiVisible(context, false)

    fun hasBluetoothPermission(context: Context) =
        ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    private fun now() = SystemClock.elapsedRealtime()

    /**
     * The user's Connect, Refresh or "Take control here", from any surface: takes the
     * controls (once; no retries) or reads the state again when they are here.
     */
    fun connectOrRefresh(context: Context) {
        init(context)
        scope.launch {
            if (connection != null) requestState()
            apply(session.userAction(now()))
        }
    }

    private fun linkChanged(linked: BluetoothDevice, change: LinkChange) {
        when (change) {
            LinkChange.Up -> {
                sheetDue = true
                apply(session.linkUp(now()))
            }
            LinkChange.Down -> {
                AudioLink.init(app)
                // One profile can drop while the other stays; the channel's own close covers an open channel.
                if (connection == null && !opening && !AudioLink.isUp(linked)) disconnect()
            }
        }
    }

    /** The earbuds' audio link came up here: take the controls for a moment to read the state. */
    fun linkUp(context: Context) {
        init(context)
        scope.launch {
            sheetDue = true
            apply(session.linkUp(now()))
        }
    }

    /**
     * The app screen or the connect sheet is visible. The controls stay on this phone while
     * one is, and go a moment after the last one stops, so another device can take them.
     */
    fun uiVisible(context: Context, visible: Boolean) {
        init(context)
        uiCount = (uiCount + if (visible) 1 else -1).coerceAtLeast(0)
        when {
            visible && uiCount == 1 -> {
                showPairedProfile()
                apply(session.uiOpened(now()))
            }
            visible -> refreshIfStale()
            uiCount == 0 -> {
                session.uiClosed(now())
                scheduleTick()
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun showPairedProfile() {
        if (!hasBluetoothPermission(app) || BudsRepository.snapshot.value.profile != null) return
        val adapter = app.getSystemService(BluetoothManager::class.java)?.adapter ?: return
        Earbuds.bondedCandidates(adapter).firstOrNull()?.let { BudsRepository.setProfile(Earbuds.profile(it)) }
    }

    /** A call or recording (with Transparency during calls on): the controls stay while it lasts. */
    private fun callHold(active: Boolean) {
        session.callChanged(active, now())
        scheduleTick()
    }

    /** Runs [action] with the channel open and the state read; takes the channel first when it is not here. */
    private fun whenControlled(action: () -> Unit) {
        scope.launch {
            if (connection != null && freshState) {
                action()
            } else {
                pendingActions += action
            }
            apply(session.userAction(now()))
        }
    }

    private fun runPendingActions() {
        if (connection == null || !freshState || pendingActions.isEmpty()) return
        val actions = pendingActions.toList()
        pendingActions.clear()
        actions.forEach { it() }
    }

    private fun apply(effect: ControlSession.Effect?) {
        when (effect) {
            ControlSession.Effect.Open -> claim()
            ControlSession.Effect.Close -> release()
            null -> Unit
        }
        publishControl()
        scheduleTick()
    }

    /**
     * Opens the channel for the session's claim. An automatic claim needs the audio link up
     * here (opening the app never connects the earbuds by itself); the user's may connect them.
     */
    @SuppressLint("MissingPermission")
    private fun claim() {
        claimJob?.cancel()
        claimJob = scope.launch {
            if (connection != null) {
                apply(session.opened())
                return@launch
            }
            if (!hasBluetoothPermission(app)) {
                notClaimed()
                if (session.userClaim) BudsRepository.setStatus(LinkStatus.Failed, app.getString(R.string.error_permission))
                return@launch
            }
            val adapter = app.getSystemService(BluetoothManager::class.java).adapter
            val candidate = Earbuds.bondedCandidates(adapter).firstOrNull()
            if (candidate == null) {
                notClaimed()
                if (session.userClaim) BudsRepository.setStatus(LinkStatus.Failed, app.getString(R.string.error_not_paired))
                return@launch
            }
            AudioLink.init(app)
            AudioLink.awaitReady(1_000)
            val linked = AudioLink.isUp(candidate)
            if (linked) linkedTo(candidate)
            if (!linked && !session.userClaim) {
                notClaimed()
                return@launch
            }
            when {
                presenceBound || uiCount > 0 -> connect()
                // Refused from the background (the screen closed meanwhile): no claim is left
                // hanging, and calls and playback stay known; the next trigger tries again.
                !BudsService.start(app) -> {
                    session.notStarted()
                    pendingActions.clear()
                    publishControl()
                }
            }
        }
    }

    private fun notClaimed() {
        session.linkDown()
        pendingActions.clear()
        publishControl()
    }

    /** The audio link is up with [linked]: watch calls and playback, which decide how long the controls stay. */
    private fun linkedTo(linked: BluetoothDevice) {
        if (device != null) return
        device = linked
        AudioLink.watchBattery(app, matches = Earbuds::looksSupported) { _, level -> BudsRepository.setAudioBattery(level) }
        if (BudsRepository.snapshot.value.status == LinkStatus.Disconnected) BudsRepository.setStatus(LinkStatus.Connected)
        watchCalls(AppSettings.settings.value.transparencyDuringCalls)
        watchPlayback(AppSettings.settings.value.resumeFromCase)
    }

    private fun scheduleTick() {
        tickJob?.cancel()
        val at = session.nextTick(now()) ?: return
        tickJob = scope.launch {
            delay((at - now()).coerceAtLeast(1))
            apply(session.tick(now()))
        }
    }

    private fun publishControl() {
        BudsRepository.setControl(
            otherDevice = otherDeviceName,
            taking = session.takingControl,
            stillElsewhere = session.refusedAfterUserAsked,
            here = connection != null && session.control == ControlSession.Control.Held,
            handedOff = session.handedOff,
        )
    }

    /**
     * Lets the channel go so another device can take it. The last state read stays and the
     * status stays Connected: the controls are free.
     */
    private fun release() {
        if (connection == null) return
        Log.i(TAG, "releasing the control channel")
        closeAfterFindStop()
    }

    /** Closes the channel, letting a find sound's stop be written first. */
    private fun closeAfterFindStop() {
        val finding = BudsRepository.snapshot.value.finding != null
        stopFinding()
        closeChannel(afterWrites = finding)
    }

    /** The service that hosted the channel went away: close it without blaming another device. */
    fun hostGone() {
        if (connection == null) return
        closeAfterFindStop()
        session.linkDown()
        publishControl()
    }

    /** Opens the control channel now; called for a claim, from here or from the hosting service. */
    @SuppressLint("MissingPermission")
    fun connect(): Boolean {
        if (connection != null || opening) return true
        if (!hasBluetoothPermission(app)) {
            BudsRepository.setStatus(LinkStatus.Failed, app.getString(R.string.error_permission))
            return false
        }
        val adapter = app.getSystemService(BluetoothManager::class.java).adapter
        val device: BluetoothDevice = Earbuds.bondedCandidates(adapter).firstOrNull() ?: run {
            BudsRepository.setStatus(LinkStatus.Failed, app.getString(R.string.error_not_paired))
            return false
        }
        AudioLink.init(app)
        opening = true
        // Keep the screen steady while the open runs: Connecting only when there is nothing else to show.
        val shown = BudsRepository.snapshot.value
        if (shown.status == LinkStatus.Disconnected || shown.status == LinkStatus.Failed || shown.state == null && shown.status != LinkStatus.AudioOnly) {
            BudsRepository.setStatus(LinkStatus.Connecting)
        }
        BudsRepository.setProfile(Earbuds.profile(device))
        val mine = ++attempt
        lateinit var conn: BudsConnection
        conn = BudsConnection(
            device,
            profile = ::connectedProfile,
            onPacket = { packet ->
                scope.launch {
                    // Read before the channel closed: it must not bring the state back.
                    if (connection !== conn) return@launch
                    liveness.received()
                    if (packet.command == Command.WearUpdate || packet.command == Command.TwsUpdate) {
                        val body = packet.body.joinToString(" ") { "%02x".format(it.toInt() and 0xff) }
                        caseResume.budSignal(SystemClock.elapsedRealtime(), "${packet.command} [$body]")
                    }
                    // A bud went in or out of an ear: stop the find sound.
                    if (packet.command == Command.WearUpdate) stopFinding()
                    // A device connected or left, or a connect/disconnect was acknowledged: read the list.
                    if (packet.command.group == 0x0B && (packet.body.isEmpty() || packet.command.isWrite)) scheduleDevicesRefresh(1_000)
                    if (!BudsRepository.apply(packet)) scheduleRefresh()
                    if (packet.command.group == 0x0B) noteOtherDevice()
                    if (packet.command == Command.RequestState) {
                        freshState = true
                        askWearingDetectionIfMissing()
                        runPendingActions()
                    }
                }
            },
            onClosed = { error ->
                Log.i(TAG, "control channel closed", error)
                scope.launch { if (connection === conn) channelEnded() }
            },
            onSent = { scope.launch { if (connection === conn) watchAnswer() } },
        )
        scope.launch {
            try {
                withContext(Dispatchers.IO) { conn.open() }
                // The link dropped while this ran: the channel is nobody's.
                if (mine != attempt) return@launch conn.close()
                Log.i(TAG, "control channel open")
                liveness.received()
                connection = conn
                opening = false
                freshState = false
                val givenAway = session.opened()
                linkedTo(device)
                BudsRepository.isHost = hostMatcher(adapter)
                BudsRepository.setStatus(LinkStatus.Connected)
                publishControl()
                scheduleDevicesRefresh(1_000)
                freshness.reset()
                requestState()
                watchScreen(true)
                scheduleTick()
                // Given away while the open ran: let go at once.
                givenAway?.let(::apply)
            } catch (e: Exception) {
                if (mine != attempt) return@launch conn.close()
                opening = false
                Log.i(TAG, "control channel not opened: ${e.message}")
                pendingActions.clear()
                if (AudioLink.isUp(device)) {
                    // Another device holds the one control channel. No retry: the next try is
                    // the user's, or the app screen opening again.
                    linkedTo(device)
                    session.refused()
                    BudsRepository.clearState()
                    BudsRepository.setAudioBattery(AudioLink.batteryLevel(device))
                    BudsRepository.setStatus(LinkStatus.AudioOnly)
                } else {
                    session.linkDown()
                    BudsRepository.setStatus(LinkStatus.Failed, app.getString(R.string.error_connect))
                }
                publishControl()
            }
        }
        return true
    }

    /** Remembers the one other connected device, for "controls on <name>". */
    private fun noteOtherDevice() {
        val devices = BudsRepository.snapshot.value.devices
        if (!devices.hostKnown) return
        val others = devices.devices.filter { it.isConnected && !it.isHost }
        otherDeviceName = others.singleOrNull()?.name?.takeIf { it.isNotEmpty() }
        publishControl()
    }

    /** The control channel closed or stopped answering: audio only if the earbuds still play here, else disconnected. */
    private fun channelEnded() {
        val ended = device
        val audioUp = ended?.let(AudioLink::isUp) == true
        if (ended == null || !audioUp) {
            disconnect()
            return
        }
        Log.i(TAG, "control channel lost")
        // Another device has the controls now, or the channel dropped: no reopen.
        closeChannel()
        session.lost()
        BudsRepository.clearDevices()
        pendingActions.clear()
        BudsRepository.clearState()
        BudsRepository.setAudioBattery(AudioLink.batteryLevel(ended))
        BudsRepository.setStatus(LinkStatus.AudioOnly)
        publishControl()
        scheduleTick()
    }

    /** Stops everything that runs only while the channel is open; the link-level watchers stay. */
    private fun closeChannel(afterWrites: Boolean = false) {
        livenessJob?.cancel()
        liveness.received()
        refreshJob?.cancel()
        devicesJob?.cancel()
        findJob?.cancel()
        BudsRepository.setFinding(null)
        watchScreen(false)
        connection?.let { old ->
            if (afterWrites) {
                scope.launch(writer) { old.close() }
                // A write that hangs must not keep the channel.
                scope.launch(Dispatchers.IO) {
                    delay(1_000)
                    old.close()
                }
            } else {
                old.close()
            }
        }
        connection = null
        freshState = false
        publishControl()
    }

    /** A packet went out: if nothing comes back in time, the controls are lost. */
    private fun watchAnswer() {
        liveness.sent(SystemClock.elapsedRealtime())
        if (livenessJob?.isActive == true) return
        livenessJob = scope.launch {
            while (true) {
                val since = liveness.waitingSinceMs ?: return@launch
                delay((since + liveness.timeoutMs - SystemClock.elapsedRealtime()).coerceAtLeast(1))
                if (liveness.isLost(SystemClock.elapsedRealtime())) {
                    Log.i(TAG, "the earbuds stopped answering: controls lost")
                    // No automatic reopen: another device may hold the controls. The user reconnects them.
                    channelEnded()
                    return@launch
                }
            }
        }
    }

    /** The earbuds' link is down: no channel, nothing held, Not connected. */
    fun disconnect() {
        claimJob?.cancel()
        tickJob?.cancel()
        opening = false
        attempt++
        closeChannel()
        BudsRepository.clearDevices()
        session.linkDown()
        pendingActions.clear()
        BudsRepository.setAudioBattery(null)
        watchCalls(false)
        watchPlayback(false)
        if (BudsRepository.snapshot.value.status != LinkStatus.Failed) BudsRepository.setStatus(LinkStatus.Disconnected)
        device = null
        publishControl()
    }

    fun refresh() = requestState()

    /** Someone is looking (screen on, app, tile): read the state unless it was read moments ago. */
    fun refreshIfStale() {
        if (connection != null && freshness.isStale(SystemClock.elapsedRealtime())) requestState()
    }

    fun setMode(mode: ListeningMode) = whenControlled { setSoundModes { it.withMode(mode) } }

    fun setLevel(level: Int) {
        if (level !in 1..5) return
        // The earbuds only apply the level in noise cancelling mode.
        whenControlled { setSoundModes { if (it.mode == ListeningMode.NoiseCanceling) it.withNoiseCancelingLevel(level) else it } }
    }

    fun cycleMode() {
        val behaviour = AppSettings.settings.value.tileBehaviour
        whenControlled { setSoundModes { it.withMode(behaviour.next(it.mode, connectedProfile().listeningModes)) } }
    }

    /**
     * "Pause when removed", the earbuds' own setting. Does nothing until the write policy
     * allows it. The switch follows the state read back afterwards, so a change made from
     * another device shows too.
     */
    fun setWearingDetection(enabled: Boolean) {
        if (!hasControls) return whenControlled { setWearingDetection(enabled) }
        val conn = connection ?: return
        val state = BudsRepository.snapshot.value.state
        if (!WritePolicy.canSetWearingDetection(state) || state?.wearingDetection == enabled) return
        scope.launch(writer) {
            try {
                conn.send(WritePolicy.wearingDetectionPacket(enabled))
            } catch (e: Exception) {
                Log.w(TAG, "wearing detection command failed", e)
            }
        }
        scheduleRefresh()
    }

    /** A Liberty Buds 2 state without entry 27: ask for the setting on its own (41 08 08). */
    private fun askWearingDetectionIfMissing() {
        val conn = connection ?: return
        val snapshot = BudsRepository.snapshot.value
        if (snapshot.profile?.support != SupportStatus.Verified || snapshot.state == null || snapshot.state.wearingDetection != null) return
        scope.launch(writer) {
            try {
                conn.send(WritePolicy.wearingDetectionQueryPacket())
            } catch (e: Exception) {
                Log.w(TAG, "wearing detection query failed", e)
            }
        }
    }

    // Earbud settings, devices and find earbuds (adr/0012-earbud-settings-beyond-listening-mode.md).

    /**
     * A verified model, connected, with settings writes enabled. True while the controls are free
     * too: an action takes them first.
     */
    val canChangeSettings: Boolean
        get() = canChangeSettings(BudsRepository.snapshot.value)

    /** The same, from a snapshot, so a screen follows it without a stale read. */
    fun canChangeSettings(snapshot: BudsSnapshot): Boolean =
        snapshot.status == LinkStatus.Connected && (snapshot.profile ?: DeviceProfile.unknown()).support == SupportStatus.Verified &&
            WritePolicy.settingsWritesEnabled

    /** The channel is open here and the state has been read since. */
    private val hasControls: Boolean get() = connection != null && freshState

    /**
     * "Give controls to <device>": lets the channel go at once and keeps it away until the user
     * acts here. The other device takes it when OpenBuds is opened or used there; the earbuds
     * cannot hand it over themselves.
     */
    fun giveControl() {
        scope.launch {
            Log.i(TAG, "controls given to the other device")
            apply(session.handOff(now()))
        }
    }

    private fun send(packet: Packet, what: String) {
        val conn = connection ?: return
        scope.launch(writer) {
            try {
                conn.send(packet)
            } catch (e: Exception) {
                Log.w(TAG, "$what failed", e)
            }
        }
    }

    /** Sends one setting; the controls follow the state read back afterwards. Game mode may restart the link. */
    fun apply(write: SettingsWrite) {
        if (!hasControls) return whenControlled { apply(write) }
        if (!canChangeSettings) return
        send(write.packet(), "settings write")
        scheduleRefresh()
    }

    /**
     * Connects or disconnects one remembered device. Never this phone, and no disconnect at all
     * while this phone's own entry cannot be told apart.
     */
    fun setDevice(entry: MultipointState.Entry, connected: Boolean) {
        if (!hasControls) return whenControlled { setDevice(entry, connected) }
        val devices = BudsRepository.snapshot.value.devices
        if (!canChangeSettings || entry.isHost || entry.isConnected == connected) return
        if (!connected && !devices.hostKnown) return
        val current = devices.devices.firstOrNull { it.address.contentEquals(entry.address) } ?: return
        send((if (connected) SettingsWrite.Connect(current.address) else SettingsWrite.Disconnect(current.address)).packet(), "device switch")
        // No acknowledgement comes for a disconnect: read the list again.
        scheduleDevicesRefresh(3_000, 8_000)
    }

    // Switch audio and disconnect this phone: adr/0014-switch-audio-and-disconnect-this-device.md

    /** Pauses here, then runs the switch sequence towards [target]. */
    fun switchAudio(target: MultipointState.Entry) {
        val devices = BudsRepository.snapshot.value.devices
        val method = AudioSwitch.effectiveMethod ?: return
        if (!canChangeSettings || AudioSwitch.target(devices)?.address?.contentEquals(target.address) != true) return
        val host = devices.devices.firstOrNull { it.isHost } ?: return
        if (host.isPlaying || MediaPauser.isPlaying(app)) MediaPauser.pauseForSwitch(app)
        scope.launch {
            for (step in AudioSwitch.steps(method, host.address, target.address)) {
                when (step) {
                    is AudioSwitch.Step.Send -> send(step.write.packet(), "audio switch")
                    is AudioSwitch.Step.Wait -> delay(step.millis)
                    // Android has no public call that closes the phone's own link.
                    AudioSwitch.Step.CloseHostLink -> return@launch
                    AudioSwitch.Step.ReopenHostLink -> connectOrRefresh(app)
                }
                delay(300)
            }
            scheduleDevicesRefresh(2_000, 6_000)
        }
    }

    /**
     * Disconnects this phone through the earbuds (0b 81 with its own entry). Returns false when the
     * entry cannot be told apart; the caller then opens the Bluetooth settings.
     */
    fun disconnectThisPhone(): Boolean {
        val host = BudsRepository.snapshot.value.devices.devices.firstOrNull { it.isHost }
        if (!canChangeSettings || host == null) return false
        stopFinding()
        send(SettingsWrite.Disconnect(host.address).packet(), "disconnect this phone")
        return true
    }

    fun requestDevices() {
        if (connection == null || connectedProfile().support != SupportStatus.Verified) return
        send(Packet(Direction.Outbound, Multipoint.ACTIVE_SOURCE), "active device read")
        send(Packet(Direction.Outbound, Multipoint.LIST), "device list read")
    }

    private fun scheduleDevicesRefresh(vararg delaysMs: Long) {
        devicesJob?.cancel()
        devicesJob = scope.launch {
            var elapsed = 0L
            for (d in delaysMs) {
                delay(d - elapsed)
                elapsed = d
                requestDevices()
            }
        }
    }

    /**
     * Apps cannot read this phone's Bluetooth address, so its entry is matched by the adapter's
     * name; with no match no disconnect is offered.
     */
    @SuppressLint("MissingPermission")
    private fun hostMatcher(adapter: android.bluetooth.BluetoothAdapter): (ByteArray, String) -> Boolean {
        val name = try { adapter.name } catch (e: SecurityException) { null }
        return { _, deviceName -> name != null && name.isNotEmpty() && deviceName == name }
    }

    /** Plays the find sound until [stopFinding], a bud goes in an ear, or a minute passes. */
    fun startFinding(target: FindTarget) {
        if (!hasControls) return whenControlled { startFinding(target) }
        if (!canChangeSettings || !(target.left || target.right)) return
        findJob?.cancel()
        BudsRepository.setFinding(target)
        findJob = scope.launch {
            val start = SystemClock.elapsedRealtime()
            while (SystemClock.elapsedRealtime() - start < FindTarget.MAX_DURATION_MS) {
                send(target.write.packet(), "find earbuds")
                delay(FindTarget.REPEAT_INTERVAL_MS)
            }
            stopFinding()
        }
    }

    fun stopFinding() {
        if (BudsRepository.snapshot.value.finding == null) return
        findJob?.cancel()
        findJob = null
        BudsRepository.setFinding(null)
        send(FindTarget.STOP.packet(), "find earbuds stop")
    }

    fun connectedProfile(): DeviceProfile = BudsRepository.snapshot.value.profile ?: DeviceProfile.unknown()

    /**
     * No polling. The earbuds push mode and battery changes but not every
     * change (case charging, for one), so the state is read again when the
     * screen turns on, which is when someone could see it.
     */
    private fun watchScreen(on: Boolean) {
        screenReceiver?.let { app.unregisterReceiver(it) }
        screenReceiver = null
        if (!on) return
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = refreshIfStale()
        }
        ContextCompat.registerReceiver(app, receiver, IntentFilter(Intent.ACTION_SCREEN_ON), ContextCompat.RECEIVER_NOT_EXPORTED)
        screenReceiver = receiver
    }

    private fun requestState() {
        val conn = connection ?: return
        freshness.requested(SystemClock.elapsedRealtime())
        scope.launch(writer) {
            try {
                conn.send(Packet(Direction.Outbound, Command.RequestState))
            } catch (e: Exception) {
                Log.w(TAG, "state request failed", e)
            }
        }
    }

    /** Reads the full state shortly, once, however many pushes ask for it. */
    private fun scheduleRefresh(delayMs: Long = 1_000) {
        refreshJob?.cancel()
        refreshJob = scope.launch {
            delay(delayMs)
            requestState()
        }
    }

    private fun setSoundModes(change: (SoundModes) -> SoundModes) {
        val conn = connection ?: return
        val current = BudsRepository.snapshot.value.state?.soundModes ?: return
        val target = change(current)
        if (!WritePolicy.allowsChange(current, target, connectedProfile())) return
        scope.launch(writer) {
            try {
                conn.send(target.setPacket())
            } catch (e: Exception) {
                Log.w(TAG, "sound modes command failed", e)
            }
        }
        // The earbuds push 06 01 on a mode change; read the state too, so a level change shows.
        scheduleRefresh()
    }

    // Transparency during calls and recordings (adr/0008-transparency-and-pause-while-the-microphone-is-in-use.md).

    private var inCallMode = false
    private var recording = false
    private var recordingCallback: AudioManager.AudioRecordingCallback? = null

    /** Sources an app uses to talk or dictate; the system's hotword listener is not one of them. */
    private val userSources = setOf(
        MediaRecorder.AudioSource.DEFAULT, MediaRecorder.AudioSource.MIC, MediaRecorder.AudioSource.CAMCORDER,
        MediaRecorder.AudioSource.VOICE_RECOGNITION, MediaRecorder.AudioSource.VOICE_COMMUNICATION,
        MediaRecorder.AudioSource.UNPROCESSED, MediaRecorder.AudioSource.VOICE_PERFORMANCE,
    )

    private fun watchCalls(enabled: Boolean) {
        val audio = app.getSystemService(AudioManager::class.java)
        audioListener?.let(audio::removeOnModeChangedListener)
        audioListener = null
        recordingCallback?.let(audio::unregisterAudioRecordingCallback)
        recordingCallback = null
        callJob?.cancel()
        if (calls.phase is CallTransparency.Phase.InCall || calls.phase is CallTransparency.Phase.CallEnding) MediaPauser.resume(app)
        calls.reset()
        BudsRepository.snapshot.value.state?.listeningMode?.let(calls::onModeReported)
        if (!enabled || device == null) return
        val listener = AudioManager.OnModeChangedListener { mode ->
            inCallMode = mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_IN_COMMUNICATION
            onCallAudio()
        }
        audio.addOnModeChangedListener(ContextCompat.getMainExecutor(app), listener)
        audioListener = listener
        val callback = object : AudioManager.AudioRecordingCallback() {
            override fun onRecordingConfigChanged(configs: MutableList<AudioRecordingConfiguration>) {
                recording = isRecording(configs)
                onCallAudio()
            }
        }
        audio.registerAudioRecordingCallback(callback, Handler(Looper.getMainLooper()))
        recordingCallback = callback
        inCallMode = audio.mode == AudioManager.MODE_IN_CALL || audio.mode == AudioManager.MODE_IN_COMMUNICATION
        recording = isRecording(audio.activeRecordingConfigurations)
        onCallAudio()
    }

    private fun isRecording(configs: List<AudioRecordingConfiguration>): Boolean =
        configs.any { !it.isClientSilenced && it.clientAudioSource in userSources }

    private fun onCallAudio() {
        callHold(inCallMode || recording)
        val pause = AppSettings.settings.value.pauseMediaOnMic
        perform(calls.onCallAudio(inCallMode || recording, SystemClock.elapsedRealtime(), MediaPauser.isPlaying(app), pause))
        scheduleCallTick()
    }

    private fun perform(action: CallTransparency.Action?) {
        action ?: return
        if (action.pauseMedia) MediaPauser.pause(app)
        action.mode?.let(::setMode)
        if (action.resumeMedia) MediaPauser.resume(app)
    }

    private fun scheduleCallTick() {
        callJob?.cancel()
        val deadline = calls.nextDeadline ?: return
        callJob = scope.launch {
            delay((deadline - SystemClock.elapsedRealtime()).coerceAtLeast(0))
            val pause = AppSettings.settings.value.pauseMediaOnMic
            perform(calls.tick(SystemClock.elapsedRealtime(), MediaPauser.isPlaying(app), pause))
        }
    }

    // Resume when the removed bud goes into the case (docs/design/resume-from-case.md).

    /** Follows media playback while connected, so a pause by a bud leaving the ear is seen. */
    private fun watchPlayback(enabled: Boolean) {
        val audio = app.getSystemService(AudioManager::class.java)
        playbackCallback?.let(audio::unregisterAudioPlaybackCallback)
        playbackCallback = null
        playbackJob?.cancel()
        caseResume.reset(if (enabled) "watching playback again" else "not watching playback")
        if (!enabled) session.playbackChanged(false, now())
        if (!enabled || device == null) return
        val callback = object : AudioManager.AudioPlaybackCallback() {
            override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>) = samplePlayback()
        }
        audio.registerAudioPlaybackCallback(callback, Handler(Looper.getMainLooper()))
        playbackCallback = callback
        samplePlayback()
    }

    /** Reads whether music plays now and again shortly after, as a stream winds down after a pause. */
    private fun samplePlayback() {
        samplePlaybackOnce()
        playbackJob?.cancel()
        playbackJob = scope.launch {
            delay(700)
            samplePlaybackOnce()
        }
    }

    /** Playback here keeps the controls (Resume playback needs the bud signals) and a minute after it stops. */
    private fun samplePlaybackOnce() {
        val playing = MediaPauser.isPlaying(app)
        caseResume.playback(playing, SystemClock.elapsedRealtime())
        session.playbackChanged(playing, now())
        scheduleTick()
    }

    private fun presenceChanged(presence: DevicePresence) {
        if (presence == shownPresence) return
        shownPresence = presence
        if (!caseResume.presence(presence, SystemClock.elapsedRealtime())) return
        when {
            !AppSettings.settings.value.resumeFromCase -> Log.i(RESUME_TAG, "not resumed: Resume playback is off in Settings")
            calls.phase != CallTransparency.Phase.Idle -> Log.i(RESUME_TAG, "not resumed: a call or recording is in progress")
            MediaPauser.isPlaying(app) -> Log.i(RESUME_TAG, "not resumed: media is playing")
            else -> MediaPauser.playPausedSession(app)
        }
    }

    // The connect sheet: once per connection of the earbuds, when the first state arrives.

    private fun maybeShowConnectSheet(snapshot: BudsSnapshot) {
        // Only for a connection of the earbuds, never for a later reopen of the controls (a look at the shade).
        if (!sheetDue || !DevicePresence.of(snapshot).isConnected) return
        sheetDue = false
        // Not over a screen of ours (the app, the quick view, the open shade): it shows the same.
        if (!AppSettings.settings.value.connectSheet || uiCount > 0) return
        // Only a companion app may start an activity from the background; without the
        // association Android blocks this launch and the sheet is simply skipped.
        if (!presenceBound) return
        try {
            app.startActivity(Intent(app, ConnectSheetActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {
            Log.w(TAG, "could not show the connect sheet", e)
        }
    }
}
