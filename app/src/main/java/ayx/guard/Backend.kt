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

    private fun tokenFor(path: String): String? =
        if (path.startsWith("/guard/")) GuardPrefs.guardToken else GuardPrefs.jwt

    /** Status + body, for showing account register/login errors. */
    suspend fun postRaw(path: String, body: JSONObject): Pair<Int, JSONObject?> =
        withContext(Dispatchers.IO) {
            runCatching {
                val conn = (URL(BASE + path).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 10_000
                    readTimeout = 20_000
                    setRequestProperty("Content-Type", "application/json")
                    doOutput = true
                }
                conn.outputStream.use { it.write(body.toString().toByteArray()) }
                val text = (if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream)
                    ?.bufferedReader()?.readText().orEmpty()
                conn.responseCode to if (text.isBlank()) null else runCatching { JSONObject(text) }.getOrNull()
            }.getOrDefault(0 to null)
        }

    /** Create a backend account with ID + password (or log in). Null = success. */
    suspend fun accountAuth(username: String, password: String, register: Boolean): String? {
        val body = JSONObject()
            .put("username", username.trim().lowercase())
            .put("password", password)
            .put("install_id", GuardPrefs.installId())
            .put("device_name", android.os.Build.MODEL ?: "")
        val path = if (register) "/guard/account/register" else "/guard/account/login"
        val (code, json) = postRaw(path, body)
        if (code in 200..299 && json != null) {
            GuardPrefs.username = json.optString("username", username)
            GuardPrefs.guardToken = json.optString("token").ifBlank { null }
            return if (GuardPrefs.guardToken.isNullOrBlank()) "Server token not received" else null
        }
        if (code == 0) return "No internet/server connection. Retry later from the Dashboard"
        val errCode = json?.optJSONObject("error")?.optString("code").orEmpty()
        return when (errCode) {
            "username_taken" -> "This ID already exists. Log in or choose another ID"
            "invalid_login" -> "Wrong ID or password"
            "invalid_username" -> "ID must be 3-32 characters, only a-z 0-9 _ . -"
            "weak_password" -> "Password must be at least 6 characters"
            else -> "Server error ($code). Please retry later"
        }
    }

    suspend fun post(path: String, body: JSONObject, auth: Boolean = true): JSONObject? =
        withContext(Dispatchers.IO) {
            runCatching {
                val conn = (URL(BASE + path).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 10_000
                    readTimeout = 20_000
                    setRequestProperty("Content-Type", "application/json")
                    if (auth) tokenFor(path)?.let { setRequestProperty("Authorization", "Bearer $it") }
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
                tokenFor(path)?.let { setRequestProperty("Authorization", "Bearer $it") }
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
