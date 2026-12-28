package com.example.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ScreenShare
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.StopScreenShare
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.data.BluetoothDeviceInfo
import com.example.data.ShareSession
import com.example.data.UserProfile
import com.example.service.ScreenShareService
import com.example.ui.theme.BluetoothBlue
import com.example.ui.theme.CallBlue
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LiveEmerald
import com.example.ui.theme.LiveEmeraldContainer
import com.example.ui.theme.LiveEmeraldOnContainer

@Composable
fun HostShareScreen(
    profile: UserProfile?,
    hostSession: ShareSession?,
    plainVerifyCode: String,
    pairedDevices: List<BluetoothDeviceInfo>,
    isBusy: Boolean,
    isScreenSharingLive: Boolean,
    onCreateSession: (channel: String, deviceLabel: String, pin: String) -> Unit,
    onRegenerateCode: () -> Unit,
    onShareCodeInChat: () -> Unit,
    onTogglePaused: (Boolean) -> Unit,
    onUpdateCallState: (String, String) -> Unit,
    onEndSession: () -> Unit,
    onResetView: () -> Unit,
    onLoadPairedBluetooth: () -> Unit,
    onNotify: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    var channel by remember { mutableStateOf("gmail") }
    var deviceLabel by remember(profile) {
        mutableStateOf(profile?.email.orEmpty())
    }
    var sessionPin by remember { mutableStateOf("") }

    // Sync helper UID to running ScreenShareService once paired
    LaunchedEffect(hostSession?.helperUid, isScreenSharingLive) {
        if (isScreenSharingLive && !hostSession?.helperUid.isNullOrBlank()) {
            ScreenShareService.updateHelperUid(context, hostSession!!.helperUid)
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    val btPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) onLoadPairedBluetooth()
        else onNotify("Bluetooth ডিভাইস তালিকা দেখতে অনুমতি দেওয়া হয়নি।")
    }

    val projectionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val session = hostSession ?: return@rememberLauncherForActivityResult
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            val intent = Intent(context, ScreenShareService::class.java).apply {
                action = ScreenShareService.ACTION_START
                putExtra(ScreenShareService.EXTRA_SESSION_ID, session.sessionCode)
                putExtra(ScreenShareService.EXTRA_HELPER_UID, session.helperUid)
                putExtra(ScreenShareService.EXTRA_RESULT_CODE, result.resultCode)
                putExtra(ScreenShareService.EXTRA_RESULT_DATA, result.data)
            }
            ContextCompat.startForegroundService(context, intent)
            onNotify("স্ক্রিন শেয়ার চালু হয়েছে। নোটিফিকেশন থেকে যেকোনো সময় বন্ধ করতে পারবেন।")
        } else {
            onNotify("স্ক্রিন শেয়ার অনুমতি বাতিল করা হয়েছে।")
        }
    }

    fun requestStartCapture() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val hasNotif = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!hasNotif) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        val mpm = context.getSystemService(MediaProjectionManager::class.java)
        if (mpm != null) {
            projectionLauncher.launch(mpm.createScreenCaptureIntent())
        } else {
            onNotify("এই ডিভাইসে স্ক্রিন ক্যাপচার সাপোর্ট নেই।")
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text(
                text = "আমার স্ক্রিন শেয়ার করুন",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "শুধুমাত্র আপনার দেওয়া PIN ও ৬-ডিজিট কোড ছাড়া কেউ স্ক্রিন দেখতে পারবে না।",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (hostSession == null || hostSession.status == "ended") {
            // Setup Form Card
            item {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Text(
                            text = "১. পেয়ারিং মাধ্যম বেছে নিন",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            FilterChip(
                                selected = channel == "gmail",
                                onClick = {
                                    channel = "gmail"
                                    deviceLabel = profile?.email.orEmpty()
                                },
                                leadingIcon = {
                                    Icon(Icons.Filled.Email, contentDescription = null, modifier = Modifier.size(18.dp))
                                },
                                label = { Text("Gmail") },
                                modifier = Modifier.testTag("host_channel_gmail")
                            )
                            FilterChip(
                                selected = channel == "bluetooth",
                                onClick = {
                                    channel = "bluetooth"
                                    deviceLabel = profile?.bluetoothName.orEmpty()
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                        val granted = ContextCompat.checkSelfPermission(
                                            context,
                                            Manifest.permission.BLUETOOTH_CONNECT
                                        ) == PackageManager.PERMISSION_GRANTED
                                        if (granted) onLoadPairedBluetooth()
                                        else btPermissionLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
                                    } else {
                                        onLoadPairedBluetooth()
                                    }
                                },
                                leadingIcon = {
                                    Icon(
                                        Icons.Filled.Bluetooth,
                                        contentDescription = null,
                                        tint = BluetoothBlue,
                                        modifier = Modifier.size(18.dp)
                                    )
                                },
                                label = { Text("Bluetooth") },
                                modifier = Modifier.testTag("host_channel_bluetooth")
                            )
                        }

                        if (channel == "bluetooth" && pairedDevices.isNotEmpty()) {
                            Text(
                                text = "পেয়ার করা ডিভাইস নির্বাচন করুন:",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            pairedDevices.take(5).forEach { dev ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (deviceLabel == dev.name) MaterialTheme.colorScheme.primaryContainer
                                    else MaterialTheme.colorScheme.surfaceContainerLow,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { deviceLabel = dev.name }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            Icons.Filled.Bluetooth,
                                            contentDescription = null,
                                            tint = BluetoothBlue,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = "${dev.name} (${dev.addressSuffix})",
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                    }
                                }
                            }
                        }

                        OutlinedTextField(
                            value = deviceLabel,
                            onValueChange = { deviceLabel = it },
                            label = { Text(if (channel == "gmail") "আপনার যুক্ত Gmail" else "Bluetooth ডিভাইসের নাম") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("host_device_label_input")
                        )

                        Text(
                            text = "২. এই সেশনের জন্য এককালীন পাসওয়ার্ড/PIN দিন",
                            style = MaterialTheme.typography.titleMedium
                        )
                        OutlinedTextField(
                            value = sessionPin,
                            onValueChange = { if (it.length <= 12) sessionPin = it },
                            label = { Text("সেশন PIN/পাসওয়ার্ড (৪–১২ অক্ষর)") },
                            supportingText = { Text("কখনোই আপনার আসল Gmail পাসওয়ার্ড ব্যবহার করবেন না।") },
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("host_pin_input")
                        )

                        Button(
                            onClick = {
                                onCreateSession(channel, deviceLabel, sessionPin)
                            },
                            enabled = !isBusy && sessionPin.trim().length in 4..12,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                                .testTag("host_create_session_button")
                        ) {
                            Icon(Icons.Filled.ScreenShare, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("সেশন ও ভেরিফিকেশন কোড তৈরি করুন")
                        }
                    }
                }
            }
        } else {
            // Active Host Control Panel
            item {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "সেশন কোড (Helper কে দিন)",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = hostSession.sessionCode,
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.displayLarge,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            IconButton(
                                onClick = {
                                    clipboard.setText(AnnotatedString(hostSession.sessionCode))
                                    onNotify("সেশন কোড কপি করা হয়েছে।")
                                },
                                modifier = Modifier.testTag("host_copy_session_button")
                            ) {
                                Icon(
                                    Icons.Filled.ContentCopy,
                                    contentDescription = "সেশন কোড কপি",
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        val statusBadge = when (hostSession.status) {
                            "waiting_helper" -> "Helper PIN দেওয়ার অপেক্ষায়..."
                            "pin_verified" -> "PIN মিলেছে! এখন নিচের ৬-ডিজিট কোডটি দিন"
                            "active" -> "অনুমোদন সম্পন্ন! লাইভ স্ক্রিন শেয়ার প্রস্তুত"
                            else -> "সমাপ্ত"
                        }
                        Surface(
                            shape = CircleShape,
                            color = if (hostSession.status == "active") LiveEmeraldContainer else MaterialTheme.colorScheme.surfaceContainerLowest
                        ) {
                            Text(
                                text = statusBadge,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (hostSession.status == "active") LiveEmeraldOnContainer else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }

            // 6-Digit One-Time Verification Code Card
            if (plainVerifyCode.isNotBlank()) {
                item {
                    Card(
                        shape = RoundedCornerShape(22.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Filled.Shield,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "৬-ডিজিট অনুমোদন কোড",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = plainVerifyCode.chunked(3).joinToString(" "),
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.displayLarge,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "আপনি সম্মত হলে শুধুমাত্র তখনই এই কোডটি Helper কে দিন।",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.85f),
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = onRegenerateCode,
                                    modifier = Modifier.testTag("host_regen_code_button")
                                ) {
                                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("নতুন কোড")
                                }
                                Button(
                                    onClick = onShareCodeInChat,
                                    modifier = Modifier.testTag("host_send_code_chat_button")
                                ) {
                                    Icon(Icons.Filled.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("চ্যাটে পাঠান")
                                }
                            }
                        }
                    }
                }
            }

            // Live Helper Guidance Banner (when helper taps on their screen preview)
            if (hostSession.pointerAction.isNotBlank()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Filled.TouchApp,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${hostSession.helperName.ifBlank { "Helper" }} এর নির্দেশনা:",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                                Text(
                                    text = hostSession.pointerAction,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }

            // MediaProjection Screen Capture Controls
            item {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(12.dp)
                                    .clip(CircleShape)
                                    .background(if (isScreenSharingLive) LiveEmerald else MaterialTheme.colorScheme.outline)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (isScreenSharingLive) "লাইভ স্ক্রিন সম্প্রচার চলছে" else "স্ক্রিন শেয়ার বন্ধ আছে",
                                style = MaterialTheme.typography.titleMedium
                            )
                        }

                        if (!isScreenSharingLive) {
                            Button(
                                onClick = { requestStartCapture() },
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(54.dp)
                                    .testTag("host_start_capture_button")
                            ) {
                                Icon(Icons.Filled.ScreenShare, contentDescription = null)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("এখনই স্ক্রিন শেয়ার শুরু করুন")
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                val nextPaused = !hostSession.sharingPaused
                                OutlinedButton(
                                    onClick = {
                                        ScreenShareService.setPaused(nextPaused)
                                        onTogglePaused(nextPaused)
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(50.dp)
                                        .testTag("host_pause_button")
                                ) {
                                    Icon(
                                        imageVector = if (hostSession.sharingPaused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                                        contentDescription = null
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(if (hostSession.sharingPaused) "চালু করুন" else "বিরতি")
                                }
                                Button(
                                    onClick = { ScreenShareService.stop(context) },
                                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(50.dp)
                                        .testTag("host_stop_capture_button")
                                ) {
                                    Icon(Icons.Filled.StopScreenShare, contentDescription = null)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("বন্ধ করুন")
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    val next = if (hostSession.callState == "connected") "ended" else "connected"
                                    onUpdateCallState(hostSession.sessionCode, next)
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("host_call_toggle_button")
                            ) {
                                Icon(Icons.Filled.Call, contentDescription = null, tint = CallBlue)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (hostSession.callState == "connected") "কল শেষ" else "কল যুক্ত")
                            }
                            OutlinedButton(
                                onClick = {
                                    ScreenShareService.stop(context)
                                    onEndSession()
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("host_end_session_button")
                            ) {
                                Icon(Icons.Filled.Close, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("সেশন শেষ")
                            }
                        }
                    }
                }
            }

            if (hostSession.status == "active" && hostSession.helperName.isNotBlank()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = LiveEmeraldContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Filled.CheckCircle,
                                contentDescription = null,
                                tint = LiveEmeraldOnContainer
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "যুক্ত Helper: ${hostSession.helperName}",
                                style = MaterialTheme.typography.titleSmall,
                                color = LiveEmeraldOnContainer
                            )
                        }
                    }
                }
            }

            item {
                OutlinedButton(
                    onClick = onResetView,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("নতুন সেশন তৈরি করতে ফিরে যান")
                }
            }
        }
    }
}
