package com.evidence.heartbeat

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.*

enum class ServerState { Disconnected, Connecting, Connected }

@Serializable
data class HeartRatePayload(
    val heart_rate: Int,
    val timestamp: Long,
    val device_id: String
)

class ServerConnection {
    private val client = OkHttpClient()
    private var ws: WebSocket? = null

    private val _state = MutableStateFlow(ServerState.Disconnected)
    val state: StateFlow<ServerState> = _state

    fun connect(address: String) {
        _state.value = ServerState.Connecting
        val url = if (address.startsWith("ws://")) address else "ws://$address/ws"
        val request = Request.Builder().url(url).build()
        ws = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                _state.value = ServerState.Connected
            }
            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                _state.value = ServerState.Disconnected
            }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                _state.value = ServerState.Disconnected
            }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                _state.value = ServerState.Disconnected
            }
        })
    }

    fun disconnect() {
        ws?.close(1000, null)
        ws = null
        _state.value = ServerState.Disconnected
    }

    fun send(heartRate: Int, deviceId: String = "android") {
        if (_state.value != ServerState.Connected) return
        val payload = HeartRatePayload(heartRate, System.currentTimeMillis(), deviceId)
        ws?.send(Json.encodeToString(payload))
    }
}
