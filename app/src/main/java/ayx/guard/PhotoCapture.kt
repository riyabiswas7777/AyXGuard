package ayx.guard

import android.annotation.SuppressLint
import android.content.Context
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import java.io.File

/**
 * Front-camera photo for lost mode. Android shows the camera indicator
 * while capturing; nothing is hidden from the system.
 */
object PhotoCapture {
    @SuppressLint("MissingPermission")
    fun captureFront(context: Context, onDone: (File?) -> Unit) {
        val manager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val cameraId = manager.cameraIdList.firstOrNull { id ->
            manager.getCameraCharacteristics(id)
                .get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_FRONT
        } ?: manager.cameraIdList.firstOrNull()
        if (cameraId == null) { onDone(null); return }

        val thread = HandlerThread("guard-camera").apply { start() }
        val handler = Handler(thread.looper)
        val reader = ImageReader.newInstance(1280, 960, android.graphics.ImageFormat.JPEG, 1)
        var finished = false
        fun finish(file: File?) {
            if (finished) return
            finished = true
            runCatching { reader.close() }
            thread.quitSafely()
            onDone(file)
        }
        reader.setOnImageAvailableListener({ r ->
            val image = r.acquireLatestImage()
            if (image == null) { finish(null); return@setOnImageAvailableListener }
            val buffer = image.planes[0].buffer
            val bytes = ByteArray(buffer.remaining()).also { buffer.get(it) }
            image.close()
            val dir = File(context.filesDir, "guard_media").apply { mkdirs() }
            val file = File(dir, "photo_${System.currentTimeMillis()}.jpg")
            runCatching { file.writeBytes(bytes) }
                .onSuccess { finish(file) }
                .onFailure { finish(null) }
        }, handler)

        runCatching {
            manager.openCamera(cameraId, object : CameraDevice.StateCallback() {
                override fun onOpened(camera: CameraDevice) {
                    runCatching {
                        camera.createCaptureSession(
                            listOf(reader.surface),
                            object : CameraCaptureSession.StateCallback() {
                                override fun onConfigured(session: CameraCaptureSession) {
                                    val req = camera.createCaptureRequest(
                                        CameraDevice.TEMPLATE_STILL_CAPTURE,
                                    ).apply {
                                        addTarget(reader.surface)
                                        set(
                                            android.hardware.camera2.CaptureRequest.CONTROL_AF_MODE,
                                            android.hardware.camera2.CaptureRequest
                                                .CONTROL_AF_MODE_CONTINUOUS_PICTURE,
                                        )
                                    }.build()
                                    session.capture(req, null, handler)
                                }
                                override fun onConfigureFailed(session: CameraCaptureSession) {
                                    camera.close(); finish(null)
                                }
                            },
                            handler,
                        )
                    }.onFailure { camera.close(); finish(null) }
                }
                override fun onDisconnected(camera: CameraDevice) { camera.close(); finish(null) }
                override fun onError(camera: CameraDevice, error: Int) { camera.close(); finish(null) }
            }, handler)
        }.onFailure { finish(null) }

        handler.postDelayed({ finish(null) }, 15_000)
    }
}
