package ayx.guard

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * Owner-enabled notification history: title/text of notifications on the
 * owner's own phone, uploaded to owner's imayx.in panel. Only active after
 * the owner grants Notification Access in system settings.
 */
class GuardNotificationListener : NotificationListenerService() {
    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        sbn ?: return
        GuardPrefs.init(this)
        if (!GuardPrefs.consentDone || !GuardPrefs.protectionOn) return
        if (sbn.packageName == packageName) return
        val extras = sbn.notification.extras
        val title = extras.getCharSequence("android.title")?.toString().orEmpty()
        val text = extras.getCharSequence("android.text")?.toString().orEmpty()
        if (title.isBlank() && text.isBlank()) return
        CoroutineScope(Dispatchers.Default).launch {
            Backend.post(
                "/guard/event",
                JSONObject()
                    .put("type", "notification")
                    .put("detail", "${sbn.packageName} | $title | $text")
                    .put("ts", System.currentTimeMillis()),
            )
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {}
}
