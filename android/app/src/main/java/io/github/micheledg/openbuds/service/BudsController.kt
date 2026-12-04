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
import android.content.ComponentName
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
import android.service.quicksettings.TileService
import android.util.Log
import androidx.core.content.ContextCompat
import io.github.micheledg.openbuds.R
import io.github.micheledg.openbuds.bluetooth.AudioLink
import io.github.micheledg.openbuds.bluetooth.BudsConnection
import io.github.micheledg.openbuds.bluetooth.Earbuds
import io.github.micheledg.openbuds.model.CallTransparency
import io.github.micheledg.openbuds.model.CaseResume
import io.github.micheledg.openbuds.model.ControlLiveness
import io.github.micheledg.openbuds.model.ControlRecovery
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
import io.github.micheledg.openbuds.tile.ListeningModeTileService
import io.github.micheledg.openbuds.ui.ConnectSheetActivity
import io.github.micheledg.openbuds.ui.MainActivity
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
    private val freshness = RefreshGate()
    private var screenReceiver: BroadcastReceiver? = null
    private var refreshJob: Job? = null
    private var callJob: Job? = null
    private var sheetShown = false
    private val calls = CallTransparency()
    private var audioListener: AudioManager.OnModeChangedListener? = null
    private const val RESUME_TAG = "OpenBuds/resume"
    private val caseResume = CaseResume().apply { onNote = { Log.i(RESUME_TAG, it) } }
    private var playbackCallback: AudioManager.AudioPlaybackCallback? = null
    private var playbackJob: Job? = null
    private var shownPresence: DevicePresence? = null
    private var devicesJob: Job? = null
    private var findJob: Job? = null
    /** Bounds the automatic reopens of the control channel; the app never drops the Bluetooth link itself. */
    private val recovery = ControlRecovery()
    private var retryJob: Job? = null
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
                TileService.requestListeningState(app, ComponentName(app, ListeningModeTileService::class.java))
                BudsWidgets.refreshAll(app)
                snapshot.state?.listeningMode?.let(calls::onModeReported)
                presenceChanged(DevicePresence.of(snapshot))
                maybeShowConnectSheet(snapshot)
            }
        }
        scope.launch {
            AppSettings.settings.map { it.transparencyDuringCalls }.distinctUntilChanged().collect { watchCalls(it && isOpen) }
        }
        scope.launch {
            AppSettings.settings.map { it.resumeFromCase }.distinctUntilChanged().collect { watchPlayback(it && isOpen) }
        }
        scope.launch {
            AppSettings.settings.map { it.liveUpdates }.distinctUntilChanged().collect {
                StatusNotifier.update(app, BudsRepository.snapshot.value, BudsRepository.snapshot.value)
            }
        }
    }

    fun hasBluetoothPermission(context: Context) =
        ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    /**
     * Connects or refreshes from any surface. Without a bound presence service
     * the foreground service hosts the connection. [byUser] is false only for
     * the automatic connect when the earbuds' link comes up.
     */
    fun connectOrRefresh(context: Context, byUser: Boolean = true) {
        init(context)
        if (byUser) recovery.userRequested()
        when {
            connection != null -> requestState()
            presenceBound -> connect()
            else -> BudsService.start(context)
        }
    }

    @SuppressLint("MissingPermission")
    fun connect(): Boolean {
        if (connection != null || BudsRepository.snapshot.value.status == LinkStatus.Connecting) return true
        if (!hasBluetoothPermission(app)) {
            BudsRepository.setStatus(LinkStatus.Failed, app.getString(R.string.error_permission))
            return false
        }
        val adapter = app.getSystemService(BluetoothManager::class.java).adapter
        val device: BluetoothDevice = Earbuds.bondedCandidates(adapter).firstOrNull() ?: run {
            BudsRepository.setStatus(LinkStatus.Failed, app.getString(R.string.error_not_paired))
            return false
        }
        retryJob?.cancel()
        AudioLink.init(app)
        AudioLink.watchBattery(app, matches = Earbuds::looksSupported) { _, level -> BudsRepository.setAudioBattery(level) }
        this.device = device
        BudsRepository.setStatus(LinkStatus.Connecting)
        BudsRepository.setProfile(Earbuds.profile(device))
        sheetShown = false
        lateinit var conn: BudsConnection
        conn = BudsConnection(
            device,
            profile = ::connectedProfile,
            onPacket = { packet ->
                scope.launch {
                    if (connection === conn) liveness.received()
                    if (packet.command == Command.WearUpdate || packet.command == Command.TwsUpdate) {
                        val body = packet.body.joinToString(" ") { "%02x".format(it.toInt() and 0xff) }
                        caseResume.budSignal(SystemClock.elapsedRealtime(), "${packet.command} [$body]")
                    }
                    // A bud went in or out of an ear: stop the find sound.
                    if (packet.command == Command.WearUpdate) stopFinding()
                    // A device connected or left, or a connect/disconnect was acknowledged: read the list.
                    if (packet.command.group == 0x0B && (packet.body.isEmpty() || packet.command.isWrite)) scheduleDevicesRefresh(1_000)
                    if (!BudsRepository.apply(packet)) scheduleRefresh()
                    if (packet.command == Command.RequestState) askWearingDetectionIfMissing()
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
                liveness.received()
                connection = conn
                recovery.opened()
                BudsRepository.isHost = hostMatcher(adapter)
                BudsRepository.setStatus(LinkStatus.Connected)
                scheduleDevicesRefresh(1_000)
                freshness.reset()
                requestState()
                watchScreen(true)
                watchCalls(AppSettings.settings.value.transparencyDuringCalls)
                watchPlayback(AppSettings.settings.value.resumeFromCase)
            } catch (e: Exception) {
                Log.w(TAG, "could not open the control channel", e)
                if (AudioLink.isUp(device)) {
                    BudsRepository.setAudioBattery(AudioLink.batteryLevel(device))
                    BudsRepository.setStatus(LinkStatus.AudioOnly, app.getString(R.string.error_controls_lost))
                } else {
                    BudsRepository.setStatus(LinkStatus.Failed, app.getString(R.string.error_connect))
                }
                // Reopen only the control channel, a few times, while the presence
                // service keeps the app alive; then wait for the user.
                val wait = recovery.failed()
                if (wait != null && presenceBound) {
                    retryJob = scope.launch {
                        delay(wait)
                        if (connection == null) connect()
                    }
                }
            }
        }
        return true
    }

    /**
     * The app screen opened. Shows the paired model, and opens the controls when
     * the earbuds' audio is up here but nothing has tried yet (they connected
     * before the app ran). A screen that shows an error or audio only waits for
     * the user's Reconnect controls.
     */
    @SuppressLint("MissingPermission")
    fun onAppOpened() {
        if (!::app.isInitialized || !hasBluetoothPermission(app)) return
        val adapter = app.getSystemService(BluetoothManager::class.java)?.adapter ?: return
        val device = Earbuds.bondedCandidates(adapter).firstOrNull() ?: return
        if (BudsRepository.snapshot.value.profile == null) BudsRepository.setProfile(Earbuds.profile(device))
        if (connection != null) return
        AudioLink.init(app)
        scope.launch {
            AudioLink.awaitReady(1_000)
            if (connection == null && BudsRepository.snapshot.value.status == LinkStatus.Disconnected && AudioLink.isUp(device)) {
                connectOrRefresh(app, byUser = false)
            }
        }
    }

    /** The control channel closed: audio only if the earbuds still play here, else disconnected. */
    private fun channelEnded() {
        val ended = device
        val audioUp = ended?.let(AudioLink::isUp) == true
        disconnect()
        if (ended != null && audioUp) {
            BudsRepository.setAudioBattery(AudioLink.batteryLevel(ended))
            BudsRepository.setStatus(LinkStatus.AudioOnly, app.getString(R.string.error_controls_lost))
        }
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

    fun disconnect() {
        livenessJob?.cancel()
        liveness.received()
        retryJob?.cancel()
        refreshJob?.cancel()
        devicesJob?.cancel()
        findJob?.cancel()
        BudsRepository.clearDevices()
        BudsRepository.setAudioBattery(null)
        watchScreen(false)
        watchCalls(false)
        watchPlayback(false)
        connection?.close()
        connection = null
        if (BudsRepository.snapshot.value.status != LinkStatus.Failed) BudsRepository.setStatus(LinkStatus.Disconnected)
        device = null
    }

    fun refresh() = requestState()

    /** Someone is looking (screen on, app, tile): read the state unless it was read moments ago. */
    fun refreshIfStale() {
        if (connection != null && freshness.isStale(SystemClock.elapsedRealtime())) requestState()
    }

    fun setMode(mode: ListeningMode) = setSoundModes { it.withMode(mode) }

    fun setLevel(level: Int) {
        if (level !in 1..5) return
        // The earbuds only apply the level in noise cancelling mode.
        setSoundModes { if (it.mode == ListeningMode.NoiseCanceling) it.withNoiseCancelingLevel(level) else it }
    }

    fun cycleMode() {
        val behaviour = AppSettings.settings.value.tileBehaviour
        setSoundModes { it.withMode(behaviour.next(it.mode, connectedProfile().listeningModes)) }
    }

    /**
     * "Pause when removed", the earbuds' own setting. Does nothing until the write policy
     * allows it. The switch follows the state read back afterwards, so a change made from
     * another device shows too.
     */
    fun setWearingDetection(enabled: Boolean) {
        val conn = connection ?: return
        val state = BudsRepository.snapshot.value.state
        if (!WritePolicy.canSetWearingDetection(state) || state?.wearingDetection == enabled) return
        scope.launch(Dispatchers.IO) {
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
        scope.launch(Dispatchers.IO) {
            try {
                conn.send(WritePolicy.wearingDetectionQueryPacket())
            } catch (e: Exception) {
                Log.w(TAG, "wearing detection query failed", e)
            }
        }
    }

    // Earbud settings, devices and find earbuds (adr/0012-earbud-settings-beyond-listening-mode.md).

    /** A verified model, connected, with settings writes enabled. */
    val canChangeSettings: Boolean
        get() = connection != null && connectedProfile().support == SupportStatus.Verified && WritePolicy.settingsWritesEnabled

    private fun send(packet: Packet, what: String) {
        val conn = connection ?: return
        scope.launch(Dispatchers.IO) {
            try {
                conn.send(packet)
            } catch (e: Exception) {
                Log.w(TAG, "$what failed", e)
            }
        }
    }

    /** Sends one setting; the controls follow the state read back afterwards. Game mode may restart the link. */
    fun apply(write: SettingsWrite) {
        if (!canChangeSettings) return
        send(write.packet(), "settings write")
        scheduleRefresh()
    }

    /**
     * Connects or disconnects one remembered device. Never this phone, and no disconnect at all
     * while this phone's own entry cannot be told apart.
     */
    fun setDevice(entry: MultipointState.Entry, connected: Boolean) {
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
        scope.launch(Dispatchers.IO) {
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
        scope.launch(Dispatchers.IO) {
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
        if (!enabled || connection == null) return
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
        if (!enabled || connection == null) return
        val callback = object : AudioManager.AudioPlaybackCallback() {
            override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>) = samplePlayback()
        }
        audio.registerAudioPlaybackCallback(callback, Handler(Looper.getMainLooper()))
        playbackCallback = callback
        samplePlayback()
    }

    /** Reads whether music plays now and again shortly after, as a stream winds down after a pause. */
    private fun samplePlayback() {
        caseResume.playback(MediaPauser.isPlaying(app), SystemClock.elapsedRealtime())
        playbackJob?.cancel()
        playbackJob = scope.launch {
            delay(700)
            caseResume.playback(MediaPauser.isPlaying(app), SystemClock.elapsedRealtime())
        }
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

    // The connect sheet: once per connection, when the first state arrives.

    private fun maybeShowConnectSheet(snapshot: BudsSnapshot) {
        if (sheetShown || !DevicePresence.of(snapshot).isConnected) return
        sheetShown = true
        if (!AppSettings.settings.value.connectSheet || MainActivity.isVisible) return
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
