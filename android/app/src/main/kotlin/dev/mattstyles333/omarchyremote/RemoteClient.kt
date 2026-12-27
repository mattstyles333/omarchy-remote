package dev.mattstyles333.omarchyremote

import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.math.min

/**
 * OkHttp HTTPS + WebSocket client for Omarchy Remote.
 * Supports multiple paired PCs with instant switching.
 * Never logs device tokens, pairing codes, typed text, or clipboard contents.
 */
class RemoteClient(
    private val prefs: Prefs,
    private val onConn: (JsonObject) -> Unit,
    private val onState: (String) -> Unit,
    private val onClipboard: (String) -> Unit,
    private val onResetHost: () -> Unit = {},
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()
    private val main = Handler(Looper.getMainLooper())

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .build()

    @Volatile
    private var ws: WebSocket? = null

    @Volatile
    private var wantConnected = false

    @Volatile
    private var status = "disconnected"

    @Volatile
    private var lastError = ""

    @Volatile
    private var latencyMs = 0L

    @Volatile
    private var pairBusy = false

    @Volatile
    private var pairError = ""

    private var pairAttempt = 0L
    private var backoffMs = 1_000L
    private var lastPingSentAt = 0L

    // Pointer and scroll travel not yet sent: added up between frames, never dropped.
    private var moveX = 0
    private var moveY = 0
    private var scrollX = 0
    private var scrollY = 0
    private var lastTravelSentAt = 0L
    private var travelScheduled = false
    private val travelRunnable = Runnable { flushTravel() }

    // A mouse button the PC may still think is held, and whether it still needs letting go.
    private var heldButton: String? = null
    private var releaseOwed: String? = null
    private var pendingClipPull = false

    private val reconnectRunnable = Runnable {
        if (wantConnected && prefs.isPaired) openWebSocket()
    }

    private val pingRunnable = object : Runnable {
        override fun run() {
            val socket = ws ?: return
            lastPingSentAt = System.currentTimeMillis()
            val ping = buildJsonObject {
                put("op", "ping")
                put("ts", lastPingSentAt)
            }
            socket.send(ping.toString())
            main.postDelayed(this, PING_INTERVAL_MS)
        }
    }

    val isPairing: Boolean
        get() = pairBusy

    val isConnecting: Boolean
        get() = status == "connecting"

    fun pushCurrentConn() {
        emitConn(status, lastError)
    }

    fun reportError(msg: String) {
        main.post { emitConn("error", msg) }
    }

    fun reportPairError(msg: String) {
        main.post {
            pairBusy = false
            pairError = msg
            emitConn(status, lastError)
        }
    }

    fun clearPairError() {
        main.post {
            pairError = ""
            emitConn(status, lastError)
        }
    }

    fun pair(rawUrl: String, pairCode: String, deviceName: String = defaultDeviceName()) {
        val baseUrl = normalizeBaseUrl(rawUrl)
        if (baseUrl.isBlank() || pairCode.isBlank()) {
            reportPairError("Missing URL or pair code")
            return
        }
        val attempt = ++pairAttempt
        pairBusy = true
        pairError = ""
        emitConn(status, lastError)

        val body = buildJsonObject {
            put("pair_code", pairCode.trim())
            put("device_name", deviceName)
        }.toString().toRequestBody(jsonMedia)

        val request = Request.Builder()
            .url("$baseUrl/v1/pair")
            .post(body)
            .build()

        client.newCall(request).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                val reason = e.message?.takeIf { it.isNotBlank() } ?: "network error"
                main.post {
                    if (attempt != pairAttempt) return@post
                    pairBusy = false
                    pairError = "Cannot reach PC: $reason"
                    emitConn(status, lastError)
                }
            }

            override fun onResponse(call: Call, response: Response) {
                response.use { res ->
                    val raw = res.body.string()
                    val obj = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull()
                    val ok = obj?.get("ok")?.jsonPrimitive?.booleanOrNull == true
                    val token = obj?.get("device_token")?.jsonPrimitive?.contentOrNull.orEmpty()
                    val id = obj?.get("device_id")?.jsonPrimitive?.contentOrNull.orEmpty()
                    val host = obj?.get("host")?.jsonPrimitive?.contentOrNull.orEmpty()
                    val err = when {
                        res.code == 401 -> "Pair code expired — tap New QR Code"
                        else -> obj?.get("error")?.jsonPrimitive?.contentOrNull
                            ?: if (!res.isSuccessful) "HTTP ${res.code}" else "Pairing rejected"
                    }

                    main.post {
                        if (attempt != pairAttempt) return@post
                        pairBusy = false
                        if (res.isSuccessful && ok && token.isNotBlank()) {
                            pairError = ""
                            resetConnectionForSwitch()
                            prefs.savePairing(baseUrl, id, token, host)
                            onResetHost()
                            connect()
                        } else {
                            pairError = err
                            emitConn(status, lastError)
                        }
                    }
                }
            }
        })
    }

    fun selectPc(pcId: String) {
        if (pcId == prefs.activePcId) {
            if (prefs.isPaired && status != "connected" && status != "connecting") {
                connect()
            } else {
                pushCurrentConn()
            }
            return
        }
        resetConnectionForSwitch()
        if (!prefs.selectPc(pcId)) {
            pushCurrentConn()
            return
        }
        onResetHost()
        connect()
    }

    fun removePc(pcId: String) {
        val wasActive = pcId == prefs.activePcId
        if (wasActive) {
            resetConnectionForSwitch()
        }
        if (!prefs.removePc(pcId)) {
            pushCurrentConn()
            return
        }
        if (wasActive) {
            onResetHost()
            if (prefs.isPaired) {
                connect()
            } else {
                wantConnected = false
                emitConn("disconnected", "")
            }
        } else {
            emitConn(status, lastError)
        }
    }

    fun connect() {
        if (!prefs.isPaired) {
            wantConnected = false
            emitConn("disconnected", "")
            return
        }
        wantConnected = true
        main.removeCallbacks(reconnectRunnable)
        openWebSocket()
    }

    fun disconnect() {
        flushTravel()
        releaseHeld()
        wantConnected = false
        main.removeCallbacks(reconnectRunnable)
        main.removeCallbacks(pingRunnable)
        ws?.close(1000, "client disconnect")
        ws = null
        emitConn("disconnected", "")
    }

    fun unpair() {
        val cur = prefs.activePcId
        if (cur.isNotBlank()) {
            removePc(cur)
        } else {
            disconnect()
            prefs.clearPairing()
            latencyMs = 0L
            onResetHost()
            emitConn("disconnected", "")
        }
    }

    private fun resetConnectionForSwitch() {
        flushTravel()
        releaseHeld()
        main.removeCallbacks(reconnectRunnable)
        main.removeCallbacks(pingRunnable)
        main.removeCallbacks(travelRunnable)
        travelScheduled = false
        moveX = 0
        moveY = 0
        scrollX = 0
        scrollY = 0
        ws?.close(1000, "switch pc")
        ws = null
        heldButton = null
        releaseOwed = null
        pendingClipPull = false
        latencyMs = 0L
        backoffMs = 1_000L
        lastPingSentAt = 0L
    }

    fun sendCommand(cmd: JsonObject, expectClipboard: Boolean = false) {
        if (!prefs.isPaired) return
        val op = cmd["op"]?.jsonPrimitive?.contentOrNull.orEmpty()
        if (op == "move" || op == "scroll") {
            val dx = cmd["dx"]?.jsonPrimitive?.intOrNull ?: 0
            val dy = cmd["dy"]?.jsonPrimitive?.intOrNull ?: 0
            if (op == "move") {
                moveX += dx
                moveY += dy
            } else {
                scrollX += dx
                scrollY += dy
            }
            val wait = lastTravelSentAt + MIN_HIGH_FREQ_MS - SystemClock.uptimeMillis()
            if (wait <= 0L) {
                flushTravel()
            } else if (!travelScheduled) {
                travelScheduled = true
                main.postDelayed(travelRunnable, wait)
            }
            return
        }
        // Travel already made lands before the click or key that follows it.
        flushTravel()

        if (expectClipboard) pendingClipPull = true

        val button = cmd["btn"]?.jsonPrimitive?.contentOrNull ?: "left"
        if (op == "btn_up") heldButton = null

        val payload = cmd.toString()
        // Status first: a socket still connecting queues what it is given, and the fallback would send it again.
        if (status == "connected" && ws?.send(payload) == true) {
            if (op == "btn_down") heldButton = button
            return
        }
        // Never press a button late or over a second path: its release could get there first.
        if (op == "btn_down") return
        if (op == "btn_up") releaseOwed = button
        // Fallback to HTTPS POST for discrete actions while WS is reconnecting.
        postCommandFallback(payload, expectClipboard)
    }

    /** Lets go of a held mouse button, now or as soon as the PC can be reached again. */
    fun releaseHeld() {
        val button = heldButton ?: return
        heldButton = null
        val payload = buttonUp(button)
        if (status != "connected" || ws?.send(payload) != true) {
            releaseOwed = button
            postCommandFallback(payload, false)
        }
    }

    private fun buttonUp(button: String): String = buildJsonObject {
        put("op", "btn_up")
        put("btn", button)
    }.toString()

    private fun flushTravel() {
        main.removeCallbacks(travelRunnable)
        travelScheduled = false
        val socket = ws
        // Travel made while out of reach is stale by the time the PC is back.
        if (status == "connected" && socket != null) {
            if (moveX != 0 || moveY != 0) socket.send(travel("move", moveX, moveY))
            if (scrollX != 0 || scrollY != 0) socket.send(travel("scroll", scrollX, scrollY))
            lastTravelSentAt = SystemClock.uptimeMillis()
        }
        moveX = 0
        moveY = 0
        scrollX = 0
        scrollY = 0
    }

    private fun travel(op: String, dx: Int, dy: Int): String = buildJsonObject {
        put("op", op)
        put("dx", dx)
        put("dy", dy)
    }.toString()

    fun consumePendingClipPull(): Boolean {
        val flag = pendingClipPull
        pendingClipPull = false
        return flag
    }

    fun shutdown() {
        flushTravel()
        releaseHeld()
        wantConnected = false
        main.removeCallbacks(reconnectRunnable)
        main.removeCallbacks(pingRunnable)
        ws?.close(1000, "client shutdown")
        ws = null
        client.dispatcher.executorService.shutdown()
    }

    private fun openWebSocket() {
        val target = prefs.activePc ?: run {
            wantConnected = false
            emitConn("disconnected", "")
            return
        }
        // The old socket may be dead without knowing it, so say it again once the new one is open.
        releaseOwed = heldButton ?: releaseOwed
        releaseHeld()
        ws?.cancel()
        ws = null
        main.removeCallbacks(pingRunnable)

        val wsUrl = toWsUrl(target.url) + "/v1/ws"
        val targetPcId = target.id
        emitConn("connecting", "")

        val request = Request.Builder()
            .url(wsUrl)
            .header("Authorization", "Bearer ${target.deviceToken}")
            .build()

        ws = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                main.post {
                    if (ws !== webSocket) return@post
                    backoffMs = 1_000L
                    emitConn("connected", "")
                    releaseOwed?.let { if (webSocket.send(buttonUp(it))) releaseOwed = null }
                    main.removeCallbacks(pingRunnable)
                    main.postDelayed(pingRunnable, 500L)
                }
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                if (ws !== webSocket) return
                handleServerEvent(text, webSocket, targetPcId)
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                main.post {
                    if (ws !== webSocket) return@post
                    ws = null
                    main.removeCallbacks(pingRunnable)
                    releaseOwed = heldButton ?: releaseOwed
                    heldButton = null
                    if (wantConnected) {
                        emitConn("disconnected", reason)
                        scheduleReconnect()
                    } else {
                        emitConn("disconnected", "")
                    }
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                val msg = when {
                    response?.code == 401 -> "Unauthorized — pair again"
                    response != null -> "HTTP ${response.code}"
                    else -> t.message ?: "Connection lost"
                }
                main.post {
                    if (ws !== webSocket) return@post
                    ws = null
                    main.removeCallbacks(pingRunnable)
                    releaseOwed = heldButton ?: releaseOwed
                    heldButton = null
                    if (response?.code == 401) {
                        wantConnected = false
                        emitConn("error", msg)
                    } else {
                        emitConn("error", msg)
                        if (wantConnected) scheduleReconnect()
                    }
                }
            }
        })
    }

    private fun handleServerEvent(raw: String, source: WebSocket, sourcePcId: String) {
        val obj = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return
        val kind = obj["kind"]?.jsonPrimitive?.contentOrNull.orEmpty()
        when (kind) {
            "state" -> {
                val stateEl = obj["state"] ?: return
                if (stateEl is JsonObject) {
                    val stateStr = stateEl.toString()
                    val host = stateEl["host"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    main.post {
                        if (ws !== source || prefs.activePcId != sourcePcId) return@post
                        if (host.isNotBlank() && host != prefs.hostName) {
                            prefs.hostName = host
                            emitConn(status, lastError)
                        }
                        onState(stateStr)
                    }
                }
            }

            "clipboard" -> {
                val text = obj["text"]?.jsonPrimitive?.contentOrNull.orEmpty()
                main.post {
                    if (ws !== source || prefs.activePcId != sourcePcId) return@post
                    onClipboard(text)
                }
            }

            "pong" -> {
                val ts = obj["ts"]?.jsonPrimitive?.longOrNull ?: lastPingSentAt
                if (ts > 0L) {
                    main.post {
                        if (ws !== source || prefs.activePcId != sourcePcId) return@post
                        latencyMs = (System.currentTimeMillis() - ts).coerceAtLeast(0L)
                        emitConn(status, lastError)
                    }
                }
            }

            "error" -> {
                val err = obj["error"]?.jsonPrimitive?.contentOrNull.orEmpty()
                if (err.isNotBlank()) {
                    main.post {
                        if (ws !== source || prefs.activePcId != sourcePcId) return@post
                        emitConn(status, err)
                        main.postDelayed(
                            { if (ws === source && lastError == err && status == "connected") emitConn(status, "") },
                            ERROR_SHOWN_MS,
                        )
                    }
                }
            }
        }
    }

    private fun postCommandFallback(payload: String, expectClipboard: Boolean) {
        val target = prefs.activePc ?: return
        val expectedPcId = target.id
        val request = Request.Builder()
            .url("${target.url}/v1/cmd")
            .header("Authorization", "Bearer ${target.deviceToken}")
            .post(payload.toRequestBody(jsonMedia))
            .build()

        client.newCall(request).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = Unit

            override fun onResponse(call: Call, response: Response) {
                response.use { res ->
                    if (!res.isSuccessful || !expectClipboard) return
                    val raw = res.body.string()
                    val obj = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return
                    val text = obj["text"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    main.post {
                        if (prefs.activePcId != expectedPcId) return@post
                        onClipboard(text)
                    }
                }
            }
        })
    }

    private fun scheduleReconnect() {
        main.removeCallbacks(reconnectRunnable)
        val delay = backoffMs
        backoffMs = min(backoffMs * 2L, MAX_BACKOFF_MS)
        main.postDelayed(reconnectRunnable, delay)
    }

    private fun emitConn(newStatus: String, error: String) {
        status = newStatus
        lastError = error
        val pcsArray = buildJsonArray {
            for (pc in prefs.pairedPcs()) {
                add(
                    buildJsonObject {
                        put("id", pc.id)
                        put("host", pc.hostName)
                        put("url", pc.url)
                    },
                )
            }
        }
        val payload = buildJsonObject {
            put("status", newStatus)
            put("active_id", prefs.activePcId)
            put("host", prefs.hostName)
            put("url", prefs.url)
            put("latency_ms", latencyMs)
            put("error", error)
            put("paired", prefs.isPaired)
            put("pair_busy", pairBusy)
            put("pair_error", pairError)
            put("pcs", pcsArray)
        }
        onConn(payload)
    }

    private fun normalizeBaseUrl(raw: String): String {
        val trimmed = raw.trim().trimEnd('/')
        if (trimmed.isBlank()) return ""
        return when {
            trimmed.startsWith("https://") || trimmed.startsWith("http://") -> trimmed
            else -> "https://$trimmed"
        }
    }

    private fun toWsUrl(baseUrl: String): String = when {
        baseUrl.startsWith("https://") -> "wss://" + baseUrl.removePrefix("https://")
        baseUrl.startsWith("http://") -> "ws://" + baseUrl.removePrefix("http://")
        else -> "wss://$baseUrl"
    }

    private fun defaultDeviceName(): String {
        val model = Build.MODEL?.trim().orEmpty()
        return if (model.isNotBlank()) model else "Android Phone"
    }

    companion object {
        private const val PING_INTERVAL_MS = 15_000L
        private const val MAX_BACKOFF_MS = 15_000L
        private const val MIN_HIGH_FREQ_MS = 8L // ~125 Hz max
        private const val ERROR_SHOWN_MS = 4_000L
    }
}
