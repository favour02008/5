package com.favour.sms

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.media.MediaRecorder
import androidx.core.content.FileProvider
import java.io.File
import android.os.Bundle
import android.provider.ContactsContract
import android.provider.Telephony
import android.telephony.SmsManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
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

private val Navy = Color(0xFF101B36)
private val Panel = Color(0xFF1B2B4A)
private val Blue = Color(0xFF5278F5)
private val Muted = Color(0xFF9EAFD0)
private val Purple = Color(0xFF9B72CF)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme(colorScheme = darkColorScheme(primary = Blue, background = Navy, surface = Panel)) { FavourSmsApp() } }
    }
}

private object LocalAccount {
    private const val PREFS = "favour_sms_local_account"
    fun exists(c: Context) = c.getSharedPreferences(PREFS, 0).contains("hash")
    fun phone(c: Context) = c.getSharedPreferences(PREFS, 0).getString("phone", "").orEmpty()
    fun create(c: Context, phone: String, password: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val hash = derive(password, salt)
        c.getSharedPreferences(PREFS, 0).edit().putString("phone", phone)
            .putString("salt", salt.joinToString("") { "%02x".format(it) })
            .putString("hash", hash.joinToString("") { "%02x".format(it) }).apply()
    }
    fun check(c: Context, password: String): Boolean {
        val p = c.getSharedPreferences(PREFS, 0)
        val salt = decode(p.getString("salt", "") ?: "") ?: return false
        val expected = decode(p.getString("hash", "") ?: "") ?: return false
        return MessageDigest.isEqual(expected, derive(password, salt))
    }
    private fun derive(password: String, salt: ByteArray) =
        javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(javax.crypto.spec.PBEKeySpec(password.toCharArray(), salt, 180000, 256)).encoded
    private fun decode(s: String): ByteArray? = try {
        if (s.length % 2 != 0 || s.isEmpty()) null else s.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    } catch (_: Exception) { null }
}

private data class SmsThread(val number: String, val preview: String, val date: String, val incoming: Boolean)

private fun loadThreads(context: Context): List<SmsThread> {
    val latest = linkedMapOf<String, SmsThread>()
    context.contentResolver.query(Telephony.Sms.CONTENT_URI, arrayOf("address", "body", "date", "type"), null, null, "date DESC")?.use { c ->
        val ai = c.getColumnIndex("address"); val bi = c.getColumnIndex("body")
        val di = c.getColumnIndex("date"); val ti = c.getColumnIndex("type")
        while (c.moveToNext() && latest.size < 60) {
            val number = c.getString(ai).orEmpty()
            if (number.isNotBlank() && !latest.containsKey(number)) {
                val body = c.getString(bi).orEmpty().replace("\\n", " ")
                latest[number] = SmsThread(number, body.take(76) + if (body.length > 76) "…" else "",
                    DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(c.getLong(di))),
                    c.getInt(ti) == Telephony.Sms.MESSAGE_TYPE_INBOX)
            }
        }
    }
    return latest.values.toList()
}

