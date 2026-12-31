package ayx.guard

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.Manifest
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Always-visible foreground protection service (notification is never hidden).
 * - Location upload to imayx.in (normal: 15 min, lost mode: 1 min)
 * - Website panel commands poll: lock / unlock-lost / locate / photo /
 *   voice / live-frames / siren-off etc.
 * - Live camera = front photo frames every 5s uploaded while lost mode on
 *   (TODO(live): WebRTC stream when the backend is ready).
 */
class GuardService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var loop: Job? = null
    private var lastLocation: Location? = null

    private val locationListener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            lastLocation = location
            scope.launch {
                Backend.uploadLocation(
                    location.latitude, location.longitude,
                    location.accuracy, batteryPercent(),
                )
            }
        }
        @Deprecated("deprecated") override fun onStatusChanged(p: String?, s: Int, e: Bundle?) {}
        override fun onProviderEnabled(provider: String) {}
        override fun onProviderDisabled(provider: String) {}
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        GuardPrefs.init(this)
        createChannel()
        startForegroundCompat()
        startLocation()
        startLoop()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_LOCK -> lockNow()
            ACTION_PHOTO -> takePhoto()
            ACTION_VOICE -> recordVoice()
            ACTION_LOCATE -> pushLastLocation()
            ACTION_LOST_ON -> { GuardPrefs.lostMode = true; restartLocation(); takePhoto() }
            ACTION_LOST_OFF -> { GuardPrefs.lostMode = false; restartLocation() }
        }
        updateNotification()
        return START_STICKY
    }

    override fun onDestroy() {
        loop?.cancel()
        runCatching {
            (getSystemService(LOCATION_SERVICE) as LocationManager)
                .removeUpdates(locationListener)
        }
        super.onDestroy()
    }

    private fun startLoop() {
        if (loop?.isActive == true) return
        loop = scope.launch {
            while (isActive) {
                pollCommands()
                if (GuardPrefs.lostMode) {
                    // Live frames while lost.
                    takePhoto()
                    delay(60_000)
                } else {
                    delay(120_000)
                }
            }
        }
    }

    private suspend fun pollCommands() {
        val json = Backend.get("/guard/commands") ?: return
        val arr = json.optJSONArray("commands") ?: return
        for (i in 0 until arr.length()) {
            val cmd = arr.optJSONObject(i) ?: continue
            val id = cmd.optString("id")
            when (cmd.optString("type")) {
                "lock" -> lockNow()
                "lost_on" -> { GuardPrefs.lostMode = true; restartLocation(); takePhoto() }
                "lost_off" -> { GuardPrefs.lostMode = false; restartLocation() }
                "locate" -> pushLastLocation()
                "photo" -> takePhoto()
                "voice" -> recordVoice()
                "data" -> scope.launch { DataReader.uploadSummary(this@GuardService) }
            }
            if (id.isNotBlank()) {
                Backend.post("/guard/commands/ack", org.json.JSONObject().put("id", id))
            }
        }
        updateNotification()
    }

    fun lockNow() {
        val dpm = getSystemService(DEVICE_POLICY_SERVICE) as DevicePolicyManager
        val admin = ComponentName(this, GuardAdminReceiver::class.java)
        if (dpm.isAdminActive(admin)) {
            runCatching { dpm.lockNow() }
            scope.launch { Backend.uploadEvent("lock", "device locked by command") }
        }
    }

    private fun takePhoto() {
        PhotoCapture.captureFront(this) { file ->
            if (file != null) scope.launch { Backend.uploadMedia(this@GuardService, "photo", file) }
        }
    }

    private fun recordVoice() {
        Recorder.startAudio(this, 60) ?: return
        scope.launch {
            delay(62_000)
            Recorder.stop()?.let { Backend.uploadMedia(this@GuardService, "voice", it) }
        }
    }

    private fun pushLastLocation() {
        val loc = lastLocation ?: return
        scope.launch {
            Backend.uploadLocation(loc.latitude, loc.longitude, loc.accuracy, batteryPercent())
        }
    }

    @SuppressLint("MissingPermission")
    private fun startLocation() {
        val lm = getSystemService(LOCATION_SERVICE) as LocationManager
        val interval = if (GuardPrefs.lostMode) 60_000L else 15 * 60_000L
        for (provider in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) {
            runCatching {
                lm.requestLocationUpdates(provider, interval, 25f, locationListener)
                lm.getLastKnownLocation(provider)?.let { lastLocation = it }
            }
        }
        pushLastLocation()
    }

    private fun restartLocation() {
        runCatching {
            (getSystemService(LOCATION_SERVICE) as LocationManager)
                .removeUpdates(locationListener)
        }
        startLocation()
    }

    private fun batteryPercent(): Int {
        val intent = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        return if (level >= 0) level * 100 / scale else -1
    }

    private fun createChannel() {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "AyX Guard protection", NotificationManager.IMPORTANCE_LOW)
                .apply { description = "Shows while anti-theft protection is on" },
        )
    }

    private fun notification(): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val text = if (GuardPrefs.lostMode) "LOST MODE ON — location sharing with owner"
        else "Protection on — location ready for owner"
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentTitle("AyX Guard")
            .setContentText(text)
            .setOngoing(true)
            .setContentIntent(open)
            .build()
    }

    private fun startForegroundCompat() {
        if (Build.VERSION.SDK_INT < 34) {
            startForeground(1001, notification()); return
        }
        val hasLocation = checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        // Location FGS type crashes (SecurityException) when location permission
        // is not granted / app not eligible. Fall back to specialUse type.
        val types = if (hasLocation) listOf(
            ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION,
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
        ) else listOf(ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        for (type in types) {
            try { startForeground(1001, notification(), type); return }
            catch (e: Exception) { /* try next type */ }
        }
        stopSelf()
    }

    private fun updateNotification() {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(1001, notification())
    }

    companion object {
        private const val CHANNEL = "ayx_guard"
        const val ACTION_LOCK = "ayx.guard.LOCK"
        const val ACTION_PHOTO = "ayx.guard.PHOTO"
        const val ACTION_VOICE = "ayx.guard.VOICE"
        const val ACTION_LOCATE = "ayx.guard.LOCATE"
        const val ACTION_LOST_ON = "ayx.guard.LOST_ON"
        const val ACTION_LOST_OFF = "ayx.guard.LOST_OFF"

        fun start(context: Context, action: String? = null) {
            val intent = Intent(context, GuardService::class.java).apply {
                if (action != null) this.action = action
            }
            try {
                if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(intent)
                else context.startService(intent)
            } catch (e: Exception) { /* background FGS start not allowed; next foreground open retries */ }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, GuardService::class.java))
        }
    }
}
