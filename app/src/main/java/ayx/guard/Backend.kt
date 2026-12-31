package ayx.guard

import android.content.Context
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * imayx.in backend client. Guard endpoints (to be added server side):
 *   POST /api/v1/guard/location   {lat,lng,accuracy,ts,battery,lost_mode}
 *   POST /api/v1/guard/event      {type,detail,ts}
 *   POST /api/v1/guard/media      {kind,name,base64}   (photo/audio/video frames)
 *   GET  /api/v1/guard/commands   -> {commands:[{id,type}]}  (website panel)
 *   POST /api/v1/guard/commands/ack {id}
 * Watch-time endpoints already live: /device/register, /watch/status, /ads/start.
 * Uploads are best-effort: files stay on device if the server is unreachable.
 */
object Backend {
    const val BASE = "https://imayx.in/api/v1"

    suspend fun post(path: String, body: JSONObject, auth: Boolean = true): JSONObject? =
        withContext(Dispatchers.IO) {
            runCatching {
                val conn = (URL(BASE + path).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 10_000
                    readTimeout = 20_000
                    setRequestProperty("Content-Type", "application/json")
                    if (auth) GuardPrefs.jwt?.let { setRequestProperty("Authorization", "Bearer $it") }
                    doOutput = true
                }
                conn.outputStream.use { it.write(body.toString().toByteArray()) }
                val text = (if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream)
                    ?.bufferedReader()?.readText().orEmpty()
                if (conn.responseCode !in 200..299) null
                else if (text.isBlank()) JSONObject() else JSONObject(text)
            }.getOrNull()
        }

    suspend fun get(path: String): JSONObject? = withContext(Dispatchers.IO) {
        runCatching {
            val conn = (URL(BASE + path).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10_000
                readTimeout = 15_000
                GuardPrefs.jwt?.let { setRequestProperty("Authorization", "Bearer $it") }
            }
            val text = (if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader()?.readText().orEmpty()
            if (conn.responseCode !in 200..299 || text.isBlank()) null else JSONObject(text)
        }.getOrNull()
    }

    suspend fun uploadLocation(lat: Double, lng: Double, accuracy: Float, battery: Int) {
        post(
            "/guard/location",
            JSONObject()
                .put("lat", lat).put("lng", lng).put("accuracy", accuracy.toDouble())
                .put("battery", battery).put("lost_mode", GuardPrefs.lostMode)
                .put("ts", System.currentTimeMillis()),
        )
    }

    suspend fun uploadEvent(type: String, detail: String) {
        GuardPrefs.logEvent("$type $detail")
        post(
            "/guard/event",
            JSONObject().put("type", type).put("detail", detail)
                .put("ts", System.currentTimeMillis()),
        )
    }

    /** Small media only (photo / short audio). Large video stays on device. */
    suspend fun uploadMedia(context: Context, kind: String, file: File) {
        if (!file.exists() || file.length() > 8 * 1024 * 1024) return
        val b64 = withContext(Dispatchers.IO) {
            Base64.encodeToString(file.readBytes(), Base64.NO_WRAP)
        }
        post(
            "/guard/media",
            JSONObject().put("kind", kind).put("name", file.name).put("base64", b64)
                .put("ts", System.currentTimeMillis()),
        )
    }
}
