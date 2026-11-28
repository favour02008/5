package com.favour.sms

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Bundle
import android.telephony.SmsManager
import android.provider.Telephony
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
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
import java.text.DateFormat
import java.util.Date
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
        return MessageDigest.isEqual(expected, derive(password, salt))
    }

    private fun derive(password: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(password.toCharArray(), salt, ITERATIONS, KEY_BITS)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
    private fun String.hexToBytes(): ByteArray? {
        if (length % 2 != 0) return null
        return try { chunked(2).map { it.toInt(16).toByte() }.toByteArray() }
        catch (_: Exception) { null }
    }
}

private data class SmsItem(val address: String, val body: String, val date: String, val incoming: Boolean)

private fun readInbox(context: Context): List<SmsItem> {
    val results = mutableListOf<SmsItem>()
    val projection = arrayOf("address", "body", "date", "type")
    context.contentResolver.query(
        Telephony.Sms.CONTENT_URI, projection, null, null, "date DESC"
    )?.use { cursor ->
        val addressIndex = cursor.getColumnIndex("address")
        val bodyIndex = cursor.getColumnIndex("body")
        val dateIndex = cursor.getColumnIndex("date")
        val typeIndex = cursor.getColumnIndex("type")
        while (cursor.moveToNext() && results.size < 40) {
            val timestamp = cursor.getLong(dateIndex)
            results.add(
                SmsItem(
                    address = cursor.getString(addressIndex).orEmpty(),
                    body = cursor.getString(bodyIndex).orEmpty(),
                    date = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(timestamp)),
                    incoming = cursor.getInt(typeIndex) == Telephony.Sms.MESSAGE_TYPE_INBOX
                )
            )
        }
    }
    return results
}

@Suppress("DEPRECATION")
private fun sendSms(number: String, body: String) {
    SmsManager.getDefault().sendTextMessage(number, null, body, null, null)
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
    var inbox by remember { mutableStateOf(emptyList<SmsItem>()) }
    var recipient by remember { mutableStateOf("") }
    var smsBody by remember { mutableStateOf("") }
    var smsStatus by remember { mutableStateOf("") }
    var permissionsGranted by remember {
        mutableStateOf(
            context.checkSelfPermission(Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED &&
            context.checkSelfPermission(Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        permissionsGranted =
            grants[Manifest.permission.READ_SMS] == true &&
            grants[Manifest.permission.SEND_SMS] == true
        if (permissionsGranted) inbox = readInbox(context)
    }

    Surface(modifier = Modifier.fillMaxSize(), color = Page) {
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.Top
        ) {
            Text("Favour SMS", fontSize = 30.sp, fontWeight = FontWeight.Bold, color = Navy)
            Text("Simple messaging, secured on your device", color = Color(0xFF64708A), fontSize = 13.sp)
            Spacer(Modifier.height(20.dp))

            if (loggedIn) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Inbox", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Navy)
                    TextButton(onClick = { loggedIn = false; password = "" }) { Text("Lock app") }
                }
                if (!permissionsGranted) {
                    Text("Allow SMS permissions to read your inbox and send text messages.", color = Navy)
                    Spacer(Modifier.height(8.dp))
                    Button(onClick = {
                        permissionLauncher.launch(arrayOf(Manifest.permission.READ_SMS, Manifest.permission.SEND_SMS))
                    }, modifier = Modifier.fillMaxWidth()) { Text("Allow SMS access") }
                } else {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Recent messages", fontWeight = FontWeight.SemiBold, color = Navy)
                        TextButton(onClick = { inbox = readInbox(context) }) { Text("Refresh") }
                    }
                    LazyColumn(modifier = Modifier.weight(1f, fill = true)) {
                        items(inbox) { item ->
                            Column(
                                modifier = Modifier.fillMaxWidth()
                                    .background(Color.White, RoundedCornerShape(14.dp))
                                    .padding(12.dp)
                            ) {
                                Text(item.address.ifBlank { "Unknown number" }, fontWeight = FontWeight.SemiBold, color = Navy)
                                Text(item.body, color = Color(0xFF343B4D), fontSize = 14.sp)
                                Text(item.date + if (item.incoming) "  •  Received" else "  •  Sent", color = Color(0xFF7A8498), fontSize = 11.sp)
                            }
                            Spacer(Modifier.height(8.dp))
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text("New SMS", fontWeight = FontWeight.Bold, color = Navy)
                    OutlinedTextField(
                        value = recipient, onValueChange = { recipient = it },
                        modifier = Modifier.fillMaxWidth(), label = { Text("Recipient number") },
                        singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone)
                    )
                    OutlinedTextField(
                        value = smsBody, onValueChange = { smsBody = it },
                        modifier = Modifier.fillMaxWidth(), label = { Text("Message") }
                    )
                    if (smsStatus.isNotBlank()) Text(smsStatus, color = Navy, fontSize = 12.sp)
                    Button(
                        onClick = {
                            val number = recipient.trim()
                            when {
                                number.isBlank() || smsBody.isBlank() -> smsStatus = "Enter a number and message."
                                else -> try {
                                    sendSms(number, smsBody)
                                    smsStatus = "SMS submitted to your phone's messaging service."
                                    smsBody = ""
                                } catch (e: Exception) {
                                    smsStatus = "Couldn't send. Check your SIM, signal and SMS balance."
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Send SMS") }
                }
            } else {
                Text(
                    if (hasAccount) "Sign in to your device account" else "Create your private device account",
                    color = Color(0xFF64708A), fontSize = 14.sp
                )
                Spacer(Modifier.height(18.dp))
                OutlinedTextField(
                    value = phone, onValueChange = { phone = it }, modifier = Modifier.fillMaxWidth(),
                    label = { Text("Phone number") }, placeholder = { Text("+233 24 000 0000") },
                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone)
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = password, onValueChange = { password = it }, modifier = Modifier.fillMaxWidth(),
                    label = { Text("Password") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
                )
                if (!hasAccount) {
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = confirmPassword, onValueChange = { confirmPassword = it },
                        modifier = Modifier.fillMaxWidth(), label = { Text("Confirm password") },
                        singleLine = true, visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
                    )
                }
                Spacer(Modifier.height(10.dp))
                if (message.isNotBlank()) Text(message, color = Color(0xFFB3261E), fontSize = 13.sp)
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = {
                        val cleanPhone = phone.trim()
                        val validPhone = cleanPhone.matches(Regex("^\\+?[0-9 ]{7,18}$"))
                        message = when {
                            !validPhone -> "Enter a valid phone number."
                            password.length < 8 -> "Use a password with at least 8 characters."
                            !hasAccount && password != confirmPassword -> "The passwords do not match."
                            !hasAccount -> if (LocalAccount.create(context, cleanPhone, password)) {
                                hasAccount = true; loggedIn = true; phone = cleanPhone
                                password = ""; confirmPassword = ""; ""
                            } else "Couldn't save your account. Please try again."
                            !LocalAccount.check(context, password) -> "Incorrect password. Try again."
                            else -> { loggedIn = true; password = ""; "" }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)
                ) { Text(if (hasAccount) "Sign in" else "Create account") }
                if (hasAccount) {
                    TextButton(onClick = { message = "Your account is stored only on this device. If you forget the password, reinstalling or clearing app data removes it." }) {
                        Text("Forgot password?")
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "Account data stays on this device. Passwords are stored as salted hashes. Phone-number ownership is not verified.",
                    color = Color(0xFF727C91), fontSize = 11.sp
                )
            }
        }
    }
}
