package ayx.guard

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject

/**
 * Ads unlock, same imayx.in watch-time backend as AyX Paste/Enhance.
 * Server is source of truth; phone clock change cannot unlock.
 * Defaults: first install 90 min free, 1 ad = 120 min (changeable from the admin panel).
 * Note: watch-time lock only locks the app UI. Anti-theft protection
 * (location/commands) keeps running even when UI time is over.
 */
data class WatchState(
    val remainingSeconds: Long = 0,
    val rewardMinutes: Int = 120,
    val freeTrialMinutes: Int = 90,
    val campaignUrl: String = "",
    val synced: Boolean = false,
) {
    val isLocked: Boolean get() = synced && remainingSeconds <= 0
}

object WatchManager {
    private val _state = MutableStateFlow(WatchState())
    val state: StateFlow<WatchState> = _state

    fun tick() {
        val nowServer = System.currentTimeMillis() + GuardPrefs.serverOffsetMs
        val remaining = maxOf(0L, (GuardPrefs.expiresAtMs - nowServer) / 1000)
        _state.value = _state.value.copy(remainingSeconds = remaining)
    }

    private fun apply(json: JSONObject) {
        val serverNow = json.optLong("server_now_ms", 0)
        if (serverNow > 0) GuardPrefs.serverOffsetMs = serverNow - System.currentTimeMillis()
        GuardPrefs.expiresAtMs = json.optLong("expires_at_ms", GuardPrefs.expiresAtMs)
        val ad = json.optJSONObject("ad_config") ?: JSONObject()
        val settings = json.optJSONObject("settings")
        _state.value = WatchState(
            rewardMinutes = json.optInt("reward_minutes_per_ad",
                settings?.optInt("reward_minutes_per_ad", 120) ?: 120),
            freeTrialMinutes = json.optInt("free_trial_minutes",
                settings?.optInt("free_trial_minutes", 90) ?: 90),
            campaignUrl = ad.optString("campaign_url"),
            synced = true,
        )
        tick()
    }

    suspend fun register(): Boolean {
        val body = JSONObject()
            .put("install_id", GuardPrefs.installId())
            .put("app", "ayx_guard")
        val json = Backend.post("/device/register", body, auth = false) ?: return false
        json.optString("token").takeIf { it.isNotBlank() }?.let { GuardPrefs.jwt = it }
        apply(json)
        return true
    }

    suspend fun sync(): Boolean {
        if (GuardPrefs.jwt.isNullOrBlank()) return register()
        val json = Backend.get("/watch/status") ?: return false
        apply(json)
        return true
    }

    /** Returns campaign URL to open for the ad, or null. TODO(ad-sdk): rewarded SDK. */
    suspend fun startAd(): String? {
        val json = Backend.post("/ads/start", JSONObject()) ?: return null
        val ad = json.optJSONObject("ad_config") ?: JSONObject()
        return ad.optString("campaign_url").ifBlank { _state.value.campaignUrl }
            .ifBlank { "https://imayx.in/watch/" }
    }

    suspend fun awaitUnlock(previousExpiresAtMs: Long): Boolean {
        repeat(15) {
            if (sync() && GuardPrefs.expiresAtMs > previousExpiresAtMs &&
                _state.value.remainingSeconds > 0
            ) return true
            delay(2_000)
        }
        return _state.value.remainingSeconds > 0
    }

    fun formatRemaining(seconds: Long): String = when {
        seconds <= 0 -> "Locked"
        seconds >= 3600 -> "${seconds / 3600}h ${(seconds % 3600) / 60}m left"
        seconds >= 60 -> "${seconds / 60}m left"
        else -> "${seconds}s left"
    }
}
