package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val email: String = "",
    val displayName: String = "",
    val phoneNumber: String = "",
    val bluetoothName: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class DirectoryEntry(
    @DocumentId val id: String = "",
    val ownerUid: String = "",
    val displayName: String = "",
    val lookupType: String = "phone",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Conversation(
    @DocumentId val id: String = "",
    val participantUids: List<String> = emptyList(),
    val initiatorUid: String = "",
    val creatorDisplayName: String = "",
    val peerDisplayName: String = "",
    val contactPhone: String = "",
    val contactMethod: String = "phone",
    val lastMessage: String = "",
    val activeSessionId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ChatMessage(
    @DocumentId val id: String = "",
    val conversationId: String = "",
    val senderUid: String = "",
    val senderName: String = "",
    val participantUids: List<String> = emptyList(),
    val text: String = "",
    val messageType: String = "text",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ShareSession(
    @DocumentId val id: String = "",
    val sessionCode: String = "",
    val hostUid: String = "",
    val hostName: String = "",
    val hostChannel: String = "gmail",
    val hostDeviceLabel: String = "",
    val helperUid: String = "",
    val helperName: String = "",
    val pinSalt: String = "",
    val pinHash: String = "",
    val verifyCodeSalt: String = "",
    val verifyCodeHash: String = "",
    val status: String = "waiting_helper",
    val callState: String = "idle",
    val pointerX: Double = 0.5,
    val pointerY: Double = 0.5,
    val pointerAction: String = "",
    val pointerSeq: Long = 0L,
    val sharingPaused: Boolean = false,
    val frameCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ScreenFrame(
    @DocumentId val id: String = "",
    val hostUid: String = "",
    val helperUid: String = "",
    val frameBase64: String = "",
    val width: Long = 0L,
    val height: Long = 0L,
    val frameSeq: Long = 0L,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

data class BluetoothDeviceInfo(
    val name: String,
    val addressSuffix: String
)

enum class AppTab {
    HOME,
    CHAT,
    HOST,
    HELPER,
    PROFILE
}
