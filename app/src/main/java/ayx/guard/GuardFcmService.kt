package ayx.guard

import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Remote commands from imayx.in panel via FCM data message:
 * {command: lock|lost_on|lost_off|locate|photo|voice|data}
 * Needs google-services.json + plugin for real delivery; without it the
 * service simply polls /guard/commands from GuardService.
 */
class GuardFcmService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        GuardPrefs.init(this)
        CoroutineScope(Dispatchers.Default).launch {
            Backend.post(
                "/device/fcm-token",
                org.json.JSONObject().put("fcm_token", token),
            )
        }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        GuardPrefs.init(this)
        if (!GuardPrefs.consentDone || !GuardPrefs.protectionOn) return
        when (message.data["command"]) {
            "lock" -> GuardService.start(this, GuardService.ACTION_LOCK)
            "lost_on" -> GuardService.start(this, GuardService.ACTION_LOST_ON)
            "lost_off" -> GuardService.start(this, GuardService.ACTION_LOST_OFF)
            "locate" -> GuardService.start(this, GuardService.ACTION_LOCATE)
            "photo" -> GuardService.start(this, GuardService.ACTION_PHOTO)
            "voice" -> GuardService.start(this, GuardService.ACTION_VOICE)
            "data" -> CoroutineScope(Dispatchers.Default).launch {
                DataReader.uploadSummary(this@GuardFcmService)
            }
        }
    }
}
