package dev.mattstyles333.omarchyremote

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.widget.TextView
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.bloodlang.ui.BloodView
import java.time.LocalTime
import kotlin.math.abs

/**
 * Thin Android host for the Blood `libremote.so` UI.
 * Handles lifecycle, OkHttp/WS transport, QR scanning, clipboard, haptics, and multi-finger trackpad gestures.
 */
class MainActivity : Activity() {
    private val json = Json { ignoreUnknownKeys = true }
    private lateinit var prefs: Prefs
    private lateinit var remote: RemoteClient
    private var bloodView: BloodView? = null

    // Buffer external slice events posted before BloodView.onAttachedToWindow creates its worker.
    private val pendingSlices = LinkedHashMap<Int, String>()
    private val pendingMulti = ArrayDeque<String>()
    private var lastStateJson: String? = null
    private var lastClipboardJson: String? = null

    // Multi-finger trackpad state
    private var multiActive = false
    private var multiMaxPointers = 0
    private var multiMoved = false
    private var multiStartX = 0f
    private var multiStartY = 0f
    private var multiLastX = 0f
    private var multiLastY = 0f
    private var multiSwipeSent = false

    // Scroll travel under one dp, kept for the next move.
    private var scrollCarryX = 0f
    private var scrollCarryY = 0f
    private var multiCount = 0

