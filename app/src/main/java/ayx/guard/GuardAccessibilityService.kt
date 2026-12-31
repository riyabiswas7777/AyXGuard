package ayx.guard

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent

/**
 * App lock only: watches which package comes to foreground.
 * canRetrieveWindowContent=false in config — screen content is never read.
 */
class GuardAccessibilityService : AccessibilityService() {
    override fun onServiceConnected() {
        GuardPrefs.init(this)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg == packageName || pkg == "com.android.systemui") return
        GuardPrefs.init(this)
        if (!GuardPrefs.consentDone) return
        if (pkg !in GuardPrefs.lockedApps()) return
        if (GuardPrefs.unlockedPkg == pkg &&
            System.currentTimeMillis() < GuardPrefs.unlockedUntilMs
        ) return
        startActivity(
            Intent(this, LockActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                putExtra(LockActivity.EXTRA_PKG, pkg)
            },
        )
    }

    override fun onInterrupt() {}
}
