package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.ChatMessage
import com.example.data.Conversation
import com.example.data.ShareSession
import com.example.data.UiState
import com.example.ui.theme.CallBlue
import com.example.ui.theme.JetBrainsMonoFontFamily

@Composable
fun ChatScreen(
    conversationsState: UiState<List<Conversation>>,
    activeConversation: Conversation?,
    messages: List<ChatMessage>,
    activeHostSession: ShareSession?,
    currentUserId: String,
    onOpenConversation: (Conversation) -> Unit,
    onCloseConversation: () -> Unit,
    onStartChat: (phoneOrEmail: String, peerName: String, method: String) -> Unit,
    onSendMessage: (String) -> Unit,
    onShareCodeInChat: () -> Unit,
    onJumpToHelperWithCode: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var showNewChatDialog by remember { mutableStateOf(false) }

    if (activeConversation != null) {
        BackHandler { onCloseConversation() }
        ConversationDetailView(
            conversation = activeConversation,
            messages = messages,
            activeHostSession = activeHostSession,
            currentUserId = currentUserId,
            onBack = onCloseConversation,
            onCallPeer = {
                val phone = activeConversation.contactPhone
                if (phone.isNotBlank()) {
                    val dialIntent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$phone"))
                    runCatching { context.startActivity(dialIntent) }
                }
            },
            onSendSmsInvite = {
                val phone = activeConversation.contactPhone
                if (phone.isNotBlank()) {
                    val smsIntent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$phone")).apply {
                        putExtra("sms_body", "ShareCall অ্যাপে যুক্ত হয়ে চ্যাট ও নিরাপদ স্ক্রিন শেয়ার করুন।")
                    }
                    runCatching { context.startActivity(smsIntent) }
                }
            },
            onSendMessage = onSendMessage,
            onShareCodeInChat = onShareCodeInChat,
            onJumpToHelperWithCode = onJumpToHelperWithCode,
            modifier = modifier
        )
        return
    }

    val conversations = (conversationsState as? UiState.Success)?.data.orEmpty()

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 92.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Text(
                    text = "চ্যাট ও কন্টাক্ট",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "কল বা স্ক্রিন শেয়ারের আগে নাম্বার বা Gmail দিয়ে কথা বলুন।",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (conversationsState is UiState.Error) {
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = conversationsState.message,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            }

            if (conversations.isEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Chat,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(48.dp)
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = "কোনো চ্যাট এখনো নেই",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "নিচের বাটনে ট্যাপ করে বন্ধুর ফোন নাম্বার বা Gmail যুক্ত করুন।",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                items(conversations, key = { it.id }) { conv ->
                    val otherName = if (conv.initiatorUid == currentUserId) {
                        conv.peerDisplayName
                    } else {
                        conv.creatorDisplayName
                    }
                    val linkedTwoUsers = conv.participantUids.size >= 2
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenConversation(conv) }
                            .testTag("conversation_card_${conv.id}")
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primaryContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = otherName.take(1).uppercase(),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = otherName,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (linkedTwoUsers) {
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Surface(
                                            shape = CircleShape,
                                            color = MaterialTheme.colorScheme.secondaryContainer
                                        ) {
                                            Text(
                                                text = "যুক্ত",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                                if (conv.contactPhone.isNotBlank()) {
                                    Text(
                                        text = conv.contactPhone,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Text(
                                    text = conv.lastMessage,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        ExtendedFloatingActionButton(
            onClick = { showNewChatDialog = true },
            icon = { Icon(Icons.Filled.PersonAdd, contentDescription = null) },
            text = { Text("নতুন চ্যাট") },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
                .testTag("new_chat_fab")
        )
    }

    if (showNewChatDialog) {
        NewChatDialog(
            onDismiss = { showNewChatDialog = false },
            onSubmit = { contact, name, method ->
                showNewChatDialog = false
                onStartChat(contact, name, method)
            }
        )
    }
}

@Composable
private fun NewChatDialog(
    onDismiss: () -> Unit,
    onSubmit: (phoneOrEmail: String, peerName: String, method: String) -> Unit
) {
    var method by remember { mutableStateOf("phone") }
    var contactInput by remember { mutableStateOf("") }
    var peerName by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("নাম্বার বা Gmail দিয়ে চ্যাট") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = method == "phone",
                        onClick = { method = "phone" },
                        label = { Text("ফোন নাম্বার") }
                    )
                    FilterChip(
                        selected = method == "email",
                        onClick = { method = "email" },
                        label = { Text("Gmail") }
                    )
                }
                OutlinedTextField(
                    value = contactInput,
                    onValueChange = { contactInput = it },
                    label = { Text(if (method == "phone") "বন্ধুর ফোন নাম্বার" else "বন্ধুর Gmail ঠিকানা") },
                    placeholder = { Text(if (method == "phone") "01XXXXXXXXX" else "friend@gmail.com") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("new_chat_contact_input")
                )
                OutlinedTextField(
                    value = peerName,
                    onValueChange = { peerName = it },
                    label = { Text("নাম (ঐচ্ছিক)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("new_chat_name_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSubmit(contactInput, peerName, method) },
                enabled = contactInput.trim().length >= 5,
                modifier = Modifier.testTag("new_chat_confirm_button")
            ) {
                Text("চ্যাট শুরু করুন")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("বাতিল") }
        }
    )
}

@Composable
private fun ConversationDetailView(
    conversation: Conversation,
    messages: List<ChatMessage>,
    activeHostSession: ShareSession?,
    currentUserId: String,
    onBack: () -> Unit,
    onCallPeer: () -> Unit,
    onSendSmsInvite: () -> Unit,
    onSendMessage: (String) -> Unit,
    onShareCodeInChat: () -> Unit,
    onJumpToHelperWithCode: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var draft by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    val peerName = if (conversation.initiatorUid == currentUserId) {
        conversation.peerDisplayName
    } else {
        conversation.creatorDisplayName
    }

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Chat Header
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            tonalElevation = 2.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("chat_back_button")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "ফিরে যান")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = peerName,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (conversation.contactPhone.isNotBlank()) conversation.contactPhone else "Gmail লিংকড চ্যাট",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (conversation.contactPhone.isNotBlank()) {
                    IconButton(onClick = onCallPeer, modifier = Modifier.testTag("chat_call_button")) {
                        Icon(
                            imageVector = Icons.Filled.Call,
                            contentDescription = "কল করুন",
                            tint = CallBlue
                        )
                    }
                    IconButton(onClick = onSendSmsInvite, modifier = Modifier.testTag("chat_sms_button")) {
                        Icon(
                            imageVector = Icons.Filled.Sms,
                            contentDescription = "SMS আমন্ত্রণ",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }

        // Quick Share Code Bar
        if (activeHostSession != null && activeHostSession.status != "ended") {
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onShareCodeInChat)
                    .testTag("chat_share_code_banner")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.Key,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "সক্রিয় সেশন ${activeHostSession.sessionCode} ও কোড এই চ্যাটে পাঠান",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }
        }

        // Messages List
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(messages, key = { it.id }) { msg ->
                val isMine = msg.senderUid == currentUserId
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = if (isMine) Arrangement.End else Arrangement.Start
                ) {
                    Surface(
                        shape = RoundedCornerShape(
                            topStart = 18.dp,
                            topEnd = 18.dp,
                            bottomStart = if (isMine) 18.dp else 4.dp,
                            bottomEnd = if (isMine) 4.dp else 18.dp
                        ),
                        color = when {
                            msg.messageType == "code_share" -> MaterialTheme.colorScheme.tertiaryContainer
                            isMine -> MaterialTheme.colorScheme.primary
                            else -> MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                        modifier = Modifier
                            .widthIn(max = 300.dp)
                            .clickable(enabled = msg.messageType == "code_share" && !isMine) {
                                val codeMatch = Regex("SC[A-Z0-9]{6}").find(msg.text)?.value
                                if (!codeMatch.isNullOrBlank()) {
                                    onJumpToHelperWithCode(codeMatch)
                                }
                            }
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                            Text(
                                text = msg.text,
                                style = MaterialTheme.typography.bodyMedium,
                                fontFamily = if (msg.messageType == "code_share") JetBrainsMonoFontFamily else null,
                                color = when {
                                    msg.messageType == "code_share" -> MaterialTheme.colorScheme.onTertiaryContainer
                                    isMine -> MaterialTheme.colorScheme.onPrimary
                                    else -> MaterialTheme.colorScheme.onSurface
                                }
                            )
                            if (msg.messageType == "code_share" && !isMine) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "যুক্ত হতে এখানে ট্যাপ করুন →",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }
        }

        // Message Composer
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            tonalElevation = 4.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    placeholder = { Text("মেসেজ লিখুন...") },
                    maxLines = 3,
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("chat_message_input")
                )
                Spacer(modifier = Modifier.width(8.dp))
                IconButton(
                    onClick = {
                        if (draft.isNotBlank()) {
                            onSendMessage(draft)
                            draft = ""
                        }
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary)
                        .testTag("chat_send_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Send,
                        contentDescription = "পাঠান",
                        tint = MaterialTheme.colorScheme.onPrimary
                    )
                }
            }
        }
    }
}
