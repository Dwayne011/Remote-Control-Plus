package com.remotecontrolplus.devices

import com.remotecontrolplus.core.Capabilities
import com.remotecontrolplus.core.ConnectionState
import com.remotecontrolplus.core.Diagnostics
import com.remotecontrolplus.core.NotConnectedException
import com.remotecontrolplus.core.Pairable
import com.remotecontrolplus.core.PairingException
import com.remotecontrolplus.core.PairingHandle
import com.remotecontrolplus.core.RemoteKey
import com.remotecontrolplus.core.TextFieldState
import com.remotecontrolplus.core.TvController
import com.remotecontrolplus.core.TvDevice
import com.remotecontrolplus.core.VoiceCapable
import dev.amrakshay.atvremote.protocol.VOICE_CHUNK_MIN
import dev.amrakshay.atvremote.protocol.VOICE_SAMPLE_RATE
import dev.amrakshay.atvremote.protocol.ClientIdentity
import dev.amrakshay.atvremote.protocol.PairingSession
import dev.amrakshay.atvremote.protocol.RemoteSession
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import remote.Remotemessage.RemoteKeyCode

/**
 * Chromecast with Google TV, Google TV sets and other Android TV devices,
 * over the Android TV Remote protocol v2 (vendored module).
 *
 * The credential is a self-signed client certificate the TV learns to trust
 * during pairing; it is stored as PEM.
 */
