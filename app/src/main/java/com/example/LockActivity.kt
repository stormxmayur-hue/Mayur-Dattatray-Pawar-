package com.example

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.automirrored.filled.Launch
import androidx.compose.material.icons.automirrored.filled.Message
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.AppDatabase
import com.example.data.FocusRepository
import com.example.service.ActiveMessage
import com.example.service.InstagramBlockerService
import com.example.ui.theme.MyApplicationTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class LockActivity : ComponentActivity() {
    private lateinit var repository: FocusRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repository = FocusRepository(AppDatabase.getDatabase(this))
        enableEdgeToEdge()
        setContent {
            MyApplicationTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    LockScreenContent(
                        repository = repository,
                        modifier = Modifier.padding(innerPadding),
                        onClose = {
                            goHome()
                        }
                    )
                }
            }
        }
    }

    private fun goHome() {
        val intent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        startActivity(intent)
        finish()
    }
}

@Composable
fun LockScreenContent(
    repository: FocusRepository,
    modifier: Modifier = Modifier,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val activeMessage by InstagramBlockerService.activeAllowedMessage.collectAsStateWithLifecycle()
    var allowedPerson by remember { mutableStateOf("the allowed person") }

    // Read the actual configured allowed person name
    LaunchedEffect(Unit) {
        val person = repository.getAllowedPerson()
        if (person.isNotEmpty()) {
            allowedPerson = person
        }
    }

    // Timer check for bypass mode
    var bypassRemaining by remember { mutableStateOf(0L) }
    LaunchedEffect(Unit) {
        while (true) {
            bypassRemaining = InstagramBlockerService.getBypassRemainingMs()
            delay(500)
        }
    }

    val scrollState = rememberScrollState()

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF0F0F15)) // Deep dark cosmos background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Top
        ) {
            Spacer(modifier = Modifier.height(24.dp))

            // High-security shield icon
            Box(
                modifier = Modifier
                    .size(80.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color(0xFF3F1D25)), // subtle dark-red shield glow
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Block,
                    contentDescription = "Lock Icon",
                    tint = Color(0xFFFF5252),
                    modifier = Modifier.size(40.dp)
                )
            }

            Spacer(modifier = Modifier.height(24.dp))

            Text(
                text = "Instagram is Locked",
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                ),
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = "Focus Mode is active for the whole day. You can only reply to $allowedPerson.",
                style = MaterialTheme.typography.bodyMedium.copy(
                    color = Color(0xFFA0A0AB)
                ),
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 16.dp)
            )

            Spacer(modifier = Modifier.height(32.dp))

            if (bypassRemaining > 0) {
                // Currently in emergency bypass mode
                EmergencyBypassActiveCard(
                    remainingMs = bypassRemaining,
                    onLaunchInstagram = {
                        val launchIntent = context.packageManager.getLaunchIntentForPackage("com.instagram.android")
                        if (launchIntent != null) {
                            context.startActivity(launchIntent)
                        } else {
                            Toast.makeText(context, "Instagram app is not installed", Toast.LENGTH_SHORT).show()
                        }
                    }
                )
            } else {
                if (activeMessage != null) {
                    // Show chat reply box for allowed person
                    AllowedPersonChatCard(
                        activeMessage = activeMessage!!,
                        onSendReply = { replyText ->
                            val success = InstagramBlockerService.replyToAllowedMessage(context, replyText)
                            if (success) {
                                Toast.makeText(context, "Reply sent to $allowedPerson!", Toast.LENGTH_LONG).show()
                            } else {
                                Toast.makeText(context, "Failed to send reply. Please make sure the notification is still active.", Toast.LENGTH_LONG).show()
                            }
                        }
                    )
                } else {
                    // Show empty chat card with Emergency Bypass triggers
                    NoActiveMessagesCard(
                        allowedPerson = allowedPerson,
                        onTriggerBypass = {
                            InstagramBlockerService.setBypass(120000) // 2 minutes bypass
                            Toast.makeText(context, "Emergency Bypass active for 2 minutes!", Toast.LENGTH_SHORT).show()
                            // Open Instagram directly
                            val launchIntent = context.packageManager.getLaunchIntentForPackage("com.instagram.android")
                            if (launchIntent != null) {
                                context.startActivity(launchIntent)
                            }
                        }
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Monthly 2-Hour Emergency Bypass Card
                MonthlyBypassCard(
                    repository = repository,
                    onTriggerBypass = {
                        val twoHoursMs = 2L * 60 * 60 * 1000 // 2 hours
                        InstagramBlockerService.setBypass(twoHoursMs)
                        Toast.makeText(context, "2-Hour Monthly Emergency Bypass activated!", Toast.LENGTH_LONG).show()
                        val launchIntent = context.packageManager.getLaunchIntentForPackage("com.instagram.android")
                        if (launchIntent != null) {
                            context.startActivity(launchIntent)
                        }
                    }
                )
            }

            Spacer(modifier = Modifier.height(32.dp))

            // Exit button to safely go back home
            Button(
                onClick = onClose,
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFF1E1E24),
                    contentColor = Color.White
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("go_home_button"),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(imageVector = Icons.Default.Close, contentDescription = "Close")
                Spacer(modifier = Modifier.width(8.dp))
                Text("Exit & Go to Home Screen", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
fun AllowedPersonChatCard(
    activeMessage: ActiveMessage,
    onSendReply: (String) -> Unit
) {
    var replyText by remember { mutableStateOf("") }

    Card(
        colors = CardDefaults.cardColors(
            containerColor = Color(0xFF1A1A22)
        ),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFFE1306C)), // Instagram red gradient color hint
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Message,
                        contentDescription = "Message",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = activeMessage.sender,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        fontSize = 16.sp
                    )
                    Text(
                        text = "Incoming message",
                        color = Color(0xFFE1306C),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // The message body
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF252530))
                    .padding(12.dp)
            ) {
                Text(
                    text = activeMessage.text,
                    color = Color.White,
                    style = MaterialTheme.typography.bodyMedium
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Reply input
            OutlinedTextField(
                value = replyText,
                onValueChange = { replyText = it },
                placeholder = { Text("Type reply...", color = Color.Gray) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    focusedBorderColor = Color(0xFFE1306C),
                    unfocusedBorderColor = Color(0xFF353540)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("reply_input_field"),
                shape = RoundedCornerShape(10.dp),
                keyboardOptions = KeyboardOptions(
                    imeAction = ImeAction.Send
                ),
                keyboardActions = KeyboardActions(
                    onSend = {
                        if (replyText.isNotBlank()) {
                            onSendReply(replyText)
                            replyText = ""
                        }
                    }
                )
            )

            Spacer(modifier = Modifier.height(12.dp))

            Button(
                onClick = {
                    if (replyText.isNotBlank()) {
                        onSendReply(replyText)
                        replyText = ""
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFFE1306C)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("send_reply_button"),
                shape = RoundedCornerShape(10.dp),
                enabled = replyText.isNotBlank()
            ) {
                Text("Send Instagram DM", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
fun NoActiveMessagesCard(
    allowedPerson: String,
    onTriggerBypass: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = Color(0xFF13131C)
        ),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Default.ChatBubble,
                contentDescription = "Chat Bubble",
                tint = Color(0xFF353545),
                modifier = Modifier.size(48.dp)
            )

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = "No Active Messages from $allowedPerson",
                color = Color.White,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = "You will be alerted instantly when they send a message, enabling you to reply here.",
                color = Color.Gray,
                fontSize = 12.sp,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(20.dp))

            HorizontalDivider(color = Color(0xFF22222D))

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = "Need to start the conversation?",
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium
            )

            Spacer(modifier = Modifier.height(12.dp))

            Button(
                onClick = onTriggerBypass,
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFF2A1C20),
                    contentColor = Color(0xFFFF5252)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("bypass_button"),
                shape = RoundedCornerShape(10.dp)
            ) {
                Icon(imageVector = Icons.Default.Timer, contentDescription = "Timer", modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("2-Min Emergency Bypass", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

fun formatRemainingTime(ms: Long): String {
    val totalSeconds = ms / 1000
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        String.format(Locale.getDefault(), "%02d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.getDefault(), "%02d:%02d", minutes, seconds)
    }
}

@Composable
fun EmergencyBypassActiveCard(
    remainingMs: Long,
    onLaunchInstagram: () -> Unit
) {
    val formattedTime = remember(remainingMs) { formatRemainingTime(remainingMs) }

    Card(
        colors = CardDefaults.cardColors(
            containerColor = Color(0xFF1C1316) // soft reddish tint for alert
        ),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "EMERGENCY BYPASS ACTIVE",
                color = Color(0xFFFF5252),
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = formattedTime,
                style = MaterialTheme.typography.headlineLarge.copy(
                    fontWeight = FontWeight.Black,
                    color = Color.White
                )
            )

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = "Instagram blocking rules are temporarily suspended. Use Instagram normally.",
                color = Color.Gray,
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 8.dp)
            )

            Spacer(modifier = Modifier.height(16.dp))

            Button(
                onClick = onLaunchInstagram,
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFFE1306C)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("launch_instagram_bypass_button"),
                shape = RoundedCornerShape(10.dp)
            ) {
                Icon(imageVector = Icons.AutoMirrored.Filled.Launch, contentDescription = "Launch", modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Go to Instagram", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
fun MonthlyBypassCard(
    repository: FocusRepository,
    onTriggerBypass: () -> Unit,
    modifier: Modifier = Modifier
) {
    val coroutineScope = rememberCoroutineScope()
    val lastUsed by repository.getLastEmergencyUseFlow().collectAsStateWithLifecycle(initialValue = 0L)
    val currentTime = remember { System.currentTimeMillis() }
    
    // Cooldown check (30 days)
    val cooldownPeriod = 30L * 24 * 60 * 60 * 1000
    val nextAvailableTime = lastUsed + cooldownPeriod
    val isAvailable = lastUsed == 0L || currentTime >= nextAvailableTime

    Card(
        colors = CardDefaults.cardColors(
            containerColor = Color(0xFF161622)
        ),
        shape = RoundedCornerShape(16.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Start
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (isAvailable) Color(0xFF2E251C) else Color(0xFF22222D)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Star,
                        contentDescription = "Monthly Bonus",
                        tint = if (isAvailable) Color(0xFFFFB300) else Color.Gray,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = "Once-A-Month Emergency Bypass",
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        fontSize = 14.sp
                    )
                    Text(
                        text = "Unlocks Instagram fully for 2 hours",
                        color = Color.Gray,
                        fontSize = 11.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            if (isAvailable) {
                Text(
                    text = "You can activate this emergency bypass now to unlock Instagram for 2 hours. This can only be used once every 30 days.",
                    color = Color(0xFFC4C4C6),
                    fontSize = 12.sp,
                    textAlign = TextAlign.Start,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(16.dp))

                Button(
                    onClick = {
                        coroutineScope.launch {
                            val now = System.currentTimeMillis()
                            repository.setLastEmergencyUse(now)
                            onTriggerBypass()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFFFFB300),
                        contentColor = Color.Black
                    ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("activate_monthly_bypass_button")
                ) {
                    Text("Activate 2-Hour Bypass", fontWeight = FontWeight.Bold)
                }
            } else {
                val dateFormat = remember { SimpleDateFormat("MMM dd, yyyy 'at' hh:mm a", Locale.getDefault()) }
                val nextAvailableDateStr = remember(nextAvailableTime) { dateFormat.format(Date(nextAvailableTime)) }

                Text(
                    text = "This premium safety bypass has already been used within the last 30 days. It only works once a month to prevent abuse.",
                    color = Color.Gray,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Start,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(12.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF1E1E28))
                        .padding(12.dp)
                ) {
                    Column {
                        Text(
                            text = "NEXT AVAILABLE ON:",
                            color = Color(0xFFFFB300),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = nextAvailableDateStr,
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Button(
                    onClick = {},
                    enabled = false,
                    colors = ButtonDefaults.buttonColors(
                        disabledContainerColor = Color(0xFF22222D),
                        disabledContentColor = Color.Gray
                    ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Locked (Once-A-Month Rule)", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