@Composable
fun FavourSmsApp() {
    val context = LocalContext.current
    var hasAccount by remember { mutableStateOf(LocalAccount.exists(context)) }
    var loggedIn by remember { mutableStateOf(false) }
    var phone by remember { mutableStateOf(LocalAccount.phone(context)) }
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var authError by remember { mutableStateOf("") }
    var threads by remember { mutableStateOf(emptyList<SmsThread>()) }
    var composing by remember { mutableStateOf(false) }
    var recipient by remember { mutableStateOf("") }
    var subject by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var selectedImage by remember { mutableStateOf<Uri?>(null) }
    var selectedAudio by remember { mutableStateOf<Uri?>(null) }
    var recordedAudio by remember { mutableStateOf<Uri?>(null) }
    var recording by remember { mutableStateOf(false) }
    var recorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var recordingFile by remember { mutableStateOf<File?>(null) }

    fun beginRecording() {
        try {
            val file = File(context.cacheDir, "voice_${System.currentTimeMillis()}.m4a")
            val media = MediaRecorder()
            media.setAudioSource(MediaRecorder.AudioSource.MIC)
            media.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            media.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            media.setOutputFile(file.absolutePath)
            media.prepare()
            media.start()
            recorder = media
            recordingFile = file
            recordedAudio = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
            recording = true
            status = "Recording voice note…"
        } catch (_: Exception) {
            recorder?.release()
            recorder = null
            recording = false
            status = "Could not start recording. Check microphone permission."
        }
    }

    val smsPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) threads = loadThreads(context)
    }
    val contactPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickContact()) { uri ->
        if (uri != null) {
            val id = context.contentResolver.query(uri, arrayOf(ContactsContract.Contacts._ID), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0) else null
            }
            if (id != null) {
                context.contentResolver.query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                    arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER),
                    ContactsContract.CommonDataKinds.Phone.CONTACT_ID + "=?", arrayOf(id), null)?.use {
                    if (it.moveToFirst()) recipient = it.getString(0).orEmpty()
                }
            }
        }
    }
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { selectedImage = it }
    val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { selectedAudio = it }
    val recordPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) beginRecording() else status = "Microphone permission is needed to record a voice note."
    }

    Surface(Modifier.fillMaxSize(), color = Navy) {
        if (!loggedIn) {
            Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center) {
                Text("FAVOUR SMS", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold)
                Text("Your messages. Your space.", color = Muted)
                Spacer(Modifier.height(28.dp))
                Text(if (hasAccount) "Welcome back" else "Create your device account", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(phone, { phone = it }, Modifier.fillMaxWidth(), label = { Text("Phone number") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone))
                OutlinedTextField(password, { password = it }, Modifier.fillMaxWidth(), label = { Text("Password") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
                if (!hasAccount) OutlinedTextField(confirm, { confirm = it }, Modifier.fillMaxWidth(), label = { Text("Confirm password") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
                if (authError.isNotBlank()) Text(authError, color = Color(0xFFFF9B9B))
                Spacer(Modifier.height(14.dp))
                Button(onClick = {
                    when {
                        phone.trim().length < 7 -> authError = "Enter a valid phone number."
                        password.length < 8 -> authError = "Password must have at least 8 characters."
                        !hasAccount && password != confirm -> authError = "Passwords do not match."
                        !hasAccount -> { LocalAccount.create(context, phone.trim(), password); hasAccount = true; loggedIn = true; authError = "" }
                        LocalAccount.check(context, password) -> { loggedIn = true; authError = "" }
                        else -> authError = "Incorrect password."
                    }
                    password = ""; confirm = ""
                }, Modifier.fillMaxWidth()) { Text(if (hasAccount) "Sign in" else "Create account") }
                Text("Your account is stored on this device only.", color = Muted, fontSize = 12.sp)
            }
        } else if (composing) {
            Column(Modifier.fillMaxSize().padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { composing = false; status = "" }) { Text("‹ Back") }
                    Text("New message", color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(18.dp))
                OutlinedTextField(recipient, { recipient = it }, Modifier.fillMaxWidth(),
                    label = { Text("Recipient number") }, trailingIcon = {
                        TextButton(onClick = { contactPicker.launch(null) }) { Text("Contacts") }
                    }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), singleLine = true)
                OutlinedTextField(subject, { subject = it }, Modifier.fillMaxWidth(), label = { Text("Subject (optional)") }, singleLine = true)
                OutlinedTextField(body, { body = it }, Modifier.fillMaxWidth().weight(1f, fill = false).heightIn(min = 150.dp),
                    label = { Text("Write a message…") })
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { imagePicker.launch("image/*") }) { Text("📷 Picture") }
                    OutlinedButton(onClick = {
                        if (recording) {
                            try { recorder?.stop(); status = "Voice note recorded." }
                            catch (_: Exception) { status = "Recording was too short. Try again." }
                            recorder?.release()
                            recorder = null
                            recording = false
                        } else if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                            beginRecording()
                        } else recordPermission.launch(Manifest.permission.RECORD_AUDIO)
                    }) { Text(if (recording) "■ Stop recording" else "🎙 Record") }
                    OutlinedButton(onClick = { audioPicker.launch("audio/*") }) { Text("Attach audio") }
                    OutlinedButton(onClick = { body += " 😊" }) { Text("😊 Emoji") }
                }
                if (selectedImage != null) Text("Picture attached", color = Muted)
                if (selectedAudio != null) Text("Audio attached", color = Muted)
                if (status.isNotBlank()) Text(status, color = Color(0xFFFFC4A8))
                Spacer(Modifier.height(8.dp))
                Button(onClick = {
                    if (recipient.isBlank() || (body.isBlank() && selectedImage == null && selectedAudio == null)) {
                        status = "Choose a recipient and enter a message or attachment."
                    } else if (selectedImage != null || selectedAudio != null || recordedAudio != null) {
                        val uri = selectedImage ?: selectedAudio ?: recordedAudio
                        val mime = if (selectedImage != null) "image/*" else "audio/*"
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = mime; putExtra(Intent.EXTRA_STREAM, uri); putExtra("address", recipient)
                            putExtra(Intent.EXTRA_SUBJECT, subject); putExtra(Intent.EXTRA_TEXT, body)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        context.startActivity(Intent.createChooser(intent, "Send with"))
                        status = "Choose a messaging app to send your attachment."
                    } else {
                        try {
                            val smsIntent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(recipient.trim()))).apply {
                                putExtra("subject", subject.trim())
                                putExtra("sms_body", body)
                            }
                            context.startActivity(smsIntent)
                            status = "Opened your SMS app. Review and tap Send there."
                            recipient = ""; subject = ""; body = ""
                        } catch (_: Exception) { status = "Could not send. Check SIM, signal and SMS balance." }
                    }
                }, Modifier.fillMaxWidth()) { Text("Send message  ➤") }
            }
        } else {
            Column(Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 20.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column {
                        Text("Favour SMS", color = Color.White, fontSize = 27.sp, fontWeight = FontWeight.ExtraBold)
                        Text("Stay connected", color = Muted, fontSize = 12.sp)
                    }
                    Button(onClick = { composing = true }, shape = RoundedCornerShape(16.dp)) { Text("+  Compose") }
                }
                Spacer(Modifier.height(24.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Messages", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    TextButton(onClick = {
                        if (context.checkSelfPermission(Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED) threads = loadThreads(context)
                        else smsPermission.launch(Manifest.permission.READ_SMS)
                    }) { Text("Refresh") }
                }
                Text("SMS inbox · latest message previews", color = Muted, fontSize = 12.sp)
                Spacer(Modifier.height(10.dp))
                if (context.checkSelfPermission(Manifest.permission.READ_SMS) != PackageManager.PERMISSION_GRANTED) {
                    Card(colors = CardDefaults.cardColors(containerColor = Panel)) {
                        Column(Modifier.padding(18.dp)) {
                            Text("Connect your SMS inbox", color = Color.White, fontWeight = FontWeight.Bold)
                            Text("Allow access to show recent messages and short previews.", color = Muted)
                            Button(onClick = { smsPermission.launch(Manifest.permission.READ_SMS) }) { Text("Allow inbox access") }
                        }
                    }
                } else {
                    LaunchedEffect(Unit) { threads = loadThreads(context) }
                    if (threads.isEmpty()) Text("No messages to show yet.", color = Muted, modifier = Modifier.padding(16.dp))
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                        items(threads) { item ->
                            Row(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(18.dp)).clickable {
                                recipient = item.number; composing = true
                            }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(46.dp).background(if (item.incoming) Blue else Purple, CircleShape), contentAlignment = Alignment.Center) {
                                    Text(item.number.takeLast(1), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 19.sp)
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(item.number, color = Color.White, fontWeight = FontWeight.Bold)
                                    Text(item.preview, color = Muted, fontSize = 13.sp, maxLines = 1)
                                }
                                Text(item.date, color = Muted, fontSize = 11.sp)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF252044))) {
                    Column(Modifier.padding(14.dp)) {
                        Text("Favour Chat", color = Color.White, fontWeight = FontWeight.Bold)
                        Text("Internet chat with voice notes and picture sharing is the next connection step. It needs a shared online messaging backend before messages can reach other Favour SMS users.", color = Muted, fontSize = 12.sp)
                    }
                }
                Spacer(Modifier.weight(1f))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = { composing = true }) { Text("＋ New message") }
                    TextButton(onClick = { loggedIn = false }) { Text("Lock app") }
                }
            }
        }
    }
}
