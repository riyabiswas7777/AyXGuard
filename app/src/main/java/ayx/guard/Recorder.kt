package ayx.guard

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import java.io.File

/**
 * Voice + video recording for lost mode / owner test. Always started from
 * the foreground GuardService with a visible notification; Android mic /
 * camera indicators also show. Files stay in app-private storage.
 */
object Recorder {
    private var recorder: MediaRecorder? = null
    private var currentFile: File? = null
    val isRecording: Boolean get() = recorder != null

    @Suppress("DEPRECATION")
    private fun newRecorder(context: Context): MediaRecorder =
        if (Build.VERSION.SDK_INT >= 31) MediaRecorder(context) else MediaRecorder()

    fun startAudio(context: Context, seconds: Int = 60): File? {
        stop()
        val dir = File(context.filesDir, "guard_media").apply { mkdirs() }
        val file = File(dir, "voice_${System.currentTimeMillis()}.m4a")
        return runCatching {
            recorder = newRecorder(context).apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioSamplingRate(44100)
                setMaxDuration(seconds * 1000)
                setOutputFile(file.absolutePath)
                prepare(); start()
            }
            currentFile = file
            file
        }.getOrElse { recorder = null; null }
    }

    /** Video needs a surface; use front camera via Camera2 in GuardService frames
     *  for "live" view, and this audio+photo combo for evidence. Full video
     *  recording surface is wired in ScreenRecordActivity (screen) and
     *  TODO(video): CameraX VideoCapture surface for rear/front video file. */
    fun stop(): File? {
        val file = currentFile
        runCatching { recorder?.stop() }
        runCatching { recorder?.release() }
        recorder = null
        currentFile = null
        return file?.takeIf { it.exists() && it.length() > 0 }
    }
}