    private var network: Network? = null
    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(available: Network) {
            val before = network
            network = available
            // Moved between Wi-Fi and mobile data: the old socket is dead but may not know it yet.
            if (before != null && before != available && prefs.isPaired && !remote.isPairing) {
                remote.connect()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setDecorFitsSystemWindows(false)
        prefs = Prefs(this)
        Bridge.activity = this

        remote = RemoteClient(
            prefs = prefs,
            onConn = { connObj -> postJson(Bridge.SLICE_CONN, connObj.toString()) },
            onState = { stateJson -> postJson(Bridge.SLICE_STATE, stateJson) },
            onClipboard = { text ->
                postJson(
                    Bridge.SLICE_CLIPBOARD,
                    buildJsonObject { put("text", text) }.toString(),
                )
                if (remote.consumePendingClipPull()) {
                    copyToAndroidClipboard(text)
                }
            },
            onResetHost = {
                lastStateJson = null
                lastClipboardJson = null
                pendingSlices.remove(Bridge.SLICE_STATE)
                pendingSlices.remove(Bridge.SLICE_CLIPBOARD)
            },
        )

        getSystemService(ConnectivityManager::class.java)
            .registerDefaultNetworkCallback(networkCallback, Handler(Looper.getMainLooper()))

        val libOk = try {
            System.loadLibrary("remote")
            true
        } catch (_: UnsatisfiedLinkError) {
            false
        }
        Bridge.loaded = libOk

        if (libOk) {
            val view = BloodView(this)
            view.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) {
                    pushPrefs()
                    remote.pushCurrentConn()
                    lastStateJson?.let { postJson(Bridge.SLICE_STATE, it) }
                    lastClipboardJson?.let { postJson(Bridge.SLICE_CLIPBOARD, it) }
                    flushPendingEvents()
                    v.post { flushPendingEvents() }
                }

                override fun onViewDetachedFromWindow(v: View) = Unit
            })
            bloodView = view
            setContentView(view)
        } else {
            setContentView(
                TextView(this).apply {
                    text = "Omarchy Remote UI library (libremote.so) is not bundled in this build."
                    setTextColor(Color.parseColor("#F0F2F7"))
                    setBackgroundColor(Color.parseColor("#0A0A0D"))
                    gravity = Gravity.CENTER
                    setPadding(48, 48, 48, 48)
                },
            )
        }
    }

    override fun onResume() {
        super.onResume()
        Bridge.activity = this
        pushPrefs()
        remote.pushCurrentConn()
        flushPendingEvents()
        if (prefs.isPaired && !remote.isPairing && !remote.isConnecting) {
            remote.connect()
        }
    }

    override fun onPause() {
        remote.releaseHeld()
        super.onPause()
    }

    override fun onDestroy() {
        getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(networkCallback)
        if (Bridge.activity === this) Bridge.activity = null
        remote.shutdown()
        super.onDestroy()
    }

    @Deprecated("Using startActivityForResult to stay free of extra fragments/compat dependencies.")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_QR_SCAN && resultCode == RESULT_OK && data != null) {
            val url = data.getStringExtra(QrScannerActivity.EXTRA_URL).orEmpty()
            val code = data.getStringExtra(QrScannerActivity.EXTRA_CODE).orEmpty()
            if (url.isNotBlank() && code.isNotBlank()) {
                remote.pair(url, code)
            }
        }
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        val view = bloodView ?: return super.dispatchTouchEvent(ev)
        val density = resources.displayMetrics.density

        when (ev.actionMasked) {
            MotionEvent.ACTION_POINTER_DOWN -> {
                if (ev.pointerCount >= 2 && isInsideTrackpad(ev, density)) {
                    val cx = avgX(ev)
                    val cy = avgY(ev)
                    if (!multiActive) {
                        multiActive = true
                        multiMoved = false
                        multiSwipeSent = false
                        multiStartX = cx
                        multiStartY = cy
                        multiLastX = cx
                        multiLastY = cy
                        multiCount = ev.pointerCount
                        scrollCarryX = 0f
                        scrollCarryY = 0f
                        // Cancel BloodView's single-finger drag so it doesn't move the cursor during scroll.
                        // One pointer only: BloodView takes a two-pointer event for a pinch and would keep a drag held.
                        val cancel = MotionEvent.obtain(ev.downTime, ev.eventTime, MotionEvent.ACTION_CANCEL, ev.x, ev.y, ev.metaState)
                        view.dispatchTouchEvent(cancel)
                        cancel.recycle()
                    }
                    multiMaxPointers = maxOf(multiMaxPointers, ev.pointerCount)
                    return true
                }
            }

            MotionEvent.ACTION_MOVE -> {
                if (multiActive) {
                    val cx = avgX(ev)
                    val cy = avgY(ev)
                    if (ev.pointerCount != multiCount) {
                        // A finger came or went: the centre jumped, the fingers did not.
                        multiCount = ev.pointerCount
                        multiStartX += cx - multiLastX
                        multiStartY += cy - multiLastY
                        multiLastX = cx
                        multiLastY = cy
                        return true
                    }
                    val dx = cx - multiLastX
                    val dy = cy - multiLastY
                    val totalDx = cx - multiStartX
                    val totalDy = cy - multiStartY
                    multiLastX = cx
                    multiLastY = cy

                    if (abs(totalDx) > 12f * density || abs(totalDy) > 12f * density) {
                        multiMoved = true
                    }

                    if (multiMaxPointers >= 3) {
                        if (!multiSwipeSent && abs(totalDx) > 48f * density) {
                            multiSwipeSent = true
                            val dir = if (totalDx > 0f) 1 else -1
                            postJson(
                                Bridge.SLICE_MULTI,
                                buildJsonObject {
                                    put("kind", "three_swipe")
                                    put("dx", 0)
                                    put("dy", 0)
                                    put("dir", dir)
                                }.toString(),
                            )
                            buzz("ws")
                        }
                    } else if (ev.pointerCount >= 2) {
                        scrollCarryX += dx / density
                        scrollCarryY += dy / density
                        val sdx = scrollCarryX.toInt()
                        val sdy = scrollCarryY.toInt()
                        scrollCarryX -= sdx
                        scrollCarryY -= sdy
                        if (sdx != 0 || sdy != 0) {
                            postJson(
                                Bridge.SLICE_MULTI,
                                buildJsonObject {
                                    put("kind", "scroll")
                                    put("dx", sdx)
                                    put("dy", sdy)
                                    put("dir", 0)
                                }.toString(),
                            )
                        }
                    }
                    return true
                }
            }

            MotionEvent.ACTION_POINTER_UP -> {
                if (multiActive) return true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (multiActive) {
                    if (ev.actionMasked == MotionEvent.ACTION_UP && !multiMoved && multiMaxPointers == 2) {
                        postJson(
                            Bridge.SLICE_MULTI,
                            buildJsonObject {
                                put("kind", "two_tap")
                                put("dx", 0)
                                put("dy", 0)
                                put("dir", 0)
                            }.toString(),
                        )
                    }
                    multiActive = false
                    multiMaxPointers = 0
                    multiMoved = false
                    multiSwipeSent = false
                    return true
                }
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    internal fun onCommand(bytes: ByteArray) {
        val raw = bytes.toString(Charsets.UTF_8)
        val obj = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return
        when (obj["do"]?.jsonPrimitive?.contentOrNull.orEmpty()) {
            "cmd" -> {
                val cmd = obj["cmd"]?.jsonObject ?: return
                remote.sendCommand(cmd)
            }

            "pair_scan" -> launchQrScanner()

            "pair_paste" -> {
                val text = readAndroidClipboard().orEmpty()
                val pair = parsePairingPayload(text)
                if (pair != null) {
                    remote.pair(pair.first, pair.second)
                } else {
                    remote.reportPairError("Copy a pairing link from Omarchy Remote first")
                }
            }

            "pair_manual" -> {
                val url = obj["url"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val code = obj["code"]?.jsonPrimitive?.contentOrNull.orEmpty()
                remote.pair(url, code)
            }

            "clear_pair_error" -> remote.clearPairError()

            "select_pc" -> {
                val pcId = obj["pc_id"]?.jsonPrimitive?.contentOrNull.orEmpty()
                if (pcId.isNotBlank()) remote.selectPc(pcId)
            }

            "remove_pc" -> {
                val pcId = obj["pc_id"]?.jsonPrimitive?.contentOrNull.orEmpty()
                if (pcId.isNotBlank()) remote.removePc(pcId)
            }

            "reconnect" -> remote.connect()
            "disconnect" -> remote.disconnect()
            "unpair" -> {
                lastStateJson = null
                lastClipboardJson = null
                remote.unpair()
            }

            "clip_pull" -> {
                val cmd = buildJsonObject { put("op", "clip_get") }
                remote.sendCommand(cmd, expectClipboard = true)
            }

            "clip_push" -> {
                val text = readAndroidClipboard()
                if (text != null) {
                    val cmd = buildJsonObject {
                        put("op", "clip_set")
                        put("text", text)
                    }
                    remote.sendCommand(cmd)
                }
            }

            "set_pref" -> {
                obj["theme"]?.jsonPrimitive?.contentOrNull?.let { prefs.theme = it }
                obj["sensitivity"]?.jsonPrimitive?.floatOrNull?.let { prefs.sensitivity = it }
                obj["natural_scroll"]?.jsonPrimitive?.booleanOrNull?.let { prefs.naturalScroll = it }
                obj["haptics"]?.jsonPrimitive?.booleanOrNull?.let { prefs.haptics = it }
                pushPrefs()
            }

            "buzz" -> {
                val kind = obj["kind"]?.jsonPrimitive?.contentOrNull.orEmpty()
                buzz(kind)
            }
        }
    }

    private fun launchQrScanner() {
        val options = GmsBarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
            .build()
        runCatching {
            GmsBarcodeScanning.getClient(this, options)
                .startScan()
                .addOnSuccessListener { barcode -> handleScannedQr(barcode.rawValue.orEmpty()) }
                .addOnFailureListener { launchFallbackCameraScanner() }
                .addOnCanceledListener { /* user cancelled cleanly */ }
        }.onFailure {
            launchFallbackCameraScanner()
        }
    }

    private fun launchFallbackCameraScanner() {
        @Suppress("DEPRECATION")
        startActivityForResult(Intent(this, QrScannerActivity::class.java), REQ_QR_SCAN)
    }

    private fun handleScannedQr(raw: String) {
        val pair = parsePairingPayload(raw)
        if (pair != null) {
            remote.pair(pair.first, pair.second)
        } else {
            remote.reportPairError("Scanned QR is not an Omarchy Remote code")
        }
    }

    private fun parsePairingPayload(raw: String): Pair<String, String>? {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return null
        val uri = runCatching { Uri.parse(trimmed) }.getOrNull()
        if (uri?.scheme == "omarchy-remote" && uri.host == "pair") {
            val url = uri.getQueryParameter("u")?.trim().orEmpty()
            val code = uri.getQueryParameter("c")?.trim().orEmpty()
            if (url.isNotBlank() && code.isNotBlank()) return url to code
        }
        val obj = runCatching { json.parseToJsonElement(trimmed).jsonObject }.getOrNull() ?: return null
        val url = obj["url"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val code = (obj["pair"] ?: obj["code"])?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        return if (url.isNotBlank() && code.isNotBlank()) url to code else null
    }

    private fun pushPrefs() {
        val hour = LocalTime.now().hour
        val payload = buildJsonObject {
            put("theme", prefs.theme)
            put("sensitivity", prefs.sensitivity)
            put("natural_scroll", prefs.naturalScroll)
            put("haptics", prefs.haptics)
            put("hour", hour)
        }
        postJson(Bridge.SLICE_PREFS, payload.toString())
    }

    private fun postJson(code: Int, jsonText: String) {
        if (code == Bridge.SLICE_STATE) lastStateJson = jsonText
        else if (code == Bridge.SLICE_CLIPBOARD) lastClipboardJson = jsonText
        val view = bloodView
        if (view != null && view.postEvent(code, jsonText.toByteArray(Charsets.UTF_8))) {
            if (code != Bridge.SLICE_MULTI) pendingSlices.remove(code)
            return
        }
        if (code == Bridge.SLICE_MULTI) {
            if (pendingMulti.size >= MAX_PENDING_MULTI) pendingMulti.removeFirst()
            pendingMulti.addLast(jsonText)
        } else {
            pendingSlices[code] = jsonText
        }
    }

    private fun flushPendingEvents() {
        val view = bloodView ?: return
        if (pendingSlices.isNotEmpty()) {
            val iter = pendingSlices.entries.iterator()
            while (iter.hasNext()) {
                val entry = iter.next()
                if (!view.postEvent(entry.key, entry.value.toByteArray(Charsets.UTF_8))) {
                    return
                }
                iter.remove()
            }
        }
        while (pendingMulti.isNotEmpty()) {
            val next = pendingMulti.first()
            if (!view.postEvent(Bridge.SLICE_MULTI, next.toByteArray(Charsets.UTF_8))) {
                return
            }
            pendingMulti.removeFirst()
        }
    }

    private fun copyToAndroidClipboard(text: String) {
        val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("Omarchy Remote", text))
    }

    private fun readAndroidClipboard(): String? {
        val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        val clip = cm.primaryClip ?: return null
        if (clip.itemCount == 0) return null
        return clip.getItemAt(0).coerceToText(this)?.toString()
    }

    private fun buzz(kind: String) {
        if (!prefs.haptics) return
        val view = bloodView ?: window.decorView
        val constant = when (kind) {
            "hold" -> HapticFeedbackConstants.LONG_PRESS
            "ws" -> HapticFeedbackConstants.CONTEXT_CLICK
            "tick" -> HapticFeedbackConstants.CLOCK_TICK
            else -> HapticFeedbackConstants.VIRTUAL_KEY
        }
        view.performHapticFeedback(constant)
    }

    private fun isInsideTrackpad(ev: MotionEvent, density: Float): Boolean {
        val bounds = Bridge.safePadRect()
        if (bounds == 0L) return false
        val left = (bounds ushr 48).toInt()
        val top = (bounds ushr 32).toInt() and 0xFFFF
        val width = (bounds ushr 16).toInt() and 0xFFFF
        val height = bounds.toInt() and 0xFFFF
        if (width <= 0 || height <= 0) return false
        val atX = avgX(ev) / density * 16f
        val atY = avgY(ev) / density * 16f
        return atX >= left && atX < left + width && atY >= top && atY < top + height
    }

    private fun avgX(ev: MotionEvent): Float {
        var sum = 0f
        for (i in 0 until ev.pointerCount) sum += ev.getX(i)
        return sum / ev.pointerCount
    }

    private fun avgY(ev: MotionEvent): Float {
        var sum = 0f
        for (i in 0 until ev.pointerCount) sum += ev.getY(i)
        return sum / ev.pointerCount
    }

    companion object {
        private const val REQ_QR_SCAN = 2001
        private const val MAX_PENDING_MULTI = 16
    }
}
