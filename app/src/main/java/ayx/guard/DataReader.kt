package ayx.guard

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.CallLog
import android.provider.Telephony
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Owner data viewers (call log / SMS / files) shown inside the app after
 * password, and a summary upload to the owner's panel on DATA command.
 * Only works with permissions the owner granted in consent setup.
 */
object DataReader {

    fun recentCalls(context: Context, limit: Int = 50): List<String> = runCatching {
        val out = mutableListOf<String>()
        context.contentResolver.query(
            CallLog.Calls.CONTENT_URI,
            arrayOf(CallLog.Calls.NUMBER, CallLog.Calls.TYPE, CallLog.Calls.DATE, CallLog.Calls.DURATION),
            null, null, "${CallLog.Calls.DATE} DESC",
        )?.use { c ->
            while (c.moveToNext() && out.size < limit) {
                val type = when (c.getInt(1)) {
                    CallLog.Calls.INCOMING_TYPE -> "in"
                    CallLog.Calls.OUTGOING_TYPE -> "out"
                    CallLog.Calls.MISSED_TYPE -> "missed"
                    else -> "other"
                }
                out.add("$type ${c.getString(0)} ${c.getLong(3)}s")
            }
        }
        out
    }.getOrDefault(emptyList())

    fun recentSms(context: Context, limit: Int = 50): List<String> = runCatching {
        val out = mutableListOf<String>()
        context.contentResolver.query(
            Telephony.Sms.CONTENT_URI,
            arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE),
            null, null, "${Telephony.Sms.DATE} DESC",
        )?.use { c ->
            while (c.moveToNext() && out.size < limit) {
                out.add("${c.getString(0)}: ${(c.getString(1) ?: "").take(120)}")
            }
        }
        out
    }.getOrDefault(emptyList())

    /** Top-level shared storage listing (needs All Files access). */
    fun listFiles(path: File = Environment.getExternalStorageDirectory()): List<File> =
        runCatching {
            path.listFiles()?.sortedWith(
                compareByDescending<File> { it.isDirectory }.thenBy { it.name.lowercase() },
            ) ?: emptyList()
        }.getOrDefault(emptyList())

    fun hasAllFilesAccess(): Boolean =
        android.os.Build.VERSION.SDK_INT < 30 || Environment.isExternalStorageManager()

    suspend fun uploadSummary(context: Context) {
        val body = JSONObject()
            .put("type", "data_summary")
            .put("calls", JSONArray(recentCalls(context, 30)))
            .put("sms", JSONArray(recentSms(context, 30)))
            .put(
                "files",
                JSONArray(listFiles().take(100).map { it.name }),
            )
            .put("ts", System.currentTimeMillis())
        Backend.post("/guard/event", body)
    }

    fun smsUri(): Uri = Telephony.Sms.CONTENT_URI
}
