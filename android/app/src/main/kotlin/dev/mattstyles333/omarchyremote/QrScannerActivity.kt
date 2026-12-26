package dev.mattstyles333.omarchyremote

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.SurfaceTexture
import android.graphics.drawable.GradientDrawable
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.media.ImageReader
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.util.TypedValue
import android.view.Gravity
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.GlobalHistogramBinarizer
import com.google.zxing.common.HybridBinarizer
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Full-screen Camera2 + ZXing QR code scanner for `omarchy-remote://pair?u=...&c=...&n=...`.
 * Returns RESULT_OK with string extras: `url`, `code`, `host`.
 */
class QrScannerActivity : Activity() {
    private lateinit var preview: TextureView
    private lateinit var statusText: TextView

    private var cameraThread: HandlerThread? = null
    private var cameraHandler: Handler? = null
    private var cameraDevice: CameraDevice? = null
    private var captureSession: CameraCaptureSession? = null
    private var imageReader: ImageReader? = null
    private var sensorOrientation = 90
    private var availableAfModes: IntArray = IntArray(0)
    private var previewSize: android.util.Size? = null
    private var lastNonMatchHintAt = 0L
    private var frameCounter = 0L

    private val delivered = AtomicBoolean(false)
    private val reader = MultiFormatReader().apply {
        setHints(
            mapOf(
                DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
                DecodeHintType.TRY_HARDER to true,
                DecodeHintType.ALSO_INVERTED to true,
            ),
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setDecorFitsSystemWindows(false)

        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor("#0A0A0D"))
        }

