package ayx.guard

import android.Manifest
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val Bg = Color.Black
private val Card = Color(0xFF14171D)
private val CardBorder = Color(0xFF232833)
private val Accent = Color(0xFF00E676)
private val Sub = Color(0xFF9AA3B2)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        GuardPrefs.init(this)
        setContent { GuardApp() }
    }
}

@Composable
private fun GuardCard(content: @Composable ColumnScope.() -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (pressed) 0.98f else 1f,
        spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium),
        label = "press",
    )
    Column(
        Modifier
            .fillMaxWidth()
            .scale(scale)
            .clip(RoundedCornerShape(22.dp))
            .background(Card)
            .border(1.dp, CardBorder, RoundedCornerShape(22.dp))
            .clickable(interaction, null) {}
            .padding(18.dp),
        content = content,
    )
}

@Composable
private fun PillHeader(remaining: String) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(50.dp)
            .clip(RoundedCornerShape(25.dp))
            .background(Card)
            .border(1.dp, CardBorder, RoundedCornerShape(25.dp))
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text("🛡 AyX Guard", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Box(
            Modifier.clip(RoundedCornerShape(16.dp)).background(Color(0xFF0B2E1B))
                .padding(horizontal = 12.dp, vertical = 5.dp),
        ) { Text(remaining, color = Accent, fontSize = 13.sp, fontWeight = FontWeight.Bold) }
    }
}

@Composable
private fun GreenButton(text: String, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(containerColor = Accent),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth().height(52.dp),
    ) { Text(text, color = Color.Black, fontWeight = FontWeight.Bold) }
}

@Composable
private fun DarkButton(text: String, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1C1F26)),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth().height(50.dp),
    ) { Text(text, color = Color.White) }
}

@Composable
private fun guardFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = Color.White, unfocusedTextColor = Color.White,
    focusedLabelColor = Accent, unfocusedLabelColor = Sub,
    focusedBorderColor = Accent, unfocusedBorderColor = CardBorder,
    cursorColor = Accent,
    focusedContainerColor = Color(0xFF0D1016), unfocusedContainerColor = Color(0xFF0D1016),
)

private fun hasPerm(context: Context, perm: String): Boolean =
    ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED

private fun isAdminActive(context: Context): Boolean {
    val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
    return dpm.isAdminActive(ComponentName(context, GuardAdminReceiver::class.java))
}

@Composable
private fun GuardApp() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val watch by WatchManager.state.collectAsState()
    var consent by remember { mutableStateOf(GuardPrefs.consentDone) }
    var refresh by remember { mutableStateOf(0) }

    LaunchedEffect(Unit) {
        WatchManager.sync()
        while (true) { delay(1000); WatchManager.tick() }
    }
    LaunchedEffect(Unit) {
        while (true) { delay(60_000); WatchManager.sync() }
    }

    Column(Modifier.fillMaxSize().background(Bg).padding(16.dp)) {
        PillHeader(WatchManager.formatRemaining(watch.remainingSeconds))
        Spacer(Modifier.height(14.dp))
        when {
            !consent -> ConsentSetup(onDone = { consent = true; refresh++ })
            watch.isLocked -> AdsLockScreen(watch)
            else -> Dashboard(refresh) { refresh++ }
        }
    }
}

