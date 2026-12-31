package ayx.guard

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

class LockActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        GuardPrefs.init(this)
        val pkg = intent.getStringExtra(EXTRA_PKG) ?: ""
        val appName = runCatching {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0))
                .toString()
        }.getOrDefault(pkg)
        setContent {
            var password by remember { mutableStateOf("") }
            var error by remember { mutableStateOf("") }
            Column(
                Modifier.fillMaxSize().background(Color.Black).padding(24.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                Text("🔒 $appName locked", color = Color.White,
                    fontSize = 24.sp, fontWeight = FontWeight.Bold)
                Text("Enter your AyX Guard password", color = Color.Gray,
                    modifier = Modifier.padding(vertical = 8.dp))
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Password") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (error.isNotBlank()) {
                    Text(error, color = Color(0xFFFF5252),
                        modifier = Modifier.padding(top = 8.dp))
                }
                Button(
                    onClick = {
                        if (GuardPrefs.checkPassword(password)) {
                            GuardPrefs.unlockedPkg = pkg
                            GuardPrefs.unlockedUntilMs =
                                System.currentTimeMillis() + 5 * 60_000
                            finish()
                        } else {
                            error = "Wrong password"
                            GuardPrefs.logEvent("app_lock_wrong_password $pkg")
                            if (GuardPrefs.lostMode) {
                                GuardService.start(this@LockActivity, GuardService.ACTION_PHOTO)
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00E676)),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                ) { Text("Unlock", color = Color.Black, fontWeight = FontWeight.Bold) }
                Button(
                    onClick = {
                        startActivity(
                            Intent(Intent.ACTION_MAIN).apply {
                                addCategory(Intent.CATEGORY_HOME)
                                flags = Intent.FLAG_ACTIVITY_NEW_TASK
                            },
                        )
                        finish()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1C1F26)),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                ) { Text("Go home", color = Color.White) }
            }
        }
    }

    @Deprecated("deprecated")
    override fun onBackPressed() {
        // Back must not return to the locked app; go home.
        startActivity(
            Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_HOME)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            },
        )
        finish()
    }

    companion object { const val EXTRA_PKG = "pkg" }
}
