package ayx.guard

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import java.io.File

/**
 * Screen recording with the system MediaProjection consent dialog every
 * time (Android rule — the screen cannot be recorded without consent).
 * Owner taps record in the app, the system dialog appears, then recording
 * starts and the file is saved to app-private storage and uploaded.
 */
class ScreenRecordActivity : Activity() {
    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var recorder: MediaRecorder? = null
    private var outFile: File? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        GuardPrefs.init(this)
        val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        @Suppress("DEPRECATION")
        startActivityForResult(mpm.createScreenCaptureIntent(), REQ)
    }

    @Deprecated("deprecated")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQ || resultCode != RESULT_OK || data == null) {
            Toast.makeText(this, "Screen recording cancelled", Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        projection = mpm.getMediaProjection(resultCode, data)
        val metrics = resources.displayMetrics
        val dir = File(filesDir, "guard_media").apply { mkdirs() }
        outFile = File(dir, "screen_${System.currentTimeMillis()}.mp4")
        @Suppress("DEPRECATION")
        val rec = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(this) else MediaRecorder()
        recorder = rec.apply {
            setVideoSource(MediaRecorder.VideoSource.SURFACE)
            setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            setVideoEncoder(MediaRecorder.VideoEncoder.H264)
            setVideoSize(metrics.widthPixels, metrics.heightPixels)
            setVideoFrameRate(30)
            setVideoEncodingBitRate(4_000_000)
            setMaxDuration(120_000)
            setOutputFile(outFile!!.absolutePath)
            prepare()
        }
        virtualDisplay = projection?.createVirtualDisplay(
            "AyXGuardScreen", metrics.widthPixels, metrics.heightPixels,
            metrics.densityDpi, DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            recorder?.surface, null, null,
        )
        recorder?.start()
        Toast.makeText(this, "Screen recording in progress (2 min)", Toast.LENGTH_LONG).show()
        // Go to the background; stop after 2 min and upload.
        moveTaskToBack(true)
        Thread {
            Thread.sleep(122_000)
            runOnUiThread { stopAndFinish() }
        }.start()
    }

    private fun stopAndFinish() {
        runCatching { recorder?.stop() }
        runCatching { recorder?.release() }
        runCatching { virtualDisplay?.release() }
        runCatching { projection?.stop() }
        outFile?.let { file ->
            GuardPrefs.logEvent("screen_recorded ${file.name}")
            Thread {
                kotlinx.coroutines.runBlocking {
                    Backend.uploadMedia(this@ScreenRecordActivity, "screen", file)
                }
            }.start()
        }
        finish()
    }

    companion object { private const val REQ = 7001 }
}
