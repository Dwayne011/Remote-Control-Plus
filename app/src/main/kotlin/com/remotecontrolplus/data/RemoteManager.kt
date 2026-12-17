package com.remotecontrolplus.data

import com.remotecontrolplus.core.Capabilities
import com.remotecontrolplus.core.ConnectionState
import com.remotecontrolplus.core.DeviceType
import com.remotecontrolplus.core.Diagnostics
import com.remotecontrolplus.core.Haptics
import com.remotecontrolplus.core.RemoteKey
import com.remotecontrolplus.core.TextFieldState
import com.remotecontrolplus.core.TvController
import com.remotecontrolplus.core.TvDevice
import com.remotecontrolplus.core.HoldableAssistant
import com.remotecontrolplus.core.HoldableKeys
import com.remotecontrolplus.core.VoiceCapable
import com.remotecontrolplus.core.VoiceRecorder
import com.remotecontrolplus.devices.ControllerFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The one live connection to the selected TV, owned by the Application so
 * the full-screen remote and the Quick Settings mini remote share it.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class RemoteManager(
    private val scope: CoroutineScope,
    private val repository: DeviceRepository,
    private val credentials: CredentialStore,
    private val controllers: ControllerFactory,
    /** Finds a device again when its saved address stops working. */
    private val discovery: com.remotecontrolplus.discovery.DeviceDiscovery? = null,
) {
    val devices: StateFlow<List<TvDevice>> = repository.devices
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    val selected: StateFlow<TvDevice?> = combine(repository.devices, repository.selectedId) { list, id ->
        list.firstOrNull { it.id == id } ?: list.firstOrNull()
    }.stateIn(scope, SharingStarted.Eagerly, null)

    private val _controller = MutableStateFlow<TvController?>(null)
    val controller: StateFlow<TvController?> = _controller.asStateFlow()

    val connectionState: StateFlow<ConnectionState> = _controller
        .flatMapLatest { it?.state ?: flowOf(ConnectionState.Disconnected) }
        .stateIn(scope, SharingStarted.Eagerly, ConnectionState.Disconnected)

    val capabilities: StateFlow<Capabilities?> = _controller
        .flatMapLatest { flowOf(it?.capabilities) }
        .stateIn(scope, SharingStarted.Eagerly, null)

    val textField: StateFlow<TextFieldState> = _controller
        .flatMapLatest { it?.textField ?: flowOf(TextFieldState(false, "")) }
        .stateIn(scope, SharingStarted.Eagerly, TextFieldState(false, ""))

    val volume: StateFlow<Float?> = _controller
        .flatMapLatest { it?.volume ?: flowOf(null) }
        .stateIn(scope, SharingStarted.Eagerly, null)

    val padMode: StateFlow<String> = repository.padMode
        .stateIn(scope, SharingStarted.Eagerly, "swipe")

    private val _waking = MutableStateFlow(false)
    /** True while retrying the connection after sending a wake packet. */
    val waking: StateFlow<Boolean> = _waking.asStateFlow()

    /**
     * Whether the selected TV is on. Samsung and LG only answer when they are
     * on, so connection state is the answer; Google TV reports it; others are unknown.
     */
    val powerState: StateFlow<Boolean?> = combine(
        _controller.flatMapLatest { it?.powerState ?: flowOf(null) },
        connectionState,
        selected,
    ) { reported, connection, device ->
        when (device?.type) {
            DeviceType.SAMSUNG, DeviceType.LG -> connection is ConnectionState.Connected
            else -> reported
        }
    }.stateIn(scope, SharingStarted.Eagerly, null)

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    fun message(text: String) {
        _messages.tryEmit(text)
    }

    init {
        scope.launch {
            selected.distinctUntilChanged { a, b -> a?.id == b?.id }.collect { device ->
                // Switching TVs drops any connection still being attempted to the previous one,
                // so the new TV does not wait for the old one to time out.
                connectJob?.takeIf { it.isActive }?.let {
                    Diagnostics.log("app", "stopped connecting to '${_controller.value?.device?.name}' because another TV was chosen")
                    it.cancel()
                }
                reconnectJob?.cancel()
                _controller.value?.disconnect()
                if (device != null) {
                    Diagnostics.log(
                        "app",
                        "selected ${device.type.label} '${device.name}' (${device.host}:${device.port}) " +
                            "credential=${Diagnostics.redact(credentials.get(device.id))} mac=${device.mac ?: "unknown"}",
                    )
                }
                _controller.value = device?.let { controllers.create(it, credentials.get(it.id)) }
                connectJob = _controller.value?.let { c -> scope.launch(Dispatchers.IO) { c.connect() } }
            }
        }
        scope.launch {
            connectionState.collect { Diagnostics.log("app", "connection state: $it") }
        }
        // After a failed connection, look for the device on the network once per device
        // and address: a router restart or update can give it a new address. If it has
        // moved, save the new address and reconnect; if not, log a network check.
        scope.launch {
            var checked: String? = null
            connectionState.collect { state ->
                // The device whose connection this state belongs to, and only while it is still the chosen one.
                val device = _controller.value?.device?.takeIf { it.id == selected.value?.id } ?: return@collect
                if (state is ConnectionState.Connected) checked = null
                if (state is ConnectionState.Error && checked != device.id + device.host) {
                    checked = device.id + device.host
                    launch {
                        val moved = relocate(device)
                        if (moved == null) com.remotecontrolplus.core.NetworkCheck.run(device)
                    }
                }
            }
        }
    }

    fun selectDevice(id: String) = scope.launch {
        Haptics.click()
        repository.select(id)
    }

    fun renameDevice(id: String, name: String) = scope.launch {
        if (name.isNotBlank()) repository.rename(id, name)
    }

    fun forgetDevice(id: String) = scope.launch {
        if (selected.value?.id == id) {
            _controller.value?.disconnect()
            _controller.value = null
        }
        repository.forget(id)
    }

    fun setPadMode(mode: String) = scope.launch {
        Haptics.tick()
        repository.setPadMode(mode)
    }

    private var reconnectJob: Job? = null
    private var connectJob: Job? = null

    /** Called whenever a command is sent, so the lock-screen remote can appear and stay. */
    var onActivity: (() -> Unit)? = null


    fun reconnect(): Job {
        // Two triggers (pop-up and foreground) can land in the same instant;
        // a second parallel connection just races the first and is thrown away.
        reconnectJob?.takeIf { it.isActive }?.let { return it }
        return scope.launch { doReconnect() }.also { reconnectJob = it }
    }

    private suspend fun doReconnect() {
        val device = selected.value ?: return
        _controller.value?.disconnect()
        _controller.value = controllers.create(device, credentials.get(device.id))
        _controller.value?.let { c -> withContext(Dispatchers.IO) { c.connect() } }
    }

    /** Pick the connection back up if it dropped while the app was away. */
    fun ensureConnected(reason: String) {
        val state = connectionState.value
        if (_controller.value != null && state !is ConnectionState.Connected && state !is ConnectionState.Connecting &&
            state !is ConnectionState.PairingRequired
        ) {
            Diagnostics.log("app", "$reason with state $state; reconnecting")
            reconnect()
        }
    }

    /** Press and hold [key] (the OK button held down), with one haptic click. */
    fun longPress(key: RemoteKey) = scope.launch {
        val c = _controller.value ?: return@launch
        onActivity?.invoke()
        Haptics.click()
        Diagnostics.log("app", "long press $key on ${c.device.name}")
        runCatching { withContext(Dispatchers.IO) { c.longPress(key) } }.onFailure {
            Diagnostics.log("app", "long press $key failed", it)
            _messages.tryEmit(it.message ?: "Command failed")
        }
    }

    /**
     * Search the network for [device] and, if it is now at a different address,
     * save that and reconnect. Matches by the device's own id, then by MAC, then
     * by the name it advertises. Returns the moved device, or null.
     */
    private suspend fun relocate(device: TvDevice): TvDevice? {
        val finder = discovery ?: return null
        Diagnostics.log("app", "'${device.name}' did not answer at ${device.host}; searching the network for it")
        val found = ArrayList<TvDevice>()
        runCatching { finder.scan(5000).collect { found += it } }
            .onFailure { Diagnostics.log("app", "search failed", it) }
        val wanted = device.mdnsName ?: device.name
        val match = found.firstOrNull { it.type == device.type && it.id == device.id }
            ?: found.firstOrNull { it.type == device.type && device.mac != null && it.mac.equals(device.mac, ignoreCase = true) }
            ?: found.firstOrNull { it.type == device.type && (it.mdnsName ?: it.name) == wanted }
        if (match == null) {
            Diagnostics.log("app", "'${device.name}' was not found on the network; is it on and connected to this Wi-Fi?")
            return null
        }
        if (match.host == device.host) {
            Diagnostics.log("app", "'${device.name}' is still at ${device.host}")
            return null
        }
        val moved = device.copy(host = match.host, mac = device.mac ?: match.mac)
        Diagnostics.log("app", "'${device.name}' moved from ${device.host} to ${match.host}; saving and reconnecting")
        repository.save(moved)
        // Wait for the saved address to come through before reconnecting to it.
        kotlinx.coroutines.withTimeoutOrNull(3_000) {
            selected.first { it?.id == moved.id && it.host == moved.host }
        }
        if (selected.value?.id == moved.id) reconnect()
        return moved
    }

    // ---------------------------------------------- notification remote queue
    // Presses from the notification arrive as separate broadcasts, sometimes in
    // quick bursts (volume). One consumer sends them strictly in order.

    private class Queued(val haptic: Boolean, val resolve: () -> RemoteKey)

    private val queue = kotlinx.coroutines.channels.Channel<Queued>(kotlinx.coroutines.channels.Channel.UNLIMITED)

    /** Play/pause from the notification is one button; the TV does not report playback, so alternate. */
    @Volatile private var assumedPlaying = true

    init {
        scope.launch {
            for (command in queue) {
                if (connectionState.value !is ConnectionState.Connected) {
                    Diagnostics.log("app", "queued command while ${connectionState.value}; reconnecting first")
                    kotlinx.coroutines.withTimeoutOrNull(10_000) { reconnect().join() }
                }
                val c = _controller.value ?: continue
                val key = command.resolve()
                if (command.haptic) Haptics.click()
                Diagnostics.log("app", "press $key on ${c.device.name} (notification)")
                runCatching { withContext(Dispatchers.IO) { c.sendKey(key) } }.onFailure {
                    Diagnostics.log("app", "$key failed", it)
                }
            }
        }
    }

    /** Send [key] after everything already queued. */
    fun enqueue(key: RemoteKey, haptic: Boolean = true) {
        queue.trySend(Queued(haptic) { key })
    }

    /** One power button: off when the TV is known to be on, otherwise on. */
    fun enqueuePowerToggle() {
        queue.trySend(Queued(true) { if (powerState.value == false) RemoteKey.POWER_ON else RemoteKey.POWER_OFF })
    }

    /** The app's one play/pause button: alternates, sharing the notification's guess. */
    fun pressPlayPause(keys: Set<RemoteKey>) {
        val key = when {
            RemoteKey.PLAY !in keys -> RemoteKey.PAUSE
            RemoteKey.PAUSE !in keys -> RemoteKey.PLAY
            else -> { assumedPlaying = !assumedPlaying; if (assumedPlaying) RemoteKey.PLAY else RemoteKey.PAUSE }
        }
        Diagnostics.log(
            "app",
            if (RemoteKey.PLAY in keys && RemoteKey.PAUSE in keys) "play/pause button sent $key (alternates; the TV does not report playback)"
            else "play/pause button sent $key (the only one this TV has)",
        )
        press(key)
    }

    fun enqueuePlayPause() {
        queue.trySend(
            Queued(true) {
                assumedPlaying = !assumedPlaying
                if (assumedPlaying) RemoteKey.PLAY else RemoteKey.PAUSE
            },
        )
    }

    /** Select the next saved device, wrapping round. */
    fun cycleDevice() {
        val list = devices.value
        if (list.size < 2) return
        val next = list[(list.indexOfFirst { it.id == selected.value?.id } + 1) % list.size]
        Diagnostics.log("app", "notification switched device to '${next.name}'")
        Haptics.click()
        selectDevice(next.id)
    }

    fun press(key: RemoteKey, haptic: Boolean = true) = scope.launch {
        val c0 = _controller.value ?: return@launch
        onActivity?.invoke()
        if (haptic) Haptics.click()
        // Pressed while still connecting: wait for the connection (up to 12 s) instead of failing.
        if (connectionState.value is ConnectionState.Connecting) {
            Diagnostics.log("app", "$key pressed while connecting to ${c0.device.name}; waiting for the connection")
            kotlinx.coroutines.withTimeoutOrNull(12_000) {
                connectionState.first { it !is ConnectionState.Connecting }
            }
        }
        val c = _controller.value ?: return@launch
        Diagnostics.log("app", "press $key on ${c.device.name}")
        runCatching { withContext(Dispatchers.IO) { c.sendKey(key) } }.onFailure {
            Diagnostics.log("app", "$key failed", it)
            _messages.tryEmit(it.message ?: "Command failed")
        }
        // A TV woken from standby takes a while to boot; keep trying to connect for a bit.
        if (key == RemoteKey.POWER_ON && connectionState.value !is ConnectionState.Connected) {
            if (c.device.mac == null) {
                _messages.tryEmit("No MAC address known for this TV, so it cannot be woken over the network")
                return@launch
            }
            _messages.tryEmit("Wake packet sent to ${c.device.name}")
            _waking.value = true
            try {
                for (delayMs in listOf(5_000L, 7_000L, 8_000L, 10_000L)) {
                    delay(delayMs)
                    if (connectionState.value is ConnectionState.Connected) return@launch
                    if (_controller.value?.device?.id != c.device.id) return@launch
                    Diagnostics.log("app", "retrying connection after wake")
                    reconnect().join()
                }
                if (connectionState.value !is ConnectionState.Connected) {
                    _messages.tryEmit("${c.device.name} did not come online. Check Power On with Mobile is enabled on the TV.")
                }
            } finally {
                _waking.value = false
            }
        }
    }

    private class Held(val controller: HoldableKeys, val name: String, val down: Job, val startNanos: Long)

    /** Keys held down on the TV right now. */
    private val held = java.util.concurrent.ConcurrentHashMap<RemoteKey, Held>()

    /** Whether [key] is held on this TV for as long as the finger is down, instead of repeated. */
    fun canHold(key: RemoteKey): Boolean = (_controller.value as? HoldableKeys)?.canHold(key) == true

    /** Finger down on [key]: press it and keep it pressed until [keyUp]. */
    fun keyDown(key: RemoteKey) {
        val c = _controller.value
        if (c !is HoldableKeys || !c.canHold(key)) { press(key); return }
        held.remove(key)?.let { keyUpNow(key, it) }
        onActivity?.invoke()
        Haptics.click()
        Diagnostics.log("app", "hold $key on ${c.device.name}")
        val down = scope.launch {
            runCatching { withContext(Dispatchers.IO) { c.keyDown(key) } }.onFailure {
                Diagnostics.log("app", "hold $key failed; the release is still sent", it)
            }
        }
        held[key] = Held(c, c.device.name, down, System.nanoTime())
    }

    /** Finger up: let go of [key] on the TV that it was pressed on. */
    fun keyUp(key: RemoteKey) {
        val h = held.remove(key) ?: return
        keyUpNow(key, h)
    }

    private fun keyUpNow(key: RemoteKey, h: Held) {
        // Always sent, even if the press failed or the screen went away, so the TV never keeps a
        // button held.
        scope.launch(kotlinx.coroutines.NonCancellable) {
            h.down.join()
            val ms = (System.nanoTime() - h.startNanos) / 1_000_000
            runCatching { withContext(Dispatchers.IO) { h.controller.keyUp(key) } }
                .onSuccess { Diagnostics.log("app", "let go of $key on ${h.name} after $ms ms") }
                .onFailure { Diagnostics.log("app", "letting go of $key on ${h.name} failed after $ms ms", it) }
        }
    }

    fun swipe(direction: RemoteKey) = scope.launch {
        val c = _controller.value ?: return@launch
        onActivity?.invoke()
        Haptics.tick()
        Diagnostics.log("app", "swipe $direction on ${c.device.name}")
        runCatching { withContext(Dispatchers.IO) { c.swipe(direction) } }.onFailure {
            Diagnostics.log("app", "swipe failed", it)
            _messages.tryEmit(it.message ?: "Command failed")
        }
    }

    fun setVolume(fraction: Float) = scope.launch {
        Haptics.tick()
        val c = _controller.value ?: return@launch
        runCatching { withContext(Dispatchers.IO) { c.setVolume(fraction) } }.onFailure {
            Diagnostics.log("app", "set volume failed", it)
            _messages.tryEmit(it.message ?: "Could not set volume")
        }
    }


    // ------------------------------------------------------------ assistant

    private val _listening = MutableStateFlow(false)
    /** True while the phone microphone is streaming to the TV, or Siri is held. */
    val listening: StateFlow<Boolean> = _listening.asStateFlow()

    private var assistantJob: Job? = null

    /**
     * Assistant button pressed. With [micAllowed], a Google TV gets the phone
     * microphone streamed until [assistantReleased]; an Apple TV has Siri held
     * down; anything else just gets its assistant key.
     */
    fun assistantPressed(micAllowed: Boolean) {
        val c = _controller.value ?: return
        Haptics.click()
        assistantJob?.cancel()
        assistantJob = scope.launch {
            when {
                c is VoiceCapable && micAllowed -> streamVoice(c)
                c is HoldableAssistant -> holdAssistant(c)
                else -> {
                    if (c is VoiceCapable) _messages.tryEmit("Allow microphone access to talk to the TV from your phone")
                    runCatching { withContext(Dispatchers.IO) { c.sendKey(RemoteKey.ASSISTANT) } }
                        .onFailure { _messages.tryEmit(it.message ?: "Command failed") }
                }
            }
        }
    }

    /** True while the assistant is held without phone audio (released on button up). */
    @Volatile private var holdingAssistant = false

    private suspend fun holdAssistant(c: HoldableAssistant) {
        runCatching {
            withContext(Dispatchers.IO) { c.assistantDown() }
            holdingAssistant = true
            _listening.value = true
            Diagnostics.log("app", "assistant held")
        }.onFailure { _messages.tryEmit(it.message ?: "Could not start the assistant") }
    }

    fun assistantReleased() {
        val c = _controller.value
        val job = assistantJob
        assistantJob = null
        scope.launch {
            job?.cancel()
            job?.join()
            if (holdingAssistant && c is HoldableAssistant) {
                runCatching { withContext(Dispatchers.IO) { c.assistantUp() } }
                Diagnostics.log("app", "assistant released")
            }
            holdingAssistant = false
            _listening.value = false
        }
    }

    private val _voicePairingNeeded = MutableSharedFlow<TvDevice>(extraBufferCapacity = 1)
    /** Emits when a device needs its separate voice pairing before voice can work. */
    val voicePairingNeeded: SharedFlow<TvDevice> = _voicePairingNeeded.asSharedFlow()

    /** Whether holding the assistant button would use the phone microphone. */
    fun wantsMicrophone(): Boolean = _controller.value is VoiceCapable

    private suspend fun streamVoice(c: VoiceCapable) {
        val session = try {
            withContext(Dispatchers.IO) { c.beginVoice() }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: com.remotecontrolplus.core.VoicePairingRequired) {
            // Ask for the voice pairing, and meanwhile behave like the old button.
            (c as? TvController)?.device?.let { _voicePairingNeeded.tryEmit(it) }
            if (c is HoldableAssistant) holdAssistant(c)
            return
        } catch (e: Exception) {
            Diagnostics.log("voice", "could not open a voice session", e)
            _messages.tryEmit(e.message ?: "The TV did not accept voice")
            return
        }
        _listening.value = true
        try {
            VoiceRecorder(c.voiceSampleRate, c.voiceChunkBytes).record { chunk ->
                c.sendVoice(session, chunk)
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            // Button released: the normal way out.
        } catch (e: Exception) {
            Diagnostics.log("voice", "recording failed", e)
            _messages.tryEmit(e.message ?: "Microphone failed")
        } finally {
            kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable + Dispatchers.IO) {
                runCatching { c.endVoice(session) }
            }
            _listening.value = false
        }
    }

    fun sendText(text: String) = scope.launch {
        val c = _controller.value ?: return@launch
        Diagnostics.log("app", "send ${text.length} chars of text to ${c.device.name}")
        runCatching { withContext(Dispatchers.IO) { c.sendText(text) } }.onFailure {
            Diagnostics.log("app", "text failed", it)
            _messages.tryEmit(it.message ?: "Could not send text")
        }
    }
}
