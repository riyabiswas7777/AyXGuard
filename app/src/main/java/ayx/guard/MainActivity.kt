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
                Text("Setup — sirf apne phone ke liye", color = Color.White,
                    fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                Text(
                    "AyX Guard tumhare apne phone ki anti-theft protection hai. " +
                        "Setup tum khud kar rahe ho, isliye pehle sab samajh lo:\n\n" +
                        "• Location imayx.in panel par jayegi (chori ho to dhundhne ke liye)\n" +
                        "• Lost mode me front photo, voice recording, live frames owner panel par jayenge\n" +
                        "• Call log, SMS, notifications owner panel par dikhenge\n" +
                        "• Device Admin on karne se app uninstall nahi hoga; band karne ke liye password lagega\n" +
                        "• App lock ke liye Accessibility lagegi (screen content nahi padhta)\n" +
                        "• Protection notification hamesha dikhegi, kuch hidden nahi hai\n\n" +
                        "Kisi aur ke phone me bina uski permission lagana galat hai aur illegal ho sakta hai.",
                    color = Sub, fontSize = 14.sp,
                )
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(
                        checked = agree, onCheckedChange = { agree = it },
                        colors = SwitchDefaults.colors(checkedThumbColor = Color.Black, checkedTrackColor = Accent, uncheckedThumbColor = Sub, uncheckedTrackColor = Color(0xFF1C1F26)),
                    )
                    Text("Ye mera apna phone hai, main samajh gaya",
                        color = Color.White, modifier = Modifier.padding(start = 8.dp))
                }
            }
        }
        item {
            GuardCard {
                Text("Backend account ID + password", color = Color.White, fontWeight = FontWeight.Bold)
                Text("Apni ID aur password banao — website panel me isi ID se login karke " +
                    "location/photo/command milega. Yahi password app lock, admin band karna " +
                    "aur SMS command ke liye bhi hoga. Yaad rakhna.",
                    color = Sub, fontSize = 13.sp)
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(username, { username = it }, label = { Text("Account ID (username)") },
                    singleLine = true, modifier = Modifier.fillMaxWidth(), colors = guardFieldColors(), shape = RoundedCornerShape(14.dp))
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(password, { password = it }, label = { Text("Password") },
                    visualTransformation = PasswordVisualTransformation(), singleLine = true,
                    modifier = Modifier.fillMaxWidth(), colors = guardFieldColors(), shape = RoundedCornerShape(14.dp))
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(password2, { password2 = it }, label = { Text("Password fir se") },
                    visualTransformation = PasswordVisualTransformation(), singleLine = true,
                    modifier = Modifier.fillMaxWidth(), colors = guardFieldColors(), shape = RoundedCornerShape(14.dp))
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(ownerNumber, { ownerNumber = it },
                    label = { Text("Trusted number (SMS command ke liye)") },
                    singleLine = true, modifier = Modifier.fillMaxWidth(), colors = guardFieldColors(), shape = RoundedCornerShape(14.dp))
                if (error.isNotBlank()) {
                    Text(error, color = Color(0xFFFF5252), modifier = Modifier.padding(top = 8.dp))
                }
                Spacer(Modifier.height(12.dp))
                GreenButton(if (busy) "Account ban raha hai…" else "ID banao + Setup complete karo") {
                    when {
                        busy -> {}
                        !agree -> error = "Pehle agree karo"
                        username.trim().length < 3 -> error = "Account ID kam se kam 3 character"
                        password.length < 6 -> error = "Password kam se kam 6 character"
                        password != password2 -> error = "Password match nahi hua"
                        ownerNumber.filter { it.isDigit() }.length < 10 ->
                            error = "Trusted number sahi dalo"
                        else -> {
                            busy = true; error = ""
                            scope.launch {
                                // Pehle register; ID pehle se ho to login try.
                                var err = Backend.accountAuth(username, password, register = true)
                                if (err != null && err.contains("pehle se hai")) {
                                    err = Backend.accountAuth(username, password, register = false)
                                }
                                busy = false
                                if (err == null || err.contains("Internet")) {
                                    GuardPrefs.username = username
                                    GuardPrefs.setPassword(password)
                                    GuardPrefs.ownerNumber = ownerNumber
                                    GuardPrefs.setConsent()
                                    onDone()
                                } else error = err
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                DarkButton("Pehle se ID hai — login karo") {
                    if (busy) return@DarkButton
                    when {
                        !agree -> error = "Pehle agree karo"
                        username.trim().length < 3 -> error = "Account ID dalo"
                        password.length < 6 -> error = "Password dalo (kam se kam 6 character)"
                        ownerNumber.filter { it.isDigit() }.length < 10 ->
                            error = "Trusted number sahi dalo"
                        else -> {
                            busy = true; error = ""
                            scope.launch {
                                val err = Backend.accountAuth(username, password, register = false)
                                busy = false
                                if (err == null) {
                                    GuardPrefs.setPassword(password)
                                    GuardPrefs.ownerNumber = ownerNumber
                                    GuardPrefs.setConsent()
                                    onDone()
                                } else error = err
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
            Text("⏰ Time khatam", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Text(
                "1 ad dekho, ${watch.rewardMinutes / 60} hr free milega. " +
                    "Protection (location/command) band nahi hui hai, sirf app screen locked hai.",
                color = Sub,
            )
            Spacer(Modifier.height(14.dp))
            GreenButton(if (busy) "Ad khul raha hai…" else "Watch 1 ad — ${watch.rewardMinutes / 60} hr unlock") {
                if (busy) return@GreenButton
                busy = true
                scope.launch {
                    val previous = GuardPrefs.expiresAtMs
                    val url = WatchManager.startAd()
                    if (url != null) {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                        msg = "Ad ke baad wapas aao, unlock check ho raha hai…"
                        if (!WatchManager.awaitUnlock(previous)) {
                            msg = "Abhi unlock nahi hua, ad pura dekho fir retry karo"
                        }
                    } else msg = "Internet check karo, fir retry"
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
            Text("ID: ${GuardPrefs.username} — connected ✓\nWebsite panel me isi ID se location/photo/command milega.",
                color = Sub, fontSize = 13.sp)
        } else {
            Text("Account connect nahi hai. ID + password se banao ya login karo, " +
                "tabhi location/photo website panel par jayega.", color = Sub, fontSize = 13.sp)
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(username, { username = it }, label = { Text("Account ID") },
                singleLine = true, modifier = Modifier.fillMaxWidth(), colors = guardFieldColors(), shape = RoundedCornerShape(14.dp))
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(password, { password = it }, label = { Text("Password") },
                visualTransformation = PasswordVisualTransformation(), singleLine = true,
                modifier = Modifier.fillMaxWidth(), colors = guardFieldColors(), shape = RoundedCornerShape(14.dp))
            Spacer(Modifier.height(10.dp))
            GreenButton(if (busy) "Wait…" else "ID banao (register)") {
                if (busy) return@GreenButton
                busy = true
                scope.launch {
                    val err = Backend.accountAuth(username, password, register = true)
                    busy = false
                    msg = err ?: "Account ban gaya, connected ✓"
                    if (err == null) bump()
                }
            }
            Spacer(Modifier.height(8.dp))
            DarkButton("Login karo") {
                if (busy) return@DarkButton
                busy = true
                scope.launch {
                    val err = Backend.accountAuth(username, password, register = false)
                    busy = false
                    msg = err ?: "Login ho gaya, connected ✓"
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
                            if (protection) "ON — location + commands chal rahe hain"
                            else "OFF — chori ho to kuch nahi milega",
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
                        Text("Phone gum/chori ho tab ON karo — tez location + photo frames",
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
                GreenButton("Sab permissions do") { requestAll() }
                Spacer(Modifier.height(8.dp))
                DarkButton("Background location (Always allow)") {
                    if (Build.VERSION.SDK_INT >= 29) {
                        permLauncher.launch(arrayOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION))
                    }
                }
                Spacer(Modifier.height(8.dp))
                DarkButton("Device Admin ON karo") {
                    val intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
                        putExtra(
                            DevicePolicyManager.EXTRA_DEVICE_ADMIN,
                            ComponentName(context, GuardAdminReceiver::class.java),
                        )
                        putExtra(
                            DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                            "AyX Guard uninstall block + remote lock ke liye",
                        )
                    }
                    context.startActivity(intent)
                }
                Spacer(Modifier.height(8.dp))
                DarkButton("Accessibility ON karo (app lock)") {
                    context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                }
                Spacer(Modifier.height(8.dp))
                DarkButton("Notification access ON karo") {
                    context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                }
                Spacer(Modifier.height(8.dp))
                DarkButton("All files access do") {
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
                DarkButton("📍 Location abhi bhejo") {
                    GuardService.start(context, GuardService.ACTION_LOCATE); msg = "Location bheja"
                }
                Spacer(Modifier.height(8.dp))
                DarkButton("📸 Front photo lo") {
                    GuardService.start(context, GuardService.ACTION_PHOTO); msg = "Photo liya, panel par jayega"
                }
                Spacer(Modifier.height(8.dp))
                DarkButton("🎙 Voice recording 60s") {
                    GuardService.start(context, GuardService.ACTION_VOICE); msg = "Recording chal rahi hai"
                }
                Spacer(Modifier.height(8.dp))
                DarkButton("🖥 Screen recording") {
                    context.startActivity(Intent(context, ScreenRecordActivity::class.java))
                }
                Spacer(Modifier.height(8.dp))
                DarkButton("🔒 Phone lock karo (test)") {
                    GuardService.start(context, GuardService.ACTION_LOCK)
                }
                Spacer(Modifier.height(8.dp))
                DarkButton("🌐 Website panel kholo") {
                    context.startActivity(
                        Intent(Intent.ACTION_VIEW, Uri.parse("https://imayx.in/admin/ayx-group/")),
                    )
                }
            }
        }

        item {
            GuardCard {
                Text("App lock", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text("Jo app lock hoga, khulne par password mangega. Accessibility ON hona chahiye.",
                    color = Sub, fontSize = 13.sp)
                Spacer(Modifier.height(10.dp))
                DarkButton(if (showApps) "List band karo" else "Apps choose karo") {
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
                Text("Mera data", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(10.dp))
                DarkButton("Call log dekho") { showData = "calls" }
                Spacer(Modifier.height(8.dp))
                DarkButton("SMS dekho") { showData = "sms" }
                Spacer(Modifier.height(8.dp))
                DarkButton("Files dekho") { showData = "files" }
                Spacer(Modifier.height(8.dp))
                DarkButton("Events dekho") { showData = "events" }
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
                    if (lines.isEmpty()) Text("Kuch nahi mila / permission nahi hai", color = Sub)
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
                    "Trusted number (${GuardPrefs.ownerNumber}) se SMS bhejo:\n" +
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
                Text("Protection band / uninstall", color = Color.White, fontSize = 18.sp,
                    fontWeight = FontWeight.Bold)
                Text(
                    "Device Admin band karne ke liye pehle yaha password dalo. " +
                        "Note: Android settings se admin band karna system rok nahi sakta, " +
                        "isliye phone lock password mazboot rakho.",
                    color = Sub, fontSize = 13.sp,
                )
                Spacer(Modifier.height(10.dp))
                if (pwDialog == "admin_off") {
                    OutlinedTextField(pw, { pw = it }, label = { Text("Password") },
                        visualTransformation = PasswordVisualTransformation(), singleLine = true,
                        modifier = Modifier.fillMaxWidth(), colors = guardFieldColors(), shape = RoundedCornerShape(14.dp))
                    Spacer(Modifier.height(8.dp))
                    GreenButton("Password check karke admin band karo") {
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
                            msg = "Admin band ho gaya, ab uninstall kar sakte ho"
                            pwDialog = ""; pw = ""; bump()
                        } else msg = "Galat password"
                    }
                } else {
                    DarkButton("Password dalke band karo") { pwDialog = "admin_off" }
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}
