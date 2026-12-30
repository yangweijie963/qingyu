package com.qingyu.app.data.remote

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.atomic.AtomicBoolean

/**
 * OkHttp WebSocket client with automatic reconnect for realtime chat.
 */
class ChatWebSocketClient(
    private val http: OkHttpClient,
    private val scope: CoroutineScope
) {
    private val _incoming = MutableSharedFlow<WsEnvelope>(extraBufferCapacity = 64)
    val incoming: SharedFlow<WsEnvelope> = _incoming.asSharedFlow()

    private var socket: WebSocket? = null
    private var reconnectJob: Job? = null
    private val shouldRun = AtomicBoolean(false)
    private var lastUrl: String? = null

    fun connect(wsUrl: String) {
        lastUrl = wsUrl
        shouldRun.set(true)
        openSocket(wsUrl)
    }

    fun disconnect() {
        shouldRun.set(false)
        reconnectJob?.cancel()
        reconnectJob = null
        socket?.close(1000, "bye")
        socket = null
    }

    fun send(json: String): Boolean = socket?.send(json) == true

    private fun openSocket(wsUrl: String) {
        socket?.cancel()
        val request = Request.Builder().url(wsUrl).build()
        socket = http.newWebSocket(request, object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) {
                runCatching {
                    val adapter = ApiClientFactory.moshi.adapter(WsEnvelope::class.java)
                    adapter.fromJson(text)
                }.getOrNull()?.let { envelope ->
                    scope.launch { _incoming.emit(envelope) }
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                scheduleReconnect()
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (shouldRun.get()) scheduleReconnect()
            }
        })
    }

    private fun scheduleReconnect() {
        if (!shouldRun.get()) return
        if (reconnectJob?.isActive == true) return
        val url = lastUrl ?: return
        reconnectJob = scope.launch(Dispatchers.IO) {
            var delayMs = 1000L
            while (isActive && shouldRun.get()) {
                delay(delayMs)
                if (!shouldRun.get()) return@launch
                openSocket(url)
                // Wait for a bit; if onFailure fires again, loop continues via another schedule.
                return@launch
            }
        }
    }
}