class GoogleTvController(
    initialDevice: TvDevice,
    private val serializedIdentity: String?,
    private val scope: CoroutineScope,
    /** Called with the device at its new address, so it can be saved. */
    private val onMoved: (TvDevice) -> Unit = {},
    /** Every Google TV on the network now, as (advertised name, address). */
    private val listAndroidTvs: suspend () -> List<Pair<String, String>> = { emptyList() },
) : TvController, Pairable, VoiceCapable {
    override val pairsWithCode = true


    @Volatile
    override var device: TvDevice = initialDevice
        private set

    @Serializable
    private data class StoredIdentity(val certificatePem: String, val privateKeyPem: String)

    override val capabilities = Capabilities(keys = Capabilities.ALL_KEYS, textEntry = true, volumeSlider = true)

    private val _powerState = MutableStateFlow<Boolean?>(null)
    override val powerState: StateFlow<Boolean?> = _powerState.asStateFlow()

    private val _volume = MutableStateFlow<Float?>(null)
    override val volume: StateFlow<Float?> = _volume.asStateFlow()

    private val _state = MutableStateFlow<ConnectionState>(ConnectionState.Disconnected)
    override val state: StateFlow<ConnectionState> = _state.asStateFlow()

    private val _textField = MutableStateFlow(TextFieldState(focused = false, text = ""))
    override val textField: StateFlow<TextFieldState> = _textField.asStateFlow()

    private var session: RemoteSession? = null
    private var watchers: Job? = null

    private fun identity(): ClientIdentity? = serializedIdentity?.let {
        runCatching {
            val stored = Json.decodeFromString<StoredIdentity>(it)
            ClientIdentity.fromPem(stored.certificatePem, stored.privateKeyPem)
        }.getOrNull()
    }

    override suspend fun connect() {
        val id = identity()
        if (id == null) {
            _state.value = ConnectionState.PairingRequired
            return
        }
        _state.value = ConnectionState.Connecting
        // Look the Google TVs on the network up while the saved address is being tried, so a
        // TV that has moved or is off costs one lookup rather than a failed connection and then
        // a lookup. The lookup is dropped as soon as the saved address answers.
        coroutineScope {
            val lookup = async(Dispatchers.IO) { runCatching { listAndroidTvs() }.getOrDefault(emptyList()) }
            try {
                connectAt(id, lookup)
            } finally {
                lookup.cancel()
            }
        }
    }

    /** [lookup] is the network lookup to fall back on if the saved address does not answer; null on a retry. */
    private suspend fun connectAt(id: ClientIdentity, lookup: Deferred<List<Pair<String, String>>>?) {
        try {
            Diagnostics.log("googletv", "connecting to ${device.host}:6466 with stored certificate")
            val s = RemoteSession(device.host, id)
            s.connect(scope)
            Diagnostics.log("googletv", "connected; TV reported ${s.device.value}")
            session = s
            watchers = scope.launch {
                launch { s.volume.collect { v -> _volume.value = v?.fraction } }
                launch { s.isOn.collect { on -> _powerState.value = on } }
                launch {
                    s.disconnects.collect { reason ->
                        if (_state.value is ConnectionState.Connected) {
                            _state.value = ConnectionState.Error(reason)
                        }
                    }
                }
                launch {
                    combine(s.imeReady, s.textField) { ready, text -> TextFieldState(ready, text) }
                        .collect { _textField.value = it }
                }
            }
            _state.value = ConnectionState.Connected
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // The TV drops the TLS handshake outright when it does not know our
            // certificate, which is how "needs pairing" presents itself.
            val message = e.message ?: ""
            Diagnostics.log("googletv", "connect failed", e)
            val unreachable = e is java.net.NoRouteToHostException || e is java.net.ConnectException ||
                e is java.net.SocketTimeoutException
            if (unreachable && lookup != null) {
                val onNetwork = lookup.await()
                val wanted = device.mdnsName ?: device.name
                Diagnostics.log("mdns", "looking for Google TV '$wanted'; on the network: ${onNetwork.joinToString { "'${it.first}' at ${it.second}" }.ifEmpty { "none" }}")
                val host = (onNetwork.firstOrNull { it.first == wanted }
                    ?: onNetwork.firstOrNull { it.first.equals(wanted, ignoreCase = true) })?.second
                when {
                    host == null -> {
                        Diagnostics.log("googletv", "no Google TV is advertising as '$wanted'; checking which one accepts this pairing")
                        val found = findByCertificate(id, onNetwork)
                        if (found != null) {
                            val (name, newHost) = found
                            Diagnostics.log("googletv", "'${device.name}' is now '$name' at $newHost (it accepted this device's pairing); saving and reconnecting")
                            device = device.copy(host = newHost, mdnsName = name)
                            onMoved(device)
                            return connectAt(id, lookup = null)
                        }
                        Diagnostics.log("googletv", "no Google TV on the network accepted this pairing; is '${device.name}' plugged in and on this Wi-Fi?")
                    }
                    host == device.host -> Diagnostics.log("googletv", "'${device.name}' is still advertised at ${device.host}")
                    else -> {
                        Diagnostics.log("googletv", "'${device.name}' moved from ${device.host} to $host; reconnecting there")
                        device = device.copy(host = host)
                        onMoved(device)
                        return connectAt(id, lookup = null)
                    }
                }
            }
            _state.value = if (e is javax.net.ssl.SSLException || "handshake" in message.lowercase()) {
                ConnectionState.PairingRequired
            } else {
                ConnectionState.Error(message.ifEmpty { "Could not connect" })
            }
        }
    }

    /**
     * Google TVs have no id that survives a change of address, and their advertised name can
     * change. Each pairing has its own certificate, though, and only the TV it was paired with
     * accepts it. So try it on each Google TV on the network (not the saved address, which has
     * just failed) and return the one that starts a session. A TV paired with a different
     * certificate turns the handshake down.
     */
    private suspend fun findByCertificate(id: ClientIdentity, onNetwork: List<Pair<String, String>>): Pair<String, String>? {
        val candidates = onNetwork.filter { it.second != device.host }
        if (candidates.isNotEmpty()) Diagnostics.log("googletv", "trying this pairing on: ${candidates.joinToString { "'${it.first}' at ${it.second}" }}")
        for ((name, host) in candidates) {
            val probe = RemoteSession(host, id)
            val accepted = runCatching { probe.connect(scope) }
                .onFailure { Diagnostics.log("googletv", "  '$name' at $host did not accept it (${it.javaClass.simpleName})") }
                .isSuccess
            runCatching { probe.close() }
            if (accepted) return name to host
        }
        return null
    }

    override fun disconnect() {
        watchers?.cancel()
        watchers = null
        session?.close()
        _powerState.value = null
        session = null
        _state.value = ConnectionState.Disconnected
    }

    override suspend fun longPress(key: RemoteKey) {
        val s = session ?: throw NotConnectedException()
        if (key != RemoteKey.SELECT) return sendKey(key)
        s.holdKey(RemoteKeyCode.KEYCODE_DPAD_CENTER)
        kotlinx.coroutines.delay(1000)
        s.releaseKey(RemoteKeyCode.KEYCODE_DPAD_CENTER)
    }

    override suspend fun sendKey(key: RemoteKey) {
        val s = session ?: throw NotConnectedException()
        val code = when (key) {
            // The TV reports whether it is on, so On/Off can share the toggle key safely.
            RemoteKey.POWER_ON -> if (s.isOn.value) return else RemoteKeyCode.KEYCODE_POWER
            RemoteKey.POWER_OFF -> if (!s.isOn.value) return else RemoteKeyCode.KEYCODE_POWER
            RemoteKey.VOLUME_UP -> RemoteKeyCode.KEYCODE_VOLUME_UP
            RemoteKey.VOLUME_DOWN -> RemoteKeyCode.KEYCODE_VOLUME_DOWN
            RemoteKey.MUTE -> RemoteKeyCode.KEYCODE_VOLUME_MUTE
            RemoteKey.UP -> RemoteKeyCode.KEYCODE_DPAD_UP
            RemoteKey.DOWN -> RemoteKeyCode.KEYCODE_DPAD_DOWN
            RemoteKey.LEFT -> RemoteKeyCode.KEYCODE_DPAD_LEFT
            RemoteKey.RIGHT -> RemoteKeyCode.KEYCODE_DPAD_RIGHT
            RemoteKey.SELECT -> RemoteKeyCode.KEYCODE_DPAD_CENTER
            RemoteKey.BACK -> RemoteKeyCode.KEYCODE_BACK
            RemoteKey.HOME -> RemoteKeyCode.KEYCODE_HOME
            RemoteKey.PLAY -> RemoteKeyCode.KEYCODE_MEDIA_PLAY
            RemoteKey.PAUSE -> RemoteKeyCode.KEYCODE_MEDIA_PAUSE
            RemoteKey.PREVIOUS -> RemoteKeyCode.KEYCODE_MEDIA_PREVIOUS
            RemoteKey.NEXT -> RemoteKeyCode.KEYCODE_MEDIA_NEXT
            RemoteKey.ASSISTANT -> RemoteKeyCode.KEYCODE_ASSIST
        }
        s.sendKey(code)
    }

    /** No absolute volume command exists; step towards the target with key presses. */
    override suspend fun setVolume(fraction: Float) {
        val s = session ?: throw NotConnectedException()
        val info = s.volume.value ?: return
        val target = (fraction * info.max).toInt().coerceIn(0, info.max)
        val steps = target - info.level
        val code = if (steps > 0) RemoteKeyCode.KEYCODE_VOLUME_UP else RemoteKeyCode.KEYCODE_VOLUME_DOWN
        repeat(kotlin.math.abs(steps).coerceAtMost(30)) {
            s.sendKey(code)
            kotlinx.coroutines.delay(60)
        }
    }


    override val voiceSampleRate = VOICE_SAMPLE_RATE
    override val voiceChunkBytes = VOICE_CHUNK_MIN

    override suspend fun beginVoice(): Int {
        val s = session ?: throw NotConnectedException()
        Diagnostics.log("googletv", "voice: TV negotiated voice=${s.voiceSupported}; pressing search")
        return s.beginVoice().also { Diagnostics.log("googletv", "voice: session $it open") }
    }

    override suspend fun sendVoice(session: Int, pcm: ByteArray) {
        (this.session ?: throw NotConnectedException()).sendVoice(session, pcm)
    }

    override suspend fun endVoice(session: Int) {
        this.session?.endVoice(session)
        Diagnostics.log("googletv", "voice: session $session closed")
    }
    override suspend fun sendText(text: String) {
        val s = session ?: throw NotConnectedException()
        s.sendText(text)
    }

    override suspend fun beginPairing(): PairingHandle {
        disconnect()
        _state.value = ConnectionState.Connecting
        val id = identity() ?: ClientIdentity.generate("remotecontrolplus")
        val pairing = PairingSession(device.host, id, clientName = "Atrium Remote")
        Diagnostics.log("googletv", "pairing: opening ${device.host}:6467")
        try {
            pairing.start()
            Diagnostics.log("googletv", "pairing: handshake done, the TV should now show a code")
        } catch (e: Exception) {
            Diagnostics.log("googletv", "pairing: could not start", e)
            pairing.close()
            _state.value = ConnectionState.Error(e.message ?: "Pairing failed")
            throw PairingException(e.message ?: "Pairing failed")
        }
        return object : PairingHandle {
            override val needsPin = true
            override val instruction = "Enter the code shown on your TV"

            override suspend fun finish(pin: String?): String {
                val code = pin?.trim() ?: throw PairingException("A code is required")
                try {
                    pairing.finish(code)
                    Diagnostics.log("googletv", "pairing: complete")
                } catch (e: Exception) {
                    Diagnostics.log("googletv", "pairing: failed after code entry", e)
                    throw PairingException(e.message ?: "The TV rejected the code")
                } finally {
                    pairing.close()
                    _state.value = ConnectionState.Disconnected
                }
                return Json.encodeToString(
                    StoredIdentity.serializer(),
                    StoredIdentity(id.certificatePem(), id.privateKeyPem()),
                )
            }

            override fun cancel() {
                pairing.close()
                _state.value = ConnectionState.Disconnected
            }
        }
    }
}
