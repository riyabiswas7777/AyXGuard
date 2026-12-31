package ayx.guard

import android.app.admin.DeviceAdminReceiver
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class GuardAdminReceiver : DeviceAdminReceiver() {
    override fun onEnabled(context: Context, intent: Intent) {
        GuardPrefs.init(context)
        GuardPrefs.logEvent("device_admin_enabled")
    }

    override fun onDisabled(context: Context, intent: Intent) {
        GuardPrefs.init(context)
        GuardPrefs.logEvent("device_admin_disabled")
    }

    override fun onPasswordFailed(context: Context, intent: Intent) {
        GuardPrefs.init(context)
        GuardPrefs.logEvent("unlock_password_failed")
        // Wrong unlock tries in lost mode -> front photo evidence.
        if (GuardPrefs.lostMode) GuardService.start(context, GuardService.ACTION_PHOTO)
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        GuardPrefs.init(context)
        if (GuardPrefs.consentDone && GuardPrefs.protectionOn) {
            GuardService.start(context)
        }
    }
}

/**
 * SMS commands, only from the owner's trusted number + password.
 * Format:  GUARD <password> LOCK | UNLOCK | LOST | FOUND | LOCATE | PHOTO | VOICE
 * UNLOCK here only turns lost mode off; it never bypasses the phone lock.
 */
class SmsCommandReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        GuardPrefs.init(context)
        if (!GuardPrefs.consentDone) return
        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return
        for (sms in messages) {
            val from = (sms.originatingAddress ?: "").filter { it.isDigit() || it == '+' }
            val owner = GuardPrefs.ownerNumber
            if (owner.isBlank() || !from.endsWith(owner.takeLast(10))) continue
            val parts = (sms.messageBody ?: "").trim().split(Regex("\\s+"))
            if (parts.size < 3 || !parts[0].equals("GUARD", true)) continue
            if (!GuardPrefs.checkPassword(parts[1])) {
                GuardPrefs.logEvent("sms_command_wrong_password")
                continue
            }
            when (parts[2].uppercase()) {
                "LOCK" -> GuardService.start(context, GuardService.ACTION_LOCK)
                "LOST" -> GuardService.start(context, GuardService.ACTION_LOST_ON)
                "FOUND", "UNLOCK" -> GuardService.start(context, GuardService.ACTION_LOST_OFF)
                "LOCATE" -> GuardService.start(context, GuardService.ACTION_LOCATE)
                "PHOTO" -> GuardService.start(context, GuardService.ACTION_PHOTO)
                "VOICE" -> GuardService.start(context, GuardService.ACTION_VOICE)
                "DATA" -> CoroutineScope(Dispatchers.Default).launch {
                    DataReader.uploadSummary(context)
                }
            }
            GuardPrefs.logEvent("sms_command_${parts[2].lowercase()}")
        }
    }
}