@Composable
private fun ConsentSetup(onDone: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var agree by remember { mutableStateOf(false) }
    var username by remember { mutableStateOf(GuardPrefs.username) }
    var busy by remember { mutableStateOf(false) }
    var password by remember { mutableStateOf("") }
    var password2 by remember { mutableStateOf("") }
    var ownerNumber by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }

    LazyColumn(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            GuardCard {
                Text("Setup — for your own phone only", color = Color.White,
                    fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                Text(
                    "AyX Guard is anti-theft protection for your own phone. " +
                        "You are setting it up yourself, so please read everything first:\n\n" +
                        "• Location will be sent to the imayx.in panel (to find the phone if it is stolen)\n" +
                        "• In lost mode, front photos, voice recordings and live frames will go to the owner panel\n" +
                        "• Call log, SMS and notifications will be visible on the owner panel\n" +
                        "• With Device Admin on, the app cannot be uninstalled; a password is needed to turn it off\n" +
                        "• App lock needs Accessibility (it does not read screen content)\n" +
                        "• The protection notification will always be visible; nothing is hidden\n\n" +
                        "Installing this on someone else's phone without their permission is wrong and may be illegal.",
                    color = Sub, fontSize = 14.sp,
                )
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(
                        checked = agree, onCheckedChange = { agree = it },
                        colors = SwitchDefaults.colors(checkedThumbColor = Color.Black, checkedTrackColor = Accent, uncheckedThumbColor = Sub, uncheckedTrackColor = Color(0xFF1C1F26)),
                    )
                    Text("This is my own phone and I understand",
                        color = Color.White, modifier = Modifier.padding(start = 8.dp))
                }
            }
        }
        item {
            GuardCard {
                Text("Backend account ID + password", color = Color.White, fontWeight = FontWeight.Bold)
                Text("Create your ID and password — log in to the website panel with this ID " +
                    "to get location, photos and commands. The same password is used for app lock, " +
                    "turning off admin and SMS commands. Please remember it.",
                    color = Sub, fontSize = 13.sp)
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(username, { username = it }, label = { Text("Account ID (username)") },
                    singleLine = true, modifier = Modifier.fillMaxWidth(), colors = guardFieldColors(), shape = RoundedCornerShape(14.dp))
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(password, { password = it }, label = { Text("Password") },
                    visualTransformation = PasswordVisualTransformation(), singleLine = true,
                    modifier = Modifier.fillMaxWidth(), colors = guardFieldColors(), shape = RoundedCornerShape(14.dp))
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(password2, { password2 = it }, label = { Text("Password again") },
                    visualTransformation = PasswordVisualTransformation(), singleLine = true,
                    modifier = Modifier.fillMaxWidth(), colors = guardFieldColors(), shape = RoundedCornerShape(14.dp))
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(ownerNumber, { ownerNumber = it },
                    label = { Text("Trusted number (for SMS commands)") },
                    singleLine = true, modifier = Modifier.fillMaxWidth(), colors = guardFieldColors(), shape = RoundedCornerShape(14.dp))
                if (error.isNotBlank()) {
                    Text(error, color = Color(0xFFFF5252), modifier = Modifier.padding(top = 8.dp))
                }
                Spacer(Modifier.height(12.dp))
                GreenButton(if (busy) "Creating account…" else "Create ID + complete setup") {
                    when {
                        busy -> {}
                        !agree -> error = "Please agree first"
                        username.trim().length < 3 -> error = "Account ID must be at least 3 characters"
                        password.length < 6 -> error = "Password must be at least 6 characters"
                        password != password2 -> error = "Passwords do not match"
                        ownerNumber.filter { it.isDigit() }.length < 10 ->
                            error = "Enter a valid trusted number"
                        else -> {
                            // Save the device-admin password on this phone FIRST.
                            // It must not depend on the backend: a server error
                            // (e.g. 404 before deploy) used to skip the save.
                            if (!GuardPrefs.setPassword(password)) {
                                error = "Password could not be saved, please retry"
                            } else {
                                GuardPrefs.username = username
                                GuardPrefs.ownerNumber = ownerNumber
                                GuardPrefs.setConsent()
                                busy = true; error = ""
                                scope.launch {
                                    var err = Backend.accountAuth(username, password, register = true)
                                    if (err != null && err.contains("already exists")) {
                                        err = Backend.accountAuth(username, password, register = false)
                                    }
                                    busy = false
                                    // Setup is complete locally either way; if the
                                    // backend failed, the dashboard account card
                                    // shows "not connected" and can retry.
                                    onDone()
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                DarkButton("Already have an ID — log in") {
                    if (busy) return@DarkButton
                    when {
                        !agree -> error = "Please agree first"
                        username.trim().length < 3 -> error = "Enter your account ID"
                        password.length < 6 -> error = "Enter your password (at least 6 characters)"
                        ownerNumber.filter { it.isDigit() }.length < 10 ->
                            error = "Enter a valid trusted number"
                        else -> {
                            if (!GuardPrefs.setPassword(password)) {
                                error = "Password could not be saved, please retry"
                            } else {
                                GuardPrefs.username = username
                                GuardPrefs.ownerNumber = ownerNumber
                                GuardPrefs.setConsent()
                                busy = true; error = ""
                                scope.launch {
                                    Backend.accountAuth(username, password, register = false)
                                    busy = false
                                    onDone()
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AdsLockScreen(watch: WatchState) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        GuardCard {
            Text("⏰ Time over", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Text(
                "Watch 1 ad to get ${watch.rewardMinutes / 60} hr free. " +
                    "Protection (location/commands) is still on; only the app screen is locked.",
                color = Sub,
            )
            Spacer(Modifier.height(14.dp))
            GreenButton(if (busy) "Opening ad…" else "Watch 1 ad — ${watch.rewardMinutes / 60} hr unlock") {
                if (busy) return@GreenButton
                busy = true
                scope.launch {
                    val previous = GuardPrefs.expiresAtMs
                    val url = WatchManager.startAd()
                    if (url != null) {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                        msg = "Come back after the ad; checking unlock…"
                        if (!WatchManager.awaitUnlock(previous)) {
                            msg = "Not unlocked yet. Watch the full ad, then retry"
                        }
                    } else msg = "Check your internet connection, then retry"
                    busy = false
                }
            }
            if (msg.isNotBlank()) Text(msg, color = Accent, modifier = Modifier.padding(top = 10.dp))
        }
    }
}

@Composable
private fun AccountCard(bump: () -> Unit) {
    val scope = rememberCoroutineScope()
    var username by remember { mutableStateOf(GuardPrefs.username) }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf("") }
    val connected = !GuardPrefs.guardToken.isNullOrBlank()
    GuardCard {
        Text("Backend account", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        if (connected) {
            Text("ID: ${GuardPrefs.username} — connected ✓\nLog in to the website panel with this ID for location, photos and commands.",
                color = Sub, fontSize = 13.sp)
        } else {
            Text("Account not connected. Create one with an ID + password or log in, " +
                "so location and photos can reach the website panel.", color = Sub, fontSize = 13.sp)
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(username, { username = it }, label = { Text("Account ID") },
                singleLine = true, modifier = Modifier.fillMaxWidth(), colors = guardFieldColors(), shape = RoundedCornerShape(14.dp))
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(password, { password = it }, label = { Text("Password") },
                visualTransformation = PasswordVisualTransformation(), singleLine = true,
                modifier = Modifier.fillMaxWidth(), colors = guardFieldColors(), shape = RoundedCornerShape(14.dp))
            Spacer(Modifier.height(10.dp))
            GreenButton(if (busy) "Wait…" else "Create ID (register)") {
                if (busy) return@GreenButton
                busy = true
                scope.launch {
                    val err = Backend.accountAuth(username, password, register = true)
                    busy = false
                    if (err == null) {
                        GuardPrefs.username = username
                        GuardPrefs.setPassword(password)
                    }
                    msg = err ?: "Account created, connected ✓ Password saved on this phone"
                    if (err == null) bump()
                }
            }
            Spacer(Modifier.height(8.dp))
            DarkButton("Log in") {
                if (busy) return@DarkButton
                busy = true
                scope.launch {
                    val err = Backend.accountAuth(username, password, register = false)
                    busy = false
                    if (err == null) {
                        GuardPrefs.username = username
                        GuardPrefs.setPassword(password)
                    }
                    msg = err ?: "Logged in, connected ✓ Password saved on this phone"
                    if (err == null) bump()
                }
            }
        }
        if (msg.isNotBlank()) Text(msg, color = Accent, modifier = Modifier.padding(top = 8.dp))
    }
}

@Composable
private fun Dashboard(refresh: Int, bump: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var protection by remember(refresh) { mutableStateOf(GuardPrefs.protectionOn) }
    var lost by remember(refresh) { mutableStateOf(GuardPrefs.lostMode) }
    var showApps by remember { mutableStateOf(false) }
    var showData by remember { mutableStateOf("") }
    var pwDialog by remember { mutableStateOf("") } // "admin_off" etc
    var pw by remember { mutableStateOf("") }
    var curPw by remember { mutableStateOf("") }
    var newPw by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf("") }

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { bump() }

    val launchableApps = remember(refresh, showApps) {
        if (!showApps) emptyList()
        else {
            val pm = context.packageManager
            pm.getInstalledApplications(PackageManager.GET_META_DATA)
                .filter { pm.getLaunchIntentForPackage(it.packageName) != null }
                .filter { it.packageName != context.packageName }
                .sortedBy { pm.getApplicationLabel(it).toString().lowercase() }
                .take(120)
        }
    }

    fun requestAll() {
        val perms = mutableListOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.CAMERA,
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.RECEIVE_SMS,
            Manifest.permission.READ_SMS,
            Manifest.permission.READ_CALL_LOG,
        )
        if (Build.VERSION.SDK_INT >= 33) perms.add(Manifest.permission.POST_NOTIFICATIONS)
        permLauncher.launch(perms.toTypedArray())
    }

    LazyColumn(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item { AccountCard(bump) }
        item {
            GuardCard {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Protection", color = Color.White, fontSize = 18.sp,
                            fontWeight = FontWeight.Bold)
                        Text(
                            if (protection) "ON — location + commands are running"
                            else "OFF — if the phone is stolen, nothing will be available",
                            color = Sub, fontSize = 13.sp,
                        )
                    }
                    Switch(
                        checked = protection,
                        onCheckedChange = { on ->
                            protection = on
                            GuardPrefs.protectionOn = on
                            if (on) GuardService.start(context) else GuardService.stop(context)
                        },
                        colors = SwitchDefaults.colors(checkedThumbColor = Color.Black, checkedTrackColor = Accent, uncheckedThumbColor = Sub, uncheckedTrackColor = Color(0xFF1C1F26)),
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Lost mode", color = Color.White, fontWeight = FontWeight.Bold)
                        Text("Turn ON if the phone is lost/stolen — fast location + photo frames",
                            color = Sub, fontSize = 13.sp)
                    }
                    Switch(
                        checked = lost,
                        onCheckedChange = { on ->
                            lost = on
                            GuardService.start(
                                context,
                                if (on) GuardService.ACTION_LOST_ON else GuardService.ACTION_LOST_OFF,
                            )
                        },
                        colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = Color(0xFFFF5252), uncheckedThumbColor = Sub, uncheckedTrackColor = Color(0xFF1C1F26)),
                    )
                }
                if (msg.isNotBlank()) Text(msg, color = Accent, modifier = Modifier.padding(top = 8.dp))
            }
        }

        item {
            GuardCard {
                Text("Permissions", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                val rows = listOf(
                    "Location" to hasPerm(context, Manifest.permission.ACCESS_FINE_LOCATION),
                    "Camera" to hasPerm(context, Manifest.permission.CAMERA),
                    "Microphone" to hasPerm(context, Manifest.permission.RECORD_AUDIO),
                    "SMS read/receive" to hasPerm(context, Manifest.permission.READ_SMS),
                    "Call log" to hasPerm(context, Manifest.permission.READ_CALL_LOG),
                    "Device Admin (uninstall block)" to isAdminActive(context),
                    "All files" to DataReader.hasAllFilesAccess(),
                )
                rows.forEach { (name, ok) ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp),
                        horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(name, color = Color.White, fontSize = 14.sp)
                        Text(if (ok) "ON ✓" else "OFF", color = if (ok) Accent else Color(0xFFFF5252),
                            fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    }
                }
                Spacer(Modifier.height(10.dp))
                GreenButton("Grant all permissions") { requestAll() }
                Spacer(Modifier.height(8.dp))
                DarkButton("Background location (Always allow)") {
                    if (Build.VERSION.SDK_INT >= 29) {
                        permLauncher.launch(arrayOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION))
                    }
                }
                Spacer(Modifier.height(8.dp))
                DarkButton("Turn ON Device Admin") {
                    val intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
                        putExtra(
                            DevicePolicyManager.EXTRA_DEVICE_ADMIN,
                            ComponentName(context, GuardAdminReceiver::class.java),
                        )
                        putExtra(
                            DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                            "For AyX Guard uninstall block + remote lock",
                        )
                    }
                    context.startActivity(intent)
                }
                Spacer(Modifier.height(8.dp))
                DarkButton("Turn ON Accessibility (app lock)") {
                    context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                }
                Spacer(Modifier.height(8.dp))
                DarkButton("Turn ON notification access") {
                    context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                }
                Spacer(Modifier.height(8.dp))
                DarkButton("Grant all files access") {
                    if (Build.VERSION.SDK_INT >= 30) {
                        runCatching {
                            context.startActivity(
                                Intent(
                                    Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                    Uri.parse("package:${context.packageName}"),
                                ),
                            )
                        }
                    }
                }
            }
        }

        item {
            GuardCard {
                Text("Test / actions", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(10.dp))
                DarkButton("📍 Send location now") {
                    GuardService.start(context, GuardService.ACTION_LOCATE); msg = "Location sent"
                }
                Spacer(Modifier.height(8.dp))
                DarkButton("📸 Take front photo") {
                    GuardService.start(context, GuardService.ACTION_PHOTO); msg = "Photo taken; it will appear on the panel"
                }
                Spacer(Modifier.height(8.dp))
                DarkButton("🎙 Voice recording 60s") {
                    GuardService.start(context, GuardService.ACTION_VOICE); msg = "Recording in progress"
                }
                Spacer(Modifier.height(8.dp))
                DarkButton("🖥 Screen recording") {
                    context.startActivity(Intent(context, ScreenRecordActivity::class.java))
                }
                Spacer(Modifier.height(8.dp))
                DarkButton("🔒 Lock phone (test)") {
                    GuardService.start(context, GuardService.ACTION_LOCK)
                }
                Spacer(Modifier.height(8.dp))
                DarkButton("🌐 Open website panel") {
                    context.startActivity(
                        Intent(Intent.ACTION_VIEW, Uri.parse("https://imayx.in/admin/ayx-group/")),
                    )
                }
            }
        }

        item {
            GuardCard {
                Text("App lock", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text("A locked app will ask for your password when opened. Accessibility must be ON.",
                    color = Sub, fontSize = 13.sp)
                Spacer(Modifier.height(10.dp))
                DarkButton(if (showApps) "Hide list" else "Choose apps") {
                    showApps = !showApps
                }
            }
        }
        if (showApps) {
            items(launchableApps) { app ->
                val label = context.packageManager.getApplicationLabel(app).toString()
                var locked by remember(app.packageName, refresh) {
                    mutableStateOf(app.packageName in GuardPrefs.lockedApps())
                }
                GuardCard {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(label, color = Color.White, modifier = Modifier.weight(1f))
                        Switch(
                            checked = locked,
                            onCheckedChange = { on ->
                                locked = on
                                GuardPrefs.setAppLocked(app.packageName, on)
                            },
                            colors = SwitchDefaults.colors(checkedThumbColor = Color.Black, checkedTrackColor = Accent, uncheckedThumbColor = Sub, uncheckedTrackColor = Color(0xFF1C1F26)),
                        )
                    }
                }
            }
        }

        item {
            GuardCard {
                Text("My data", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(10.dp))
                DarkButton("View call log") { showData = "calls" }
                Spacer(Modifier.height(8.dp))
                DarkButton("View SMS") { showData = "sms" }
                Spacer(Modifier.height(8.dp))
                DarkButton("View files") { showData = "files" }
                Spacer(Modifier.height(8.dp))
                DarkButton("View events") { showData = "events" }
                if (showData.isNotBlank()) {
                    Spacer(Modifier.height(10.dp))
                    val lines = when (showData) {
                        "calls" -> DataReader.recentCalls(context)
                        "sms" -> DataReader.recentSms(context)
                        "files" -> DataReader.listFiles().take(60).map {
                            (if (it.isDirectory) "📁 " else "📄 ") + it.name
                        }
                        else -> GuardPrefs.events().lines().take(40)
                    }
                    if (lines.isEmpty()) Text("Nothing found / permission not granted", color = Sub)
                    lines.forEach { Text(it, color = Color.White, fontSize = 13.sp,
                        modifier = Modifier.padding(vertical = 2.dp)) }
                }
            }
        }

        item {
            GuardCard {
                Text("SMS commands", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Send an SMS from the trusted number (${GuardPrefs.ownerNumber}):\n" +
                        "GUARD <password> LOCK\nGUARD <password> LOST\n" +
                        "GUARD <password> FOUND\nGUARD <password> LOCATE\n" +
                        "GUARD <password> PHOTO\nGUARD <password> VOICE\n" +
                        "GUARD <password> DATA",
                    color = Sub, fontSize = 14.sp,
                )
            }
        }

        item {
            GuardCard {
                Text("Device Admin password", color = Color.White, fontSize = 18.sp,
                    fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                if (GuardPrefs.hasPassword) {
                    Text("Password saved on this phone ✓", color = Accent, fontSize = 14.sp)
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(curPw, { curPw = it }, label = { Text("Current password") },
                        visualTransformation = PasswordVisualTransformation(), singleLine = true,
                        modifier = Modifier.fillMaxWidth(), colors = guardFieldColors(), shape = RoundedCornerShape(14.dp))
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(newPw, { newPw = it }, label = { Text("New password") },
                        visualTransformation = PasswordVisualTransformation(), singleLine = true,
                        modifier = Modifier.fillMaxWidth(), colors = guardFieldColors(), shape = RoundedCornerShape(14.dp))
                    Spacer(Modifier.height(8.dp))
                    DarkButton("Change password") {
                        msg = when {
                            !GuardPrefs.checkPassword(curPw) -> "Current password is wrong"
                            newPw.length < 6 -> "New password must be at least 6 characters"
                            GuardPrefs.setPassword(newPw) -> {
                                curPw = ""; newPw = ""; "Password changed and saved ✓"
                            }
                            else -> "Password could not be saved, please retry"
                        }
                    }
                } else {
                    Text("No password saved yet. Create one — it is needed to turn off " +
                        "Device Admin, unlock locked apps and for SMS commands.",
                        color = Color(0xFFFF5252), fontSize = 14.sp)
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(newPw, { newPw = it }, label = { Text("Create password") },
                        visualTransformation = PasswordVisualTransformation(), singleLine = true,
                        modifier = Modifier.fillMaxWidth(), colors = guardFieldColors(), shape = RoundedCornerShape(14.dp))
                    Spacer(Modifier.height(8.dp))
                    GreenButton("Save password") {
                        msg = when {
                            newPw.length < 6 -> "Password must be at least 6 characters"
                            GuardPrefs.setPassword(newPw) -> {
                                newPw = ""; bump(); "Password saved ✓"
                            }
                            else -> "Password could not be saved, please retry"
                        }
                    }
                }
                if (msg.isNotBlank()) Text(msg, color = Accent, modifier = Modifier.padding(top = 8.dp))
            }
        }

        item {
            GuardCard {
                Text("Turn off protection / uninstall", color = Color.White, fontSize = 18.sp,
                    fontWeight = FontWeight.Bold)
                Text(
                    "Enter your password here first to turn off Device Admin. " +
                        "Note: the system cannot stop admin from being turned off in Android settings, " +
                        "so keep a strong phone lock password.",
                    color = Sub, fontSize = 13.sp,
                )
                Spacer(Modifier.height(10.dp))
                if (pwDialog == "admin_off") {
                    OutlinedTextField(pw, { pw = it }, label = { Text("Password") },
                        visualTransformation = PasswordVisualTransformation(), singleLine = true,
                        modifier = Modifier.fillMaxWidth(), colors = guardFieldColors(), shape = RoundedCornerShape(14.dp))
                    Spacer(Modifier.height(8.dp))
                    GreenButton("Verify password and turn off admin") {
                        if (GuardPrefs.checkPassword(pw)) {
                            val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE)
                                as DevicePolicyManager
                            runCatching {
                                dpm.removeActiveAdmin(
                                    ComponentName(context, GuardAdminReceiver::class.java),
                                )
                            }
                            GuardPrefs.protectionOn = false
                            GuardService.stop(context)
                            msg = "Admin turned off. You can now uninstall the app"
                            pwDialog = ""; pw = ""; bump()
                        } else msg = "Wrong password"
                    }
                } else {
                    DarkButton("Enter password to turn off") { pwDialog = "admin_off" }
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}
