package ayx.guard

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID

/**
 * Owner settings. Password is never stored in plain text: salted SHA-256.
 * Everything here belongs to the phone owner who completed consent setup.
 */
object GuardPrefs {
    private lateinit var prefs: SharedPreferences

    fun init(context: Context) {
        if (::prefs.isInitialized) return
        val key = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
        prefs = EncryptedSharedPreferences.create(
            context, "ayx_guard", key,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    val consentDone: Boolean get() = prefs.getBoolean("consent", false)
    fun setConsent() { prefs.edit().putBoolean("consent", true).commit() }

    val hasPassword: Boolean get() = prefs.getString("pw_hash", null) != null

    /** Synchronous commit + read-back verify: apply() could be lost if the
     *  app was killed/crashed right after setup, so the password never saved. */
    fun setPassword(password: String): Boolean {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val ok = prefs.edit()
            .putString("pw_salt", salt.joinToString("") { "%02x".format(it) })
            .putString("pw_hash", hash(salt, password))
            .commit()
        return ok && checkPassword(password)
    }

    fun checkPassword(password: String): Boolean {
        val saltHex = prefs.getString("pw_salt", null) ?: return false
        val expected = prefs.getString("pw_hash", null) ?: return false
        val salt = saltHex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        return MessageDigest.isEqual(
            hash(salt, password).toByteArray(), expected.toByteArray(),
        )
    }

    private fun hash(salt: ByteArray, password: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(salt + password.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    /** Trusted number that may send SMS commands (owner's other phone). */
    var ownerNumber: String
        get() = prefs.getString("owner_number", "") ?: ""
        set(v) { prefs.edit().putString("owner_number", v.filter { it.isDigit() || it == '+' }).commit() }

    var protectionOn: Boolean
        get() = prefs.getBoolean("protection", false)
        set(v) = prefs.edit().putBoolean("protection", v).apply()

    var lostMode: Boolean
        get() = prefs.getBoolean("lost_mode", false)
        set(v) = prefs.edit().putBoolean("lost_mode", v).apply()

    fun installId(): String = prefs.getString("install_id", null)
        ?: UUID.randomUUID().toString().also { prefs.edit().putString("install_id", it).apply() }

    /** Backend account ID (username) created in app. */
    var username: String
        get() = prefs.getString("username", "") ?: ""
        set(v) { prefs.edit().putString("username", v.trim().lowercase()).commit() }

    /** Guard account token (location/commands), separate from the watch JWT. */
    var guardToken: String?
        get() = prefs.getString("guard_token", null)
        set(v) = prefs.edit().putString("guard_token", v).apply()

    var jwt: String?
        get() = prefs.getString("jwt", null)
        set(v) = prefs.edit().putString("jwt", v).apply()

    var expiresAtMs: Long
        get() = prefs.getLong("expires_at_ms", 0)
        set(v) = prefs.edit().putLong("expires_at_ms", v).apply()

    var serverOffsetMs: Long
        get() = prefs.getLong("server_offset_ms", 0)
        set(v) = prefs.edit().putLong("server_offset_ms", v).apply()

    fun lockedApps(): Set<String> = prefs.getStringSet("locked_apps", emptySet()) ?: emptySet()
    fun setAppLocked(pkg: String, locked: Boolean) {
        val set = lockedApps().toMutableSet()
        if (locked) set.add(pkg) else set.remove(pkg)
        prefs.edit().putStringSet("locked_apps", set).apply()
    }

    /** App-lock session: package unlocked until screen off / timeout. */
    @Volatile var unlockedPkg: String? = null
    @Volatile var unlockedUntilMs: Long = 0

    fun logEvent(event: String) {
        val old = prefs.getString("events", "") ?: ""
        val line = "${System.currentTimeMillis()} $event"
        prefs.edit().putString("events", (line + "\n" + old).take(8000)).apply()
    }

    fun events(): String = prefs.getString("events", "") ?: ""
}
