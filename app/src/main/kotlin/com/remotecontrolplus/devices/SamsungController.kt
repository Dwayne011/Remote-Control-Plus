package com.remotecontrolplus.devices

import android.util.Base64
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
import com.remotecontrolplus.core.WakeOnLan
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener

/**
 * Samsung Tizen TVs (2016 onwards): JSON over a TLS WebSocket on port 8002.
 *
 * The first connection makes the TV show an "Allow / Deny" prompt. Allowing
 * returns a token in the `ms.channel.connect` event, which is the credential
 * for every later connection. Reference: samsung-tv-ws-api.
 */
class SamsungController(
    override val device: TvDevice,
    private val token: String?,
    // Kept as the old name: the TV is sent it on every connection, and a new name could make it ask to Allow again.
    private val appName: String = "Remote Control Plus",
) : TvController, Pairable {
    override val pairsWithCode = false


    override val capabilities = Capabilities(keys = Capabilities.ALL_KEYS - RemoteKey.ASSISTANT, textEntry = true)

    private val _state = MutableStateFlow<ConnectionState>(ConnectionState.Disconnected)
    override val state: StateFlow<ConnectionState> = _state.asStateFlow()

    private val _textField = MutableStateFlow(TextFieldState(focused = false, text = ""))
    override val textField: StateFlow<TextFieldState> = _textField.asStateFlow()

    private val json = Json { ignoreUnknownKeys = true }
    private var socket: WebSocket? = null


    override suspend fun connect() {
        if (token == null) {
            _state.value = ConnectionState.PairingRequired
            return
        }
        _state.value = ConnectionState.Connecting
        try {
            open(token)
            _state.value = ConnectionState.Connected
        } catch (e: PairingException) {
            _state.value = ConnectionState.PairingRequired
        } catch (e: Exception) {
            _state.value = ConnectionState.Error(e.message ?: "Could not connect")
        }
    }

    override fun disconnect() {
        socket?.close(1000, null)
        socket = null
        _state.value = ConnectionState.Disconnected
    }

    override suspend fun longPress(key: RemoteKey) {
        if (key != RemoteKey.SELECT) return sendKey(key)
        for (cmd in listOf("Press", "Release")) {
            send(
                buildJsonObject {
                    put("method", "ms.remote.control")
                    putJsonObject("params") {
                        put("Cmd", cmd)
                        put("DataOfCmd", "KEY_ENTER")
                        put("Option", "false")
                        put("TypeOfRemote", "SendRemoteKey")
                    }
                }.toString(),
            )
            if (cmd == "Press") kotlinx.coroutines.delay(1000)
        }
    }

    override suspend fun sendKey(key: RemoteKey) {
        val code = when (key) {
            RemoteKey.POWER_ON -> {
                // A TV that is already on ignores a magic packet, so this is safe either way.
                device.mac?.let { WakeOnLan.send(it, device.host) }
                if (state.value !is ConnectionState.Connected) return
                "KEY_POWER"
            }
            RemoteKey.POWER_OFF -> "KEY_POWER"
            RemoteKey.VOLUME_UP -> "KEY_VOLUP"
            RemoteKey.VOLUME_DOWN -> "KEY_VOLDOWN"
            RemoteKey.MUTE -> "KEY_MUTE"
            RemoteKey.UP -> "KEY_UP"
            RemoteKey.DOWN -> "KEY_DOWN"
            RemoteKey.LEFT -> "KEY_LEFT"
            RemoteKey.RIGHT -> "KEY_RIGHT"
            RemoteKey.SELECT -> "KEY_ENTER"
            RemoteKey.BACK -> "KEY_RETURN"
            RemoteKey.HOME -> "KEY_HOME"
            RemoteKey.PLAY -> "KEY_PLAY"
            RemoteKey.PAUSE -> "KEY_PAUSE"
            RemoteKey.PREVIOUS -> "KEY_REWIND"
            RemoteKey.NEXT -> "KEY_FF"
            RemoteKey.ASSISTANT -> return
        }
        send(
            buildJsonObject {
                put("method", "ms.remote.control")
                putJsonObject("params") {
                    put("Cmd", "Click")
                    put("DataOfCmd", code)
                    put("Option", "false")
                    put("TypeOfRemote", "SendRemoteKey")
                }
            }.toString(),
        )
    }

    override suspend fun sendText(text: String) {
        send(
            buildJsonObject {
                put("method", "ms.remote.control")
                putJsonObject("params") {
                    put("Cmd", Base64.encodeToString(text.toByteArray(), Base64.NO_WRAP))
                    put("DataOfCmd", "base64")
                    put("TypeOfRemote", "SendInputString")
                }
            }.toString(),
        )
        send(
            buildJsonObject {
                put("method", "ms.remote.control")
                putJsonObject("params") {
                    put("TypeOfRemote", "SendInputEnd")
                }
            }.toString(),
        )
    }

    override suspend fun beginPairing(): PairingHandle = object : PairingHandle {
        override val needsPin = false
        override val instruction = "Your TV is now showing an Allow / Deny prompt. Select Allow with the TV's own remote. Keep this app open; the prompt times out after 30 seconds."

        override suspend fun finish(pin: String?): String {
            _state.value = ConnectionState.Connecting
            val newToken = open(null)
            _state.value = ConnectionState.Connected
            return newToken
        }

        override fun cancel() = disconnect()
    }

    private fun send(text: String) {
        val s = socket ?: throw NotConnectedException()
        Diagnostics.log("samsung", "-> ${text.take(200)}")
        if (!s.send(text)) throw NotConnectedException()
    }

    /**
     * Open the remote-control channel. Returns the token the TV issues (the
     * stored one when it is still valid). Throws [PairingException] when the
     * TV rejects or the user denies the prompt.
     */
    private suspend fun open(existingToken: String?): String {
        socket?.close(1000, null)
        val name = Base64.encodeToString(appName.toByteArray(), Base64.NO_WRAP)
        val url = buildString {
            append("wss://${device.host}:8002/api/v2/channels/samsung.remote.control?name=$name")
            if (existingToken != null) append("&token=$existingToken")
        }
        Diagnostics.log("samsung", "opening wss://${device.host}:8002 token=${Diagnostics.redact(existingToken)}")
        val connected = CompletableDeferred<String>()
        val listener = object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                Diagnostics.log("samsung", "socket open (HTTP ${response.code}); waiting for ms.channel.connect")
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                Diagnostics.log("samsung", "<- ${text.take(300)}")
                val obj = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return
                when (obj["event"]?.jsonPrimitive?.content) {
                    "ms.channel.connect" -> {
                        val issued = obj["data"]?.jsonObject?.get("token")?.jsonPrimitive?.content
                        connected.complete(issued ?: existingToken ?: "")
                    }
                    "ms.channel.unauthorized" -> connected.completeExceptionally(
                        PairingException("The TV denied the connection"),
                    )
                    "ms.channel.timeOut" -> connected.completeExceptionally(
                        PairingException("The TV did not answer the pairing prompt in time"),
                    )
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                Diagnostics.log("samsung", "socket failure (HTTP ${response?.code})", t)
                connected.completeExceptionally(t)
                if (_state.value is ConnectionState.Connected) {
                    _state.value = ConnectionState.Error(t.message ?: "Connection lost")
                }
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (_state.value is ConnectionState.Connected) _state.value = ConnectionState.Disconnected
            }
        }
        socket = TrustAll.okHttp.newWebSocket(Request.Builder().url(url).build(), listener)
        // The pairing prompt has a 30 second window on the TV.
        return withTimeout(35_000) { connected.await() }
    }
}
