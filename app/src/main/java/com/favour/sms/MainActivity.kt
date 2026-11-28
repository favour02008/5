package com.favour.sms

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

private val Navy = Color(0xFF101B36)
private val Blue = Color(0xFF3157D5)
private val Page = Color(0xFFF3F6FD)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(primary = Blue, background = Page)) {
                FavourSmsApp()
            }
        }
    }
}

private object LocalAccount {
    private const val PREFS = "favour_sms_local_account"
    private const val PHONE = "phone"
    private const val SALT = "salt"
    private const val HASH = "password_hash"
    private const val ITERATIONS = 180_000
    private const val KEY_BITS = 256

    fun exists(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).contains(HASH)

    fun phone(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(PHONE, "").orEmpty()

    fun create(context: Context, phone: String, password: String): Boolean {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val hash = derive(password, salt)
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(PHONE, phone)
            .putString(SALT, salt.toHex())
            .putString(HASH, hash.toHex())
            .commit()
    }

    fun check(context: Context, password: String): Boolean {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val salt = prefs.getString(SALT, null)?.hexToBytes() ?: return false
        val expected = prefs.getString(HASH, null)?.hexToBytes() ?: return false
        val actual = derive(password, salt)
        return MessageDigest.isEqual(expected, actual)
    }

    private fun derive(password: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(password.toCharArray(), salt, ITERATIONS, KEY_BITS)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                .generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

    private fun String.hexToBytes(): ByteArray? {
        if (length % 2 != 0) return null
        return try {
            chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        } catch (_: Exception) {
            null
        }
    }
}

@Composable
fun FavourSmsApp() {
    val context = LocalContext.current
    var hasAccount by remember { mutableStateOf(LocalAccount.exists(context)) }
    var loggedIn by remember { mutableStateOf(false) }
    var phone by remember { mutableStateOf(LocalAccount.phone(context)) }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }

    Surface(modifier = Modifier.fillMaxSize(), color = Page) {
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 30.dp),
            verticalArrangement = Arrangement.Center
        ) {
            Text("Favour SMS", fontSize = 32.sp, fontWeight = FontWeight.Bold, color = Navy)
            Text(
                if (loggedIn) "Your messages, in one place."
                else if (hasAccount) "Sign in to your device account"
                else "Create your private device account",
                color = Color(0xFF64708A), fontSize = 14.sp
            )
            Spacer(Modifier.height(28.dp))

            if (loggedIn) {
                Text("Welcome!", fontSize = 24.sp, fontWeight = FontWeight.SemiBold, color = Navy)
                Spacer(Modifier.height(8.dp))
                Text("Signed in as $phone", color = Color(0xFF64708A))
                Spacer(Modifier.height(24.dp))
                Text("Your SMS inbox will appear here once SMS access is added.", color = Navy)
                Spacer(Modifier.height(20.dp))
                Button(
                    onClick = { loggedIn = false; password = "" },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp)
                ) { Text("Lock app") }
            } else {
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Phone number") },
                    placeholder = { Text("+233 24 000 0000") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone)
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Password") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
                )
                if (!hasAccount) {
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = confirmPassword,
                        onValueChange = { confirmPassword = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Confirm password") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
                    )
                }
                Spacer(Modifier.height(10.dp))
                if (message.isNotBlank()) {
                    Text(message, color = Color(0xFFB3261E), fontSize = 13.sp)
                    Spacer(Modifier.height(8.dp))
                }
                Button(
                    onClick = {
                        val cleanPhone = phone.trim()
                        val validPhone = cleanPhone.matches(Regex("^\\+?[0-9 ]{7,18}$"))
                        message = when {
                            !validPhone -> "Enter a valid phone number."
                            password.length < 8 -> "Use a password with at least 8 characters."
                            !hasAccount && password != confirmPassword -> "The passwords do not match."
                            !hasAccount -> {
                                if (LocalAccount.create(context, cleanPhone, password)) {
                                    hasAccount = true
                                    loggedIn = true
                                    phone = cleanPhone
                                    password = ""
                                    confirmPassword = ""
                                    ""
                                } else "Couldn't save your account. Please try again."
                            }
                            !LocalAccount.check(context, password) -> "Incorrect password. Try again."
                            else -> {
                                loggedIn = true
                                password = ""
                                ""
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp)
                ) { Text(if (hasAccount) "Sign in" else "Create account") }

                if (hasAccount) {
                    TextButton(onClick = { message = "Your account is stored only on this device. If you forget the password, reinstalling or clearing app data will remove it." }) {
                        Text("Forgot password?")
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "Your account stays on this device. Your password is stored as a salted hash, not plain text. Phone-number ownership is not verified.",
                    color = Color(0xFF727C91), fontSize = 11.sp
                )
            }
        }
    }
}
