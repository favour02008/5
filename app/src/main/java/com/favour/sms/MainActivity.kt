package com.favour.sms

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(
                colorScheme = lightColorScheme(
                    primary = Color(0xFF3157D5),
                    secondary = Color(0xFF13A89E),
                    background = Color(0xFFF4F6FC)
                )
            ) {
                FavourSmsApp()
            }
        }
    }
}

@Composable
fun FavourSmsApp() {
    var phone by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var isRegistered by remember { mutableStateOf(false) }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = Color(0xFFF4F6FC)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = "Favour SMS",
                fontSize = 32.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF203B9B)
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = if (isRegistered) "Your messages, in one place." else "Create your device-only account",
                color = Color(0xFF626B80),
                fontSize = 15.sp
            )
            Spacer(modifier = Modifier.height(28.dp))

            if (!isRegistered) {
                TextField(
                    value = phone,
                    onValueChange = { phone = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Phone number") },
                    placeholder = { Text("+233...") },
                    singleLine = true
                )
                Spacer(modifier = Modifier.height(12.dp))
                TextField(
                    value = password,
                    onValueChange = { password = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Create password") },
                    singleLine = true
                )
                Spacer(modifier = Modifier.height(18.dp))
                Button(
                    onClick = { if (phone.isNotBlank() && password.length >= 6) isRegistered = true },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("Continue")
                }
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Starter screen only: account details are not saved yet, and phone ownership is not verified.",
                    color = Color(0xFF7B8292),
                    fontSize = 12.sp
                )
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .background(Color(0xFFDDE7FF), RoundedCornerShape(50))
                            .padding(14.dp)
                    ) {
                        Text("✉", fontSize = 24.sp)
                    }
                    Column(modifier = Modifier.padding(start = 14.dp)) {
                        Text("Inbox", fontWeight = FontWeight.SemiBold, fontSize = 19.sp)
                        Text("Your SMS conversations will appear here.", color = Color.Gray, fontSize = 13.sp)
                    }
                }
                Spacer(modifier = Modifier.height(24.dp))
                Button(
                    onClick = { isRegistered = false },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF3157D5))
                ) {
                    Text("Back")
                }
            }
        }
    }
}