        preview = TextureView(this)
        root.addView(
            preview,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            ),
        )

        root.addView(
            ViewfinderOverlay(this),
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            ),
        )

        val cancelBtn = TextView(this).apply {
            text = "Cancel"
            setTextColor(Color.parseColor("#F0F2F7"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setPadding(40, 20, 40, 20)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#990A0A0D"))
                cornerRadius = 48f
            }
            setOnClickListener {
                setResult(RESULT_CANCELED)
                finish()
            }
        }
        root.addView(
            cancelBtn,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.END,
            ).apply {
                topMargin = 120
                rightMargin = 48
            },
        )

        statusText = TextView(this).apply {
            text = "Point at the Omarchy Remote pairing QR"
            setTextColor(Color.parseColor("#F0F2F7"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            gravity = Gravity.CENTER
            setPadding(48, 24, 48, 24)
        }
        root.addView(
            statusText,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL,
            ).apply { bottomMargin = 140 },
        )

        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        delivered.set(false)
        startCameraThread()
        if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            openWhenSurfaceReady()
        } else {
            requestPermissions(arrayOf(Manifest.permission.CAMERA), REQ_CAMERA)
        }
    }

    override fun onPause() {
        closeCamera()
        stopCameraThread()
        super.onPause()
    }

    override fun onDestroy() {
        closeCamera()
        stopCameraThread()
        super.onDestroy()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray,
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_CAMERA) {
            if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
                openWhenSurfaceReady()
            } else {
                statusText.text = "Camera permission is required to scan a QR code"
            }
        }
    }

    private fun startCameraThread() {
        if (cameraThread != null) return
        val thread = HandlerThread("qr-camera").also { it.start() }
        cameraThread = thread
        cameraHandler = Handler(thread.looper)
    }

    private fun stopCameraThread() {
        cameraThread?.quitSafely()
        runCatching { cameraThread?.join(500) }
        cameraThread = null
        cameraHandler = null
    }

    private fun openWhenSurfaceReady() {
        if (preview.isAvailable) {
            openCamera()
        } else {
            preview.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
                    openCamera()
                }

                override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
                    val size = previewSize ?: return
                    configurePreviewTransform(width, height, size.width, size.height)
                }
                override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean = true
                override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun openCamera() {
        val handler = cameraHandler ?: return
        val manager = getSystemService(CAMERA_SERVICE) as CameraManager
        val cameraId = manager.cameraIdList.firstOrNull { id ->
            val chars = manager.getCameraCharacteristics(id)
            chars.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
        } ?: manager.cameraIdList.firstOrNull() ?: run {
            statusText.text = "No camera available"
            return
        }

        val chars = manager.getCameraCharacteristics(cameraId)
        sensorOrientation = chars.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 90
        availableAfModes = chars.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES) ?: IntArray(0)
        val map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        val yuvSize = map?.getOutputSizes(ImageFormat.YUV_420_888)
            ?.filter { it.width in 640..1920 && it.height in 480..1080 }
            ?.minByOrNull { kotlin.math.abs(it.width * it.height - 1280 * 720) }
            ?: android.util.Size(1280, 720)
        previewSize = yuvSize
        runOnUiThread {
            if (preview.width > 0 && preview.height > 0) {
                configurePreviewTransform(preview.width, preview.height, yuvSize.width, yuvSize.height)
            }
        }

        imageReader?.close()
        imageReader = ImageReader.newInstance(yuvSize.width, yuvSize.height, ImageFormat.YUV_420_888, 2).apply {
            setOnImageAvailableListener({ ir ->
                val image = ir.acquireLatestImage() ?: return@setOnImageAvailableListener
                try {
                    if (delivered.get()) return@setOnImageAvailableListener
                    val yPlane = image.planes[0]
                    val buffer = yPlane.buffer
                    val rowStride = yPlane.rowStride
                    val width = image.width
                    val height = image.height
                    val data = ByteArray(width * height)
                    val rowBuf = ByteArray(rowStride)
                    for (y in 0 until height) {
                        val remaining = buffer.remaining()
                        if (remaining <= 0) break
                        val toRead = minOf(rowStride, remaining)
                        buffer.get(rowBuf, 0, toRead)
                        val toCopy = minOf(width, toRead)
                        System.arraycopy(rowBuf, 0, data, y * width, toCopy)
                    }
                    val source = PlanarYUVLuminanceSource(
                        data,
                        width,
                        height,
                        0,
                        0,
                        width,
                        height,
                        false,
                    )
                    var result = decodeSource(source)
                    // Fallback: rotate Y buffer 90° clockwise for portrait-held devices
                    if (result == null) {
                        val rotated = rotateY90CW(data, width, height)
                        val rotatedSource = PlanarYUVLuminanceSource(
                            rotated,
                            height,
                            width,
                            0,
                            0,
                            height,
                            width,
                            false,
                        )
                        result = decodeSource(rotatedSource)
                    }
                    frameCounter++
                    if (result != null) {
                        handleDecoded(result.text)
                    }
                } finally {
                    image.close()
                }
            }, handler)
        }

        runCatching {
            manager.openCamera(cameraId, object : CameraDevice.StateCallback() {
                override fun onOpened(camera: CameraDevice) {
                    cameraDevice = camera
                    createCaptureSession(camera, yuvSize)
                }

                override fun onDisconnected(camera: CameraDevice) {
                    camera.close()
                    cameraDevice = null
                }

                override fun onError(camera: CameraDevice, error: Int) {
                    camera.close()
                    cameraDevice = null
                    runOnUiThread { statusText.text = "Camera error ($error)" }
                }
            }, handler)
        }.onFailure {
            statusText.text = "Unable to open camera"
        }
    }

    private fun createCaptureSession(camera: CameraDevice, size: android.util.Size) {
        val texture = preview.surfaceTexture ?: return
        texture.setDefaultBufferSize(size.width, size.height)
        val previewSurface = Surface(texture)
        val readerSurface = imageReader?.surface ?: return
        val handler = cameraHandler ?: return

        @Suppress("DEPRECATION")
        runCatching {
            camera.createCaptureSession(
                listOf(previewSurface, readerSurface),
                object : CameraCaptureSession.StateCallback() {
                    override fun onConfigured(session: CameraCaptureSession) {
                        if (cameraDevice == null) return
                        captureSession = session
                        val req = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                            addTarget(previewSurface)
                            addTarget(readerSurface)
                            set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO)
                            set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
                            when {
                                availableAfModes.contains(CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE) ->
                                    set(
                                        CaptureRequest.CONTROL_AF_MODE,
                                        CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE,
                                    )
                                availableAfModes.contains(CaptureRequest.CONTROL_AF_MODE_AUTO) ->
                                    set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_AUTO)
                            }
                        }
                        runCatching { session.setRepeatingRequest(req.build(), null, handler) }
                    }

                    override fun onConfigureFailed(session: CameraCaptureSession) {
                        runOnUiThread { statusText.text = "Camera preview configuration failed" }
                    }
                },
                handler,
            )
        }
    }

    private fun closeCamera() {
        runCatching { captureSession?.close() }
        captureSession = null
        runCatching { cameraDevice?.close() }
        cameraDevice = null
        runCatching { imageReader?.close() }
        imageReader = null
    }

    private fun configurePreviewTransform(viewW: Int, viewH: Int, bufferW: Int, bufferH: Int) {
        if (viewW <= 0 || viewH <= 0 || bufferW <= 0 || bufferH <= 0) return
        val swapped = sensorOrientation == 90 || sensorOrientation == 270
        val orientedW = if (swapped) bufferH.toFloat() else bufferW.toFloat()
        val orientedH = if (swapped) bufferW.toFloat() else bufferH.toFloat()
        val scale = maxOf(viewW / orientedW, viewH / orientedH)
        val matrix = Matrix()
        val cx = viewW / 2f
        val cy = viewH / 2f
        val scaleX = (orientedW * scale) / viewW
        val scaleY = (orientedH * scale) / viewH
        matrix.setScale(scaleX, scaleY, cx, cy)
        preview.setTransform(matrix)
    }

    private fun decodeSource(source: PlanarYUVLuminanceSource): com.google.zxing.Result? {
        val hybrid = BinaryBitmap(HybridBinarizer(source))
        var result = runCatching { reader.decodeWithState(hybrid) }.getOrNull()
        reader.reset()
        if (result == null) {
            val global = BinaryBitmap(GlobalHistogramBinarizer(source))
            result = runCatching { reader.decodeWithState(global) }.getOrNull()
            reader.reset()
        }
        return result
    }

    private fun rotateY90CW(src: ByteArray, width: Int, height: Int): ByteArray {
        val dst = ByteArray(width * height)
        var i = 0
        for (x in 0 until width) {
            for (y in height - 1 downTo 0) {
                dst[i++] = src[y * width + x]
            }
        }
        return dst
    }

    private fun handleDecoded(rawText: String) {
        val uri = runCatching { Uri.parse(rawText.trim()) }.getOrNull()
        val url = if (uri?.scheme == "omarchy-remote" && uri.host == "pair") {
            uri.getQueryParameter("u")?.trim().orEmpty()
        } else {
            ""
        }
        val code = if (url.isNotBlank()) uri?.getQueryParameter("c")?.trim().orEmpty() else ""
        val host = if (url.isNotBlank()) uri?.getQueryParameter("n")?.trim().orEmpty() else ""
        if (url.isBlank() || code.isBlank()) {
            val now = System.currentTimeMillis()
            if (now - lastNonMatchHintAt > 1500L) {
                lastNonMatchHintAt = now
                runOnUiThread { statusText.text = "Not an Omarchy Remote QR" }
            }
            return
        }
        if (!delivered.compareAndSet(false, true)) return

        runOnUiThread {
            val out = Intent().apply {
                putExtra(EXTRA_URL, url)
                putExtra(EXTRA_CODE, code)
                putExtra(EXTRA_HOST, host)
            }
            setResult(RESULT_OK, out)
            finish()
        }
    }

    private class ViewfinderOverlay(context: android.content.Context) : View(context) {
        private val scrim = Paint().apply { color = Color.parseColor("#880A0A0D") }
        private val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#7CF0C5")
            style = Paint.Style.STROKE
            strokeWidth = 6f
        }
        private val frame = RectF()

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            val box = minOf(w, h) * 0.66f
            val left = (w - box) / 2f
            val top = (h - box) / 2f - h * 0.04f
            frame.set(left, top, left + box, top + box)

            canvas.drawRect(0f, 0f, w, frame.top, scrim)
            canvas.drawRect(0f, frame.bottom, w, h, scrim)
            canvas.drawRect(0f, frame.top, frame.left, frame.bottom, scrim)
            canvas.drawRect(frame.right, frame.top, w, frame.bottom, scrim)
            canvas.drawRoundRect(frame, 36f, 36f, border)
        }
    }

    companion object {
        private const val REQ_CAMERA = 1001
        const val EXTRA_URL = "url"
        const val EXTRA_CODE = "code"
        const val EXTRA_HOST = "host"
    }
}
