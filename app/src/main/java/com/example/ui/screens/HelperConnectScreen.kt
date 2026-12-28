package com.example.ui.screens

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.ScreenShare
import androidx.compose.material.icons.filled.SupportAgent
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.data.ScreenFrame
import com.example.data.ShareSession
import com.example.ui.theme.CallBlue
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LiveEmerald
import com.example.ui.theme.LiveEmeraldContainer
import com.example.ui.theme.LiveEmeraldOnContainer
import com.example.ui.theme.PointerGlow
import kotlin.math.roundToInt

@Composable
fun HelperConnectScreen(
    prefilledSessionCode: String,
    helperSession: ShareSession?,
    liveFrame: ScreenFrame?,
    isBusy: Boolean,
    onJoinWithPin: (sessionCode: String, pin: String) -> Unit,
    onVerifyCode: (sixDigitCode: String) -> Unit,
    onSendPointer: (x: Float, y: Float, label: String) -> Unit,
    onUpdateCallState: (sessionCode: String, state: String) -> Unit,
    onEndSession: () -> Unit,
    onResetView: () -> Unit,
    modifier: Modifier = Modifier
) {
    var sessionCodeInput by remember { mutableStateOf(prefilledSessionCode) }
    var pinInput by remember { mutableStateOf("") }
    var verifyCodeInput by remember { mutableStateOf("") }

    LaunchedEffect(prefilledSessionCode) {
        if (prefilledSessionCode.isNotBlank()) {
            sessionCodeInput = prefilledSessionCode
        }
    }

    val decodedBitmap = remember(liveFrame?.frameBase64, liveFrame?.frameSeq) {
        val b64 = liveFrame?.frameBase64
        if (b64.isNullOrBlank()) null
        else try {
            val bytes = Base64.decode(b64, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        } catch (_: Exception) {
            null
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text(
                text = "অন্যের স্ক্রিন দেখুন ও সাহায্য করুন",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "সেশন কোড + PIN দিয়ে যুক্ত হোন, তারপর হোস্টের দেওয়া ৬-ডিজিট কোড দিন।",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        when {
            helperSession == null || helperSession.status == "ended" -> {
                // Step 1: Session Code + Session PIN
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
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Filled.SupportAgent,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "ধাপ ১: সেশন কোড ও PIN দিন",
                                    style = MaterialTheme.typography.titleMedium
                                )
                            }

                            OutlinedTextField(
                                value = sessionCodeInput,
                                onValueChange = { if (it.length <= 16) sessionCodeInput = it.uppercase() },
                                label = { Text("সেশন কোড (যেমন: SCAB1234)") },
                                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                                singleLine = true,
                                leadingIcon = { Icon(Icons.Filled.Key, contentDescription = null) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("helper_session_code_input")
                            )

                            OutlinedTextField(
                                value = pinInput,
                                onValueChange = { if (it.length <= 12) pinInput = it },
                                label = { Text("হোস্টের দেওয়া সেশন PIN/পাসওয়ার্ড") },
                                visualTransformation = PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                singleLine = true,
                                leadingIcon = { Icon(Icons.Filled.Lock, contentDescription = null) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("helper_pin_input")
                            )

                            Button(
                                onClick = { onJoinWithPin(sessionCodeInput, pinInput) },
                                enabled = !isBusy && sessionCodeInput.trim().length >= 6 && pinInput.trim().length in 4..12,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(54.dp)
                                    .testTag("helper_join_button")
                            ) {
                                if (isBusy) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(20.dp),
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        strokeWidth = 2.dp
                                    )
                                } else {
                                    Text("PIN যাচাই করে যুক্ত হোন")
                                }
                            }
                        }
                    }
                }
            }

            helperSession.status == "pin_verified" -> {
                // Step 2: 6-Digit Verification Code from Host
                item {
                    Card(
                        shape = RoundedCornerShape(22.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                Icons.Filled.VerifiedUser,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.size(36.dp)
                            )
                            Text(
                                text = "ধাপ ২: ৬-ডিজিটের অনুমোদন কোড দিন",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = "${helperSession.hostName} এর ফোনে একটি ৬-ডিজিটের কোড দেখানো হচ্ছে। তিনি সম্মতি দিয়ে কোডটি দিলে নিচে বসান।",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.9f),
                                textAlign = TextAlign.Center
                            )
                            OutlinedTextField(
                                value = verifyCodeInput,
                                onValueChange = { raw ->
                                    verifyCodeInput = raw.filter { it.isDigit() }.take(6)
                                },
                                label = { Text("৬-ডিজিট কোড") },
                                placeholder = { Text("123456") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                                singleLine = true,
                                textStyle = MaterialTheme.typography.headlineMedium.copy(
                                    fontFamily = JetBrainsMonoFontFamily,
                                    textAlign = TextAlign.Center
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("helper_verify_code_input")
                            )
                            Button(
                                onClick = { onVerifyCode(verifyCodeInput) },
                                enabled = !isBusy && verifyCodeInput.length == 6,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(54.dp)
                                    .testTag("helper_verify_code_button")
                            ) {
                                Text("কোড যাচাই ও স্ক্রিন শেয়ার চালু করুন")
                            }
                            OutlinedButton(
                                onClick = onEndSession,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("বাতিল করুন")
                            }
                        }
                    }
                }
            }

            helperSession.status == "active" -> {
                // Step 3: Live Remote Screen Preview + Tap-to-Guide Pointer
                item {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = LiveEmeraldContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(LiveEmerald)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "লাইভ সংযুক্ত: ${helperSession.hostName} (${helperSession.sessionCode})",
                                style = MaterialTheme.typography.labelLarge,
                                color = LiveEmeraldOnContainer,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                item {
                    Card(
                        shape = RoundedCornerShape(24.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        BoxWithConstraints(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(9f / 16f)
                                .background(Color.Black.copy(alpha = 0.9f))
                                .pointerInput(helperSession.sessionCode, helperSession.pointerSeq) {
                                    detectTapGestures { offset ->
                                        val normX = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                                        val normY = (offset.y / size.height.toFloat()).coerceIn(0f, 1f)
                                        onSendPointer(normX, normY, "এখানে ট্যাপ করুন")
                                    }
                                }
                                .testTag("helper_live_screen_canvas")
                        ) {
                            if (decodedBitmap != null) {
                                Image(
                                    bitmap = decodedBitmap,
                                    contentDescription = "লাইভ শেয়ার করা স্ক্রিন",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        Icons.Filled.ScreenShare,
                                        contentDescription = null,
                                        tint = Color.White.copy(alpha = 0.7f),
                                        modifier = Modifier.size(56.dp)
                                    )
                                    Spacer(modifier = Modifier.height(12.dp))
                                    Text(
                                        text = if (helperSession.sharingPaused) {
                                            "হোস্ট স্ক্রিন শেয়ার সাময়িকভাবে বিরতি দিয়েছেন।"
                                        } else {
                                            "হোস্টের ফোনে 'এখনই স্ক্রিন শেয়ার শুরু করুন' চাপার অপেক্ষায়..."
                                        },
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = Color.White.copy(alpha = 0.85f),
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }

                            // Pulsing Guidance Pointer Overlay
                            val px = (helperSession.pointerX.toFloat() * constraints.maxWidth).roundToInt()
                            val py = (helperSession.pointerY.toFloat() * constraints.maxHeight).roundToInt()
                            if (helperSession.pointerSeq > 0L) {
                                Box(
                                    modifier = Modifier
                                        .offset { IntOffset(px - 22, py - 22) }
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(PointerGlow.copy(alpha = 0.45f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(14.dp)
                                            .clip(CircleShape)
                                            .background(PointerGlow)
                                    )
                                }
                            }
                        }
                    }
                }

                // Quick Remote Guidance Action Chips
                item {
                    Text(
                        text = "স্ক্রিনে ট্যাপ করুন অথবা দ্রুত নির্দেশনা পাঠান:",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val quickGuides = listOf(
                            "এখানে ট্যাপ করুন",
                            "স্ক্রল নিচে নামান",
                            "Back চাপুন",
                            "Settings খুলুন",
                            "ঠিক আছে (OK)"
                        )
                        quickGuides.forEach { label ->
                            AssistChip(
                                onClick = {
                                    onSendPointer(
                                        helperSession.pointerX.toFloat(),
                                        helperSession.pointerY.toFloat(),
                                        label
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        Icons.Filled.TouchApp,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                label = { Text(label) }
                            )
                        }
                    }
                }

                // Call + Disconnect Controls
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                val next = if (helperSession.callState == "connected") "ended" else "connected"
                                onUpdateCallState(helperSession.sessionCode, next)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp)
                                .testTag("helper_call_toggle_button")
                        ) {
                            Icon(Icons.Filled.Call, contentDescription = null, tint = CallBlue)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (helperSession.callState == "connected") "কল শেষ" else "কল যুক্ত")
                        }
                        Button(
                            onClick = {
                                onEndSession()
                                onResetView()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp)
                                .testTag("helper_end_session_button")
                        ) {
                            Icon(Icons.Filled.Close, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("সংযোগ বন্ধ")
                        }
                    }
                }
            }
        }
    }
}
