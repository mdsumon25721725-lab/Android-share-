package com.example.ui.viewmodel

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AppTab
import com.example.data.BluetoothDeviceInfo
import com.example.data.ChatMessage
import com.example.data.Conversation
import com.example.data.ScreenFrame
import com.example.data.ShareCallRepository
import com.example.data.ShareSession
import com.example.data.UiState
import com.example.data.UserProfile
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class ShareCallViewModel(
    private val repository: ShareCallRepository,
    val currentUserId: String,
    private val initialEmail: String,
    private val initialDisplayName: String
) : ViewModel() {

    private val _selectedTab = MutableStateFlow(AppTab.HOME)
    val selectedTab: StateFlow<AppTab> = _selectedTab.asStateFlow()

    private val _bannerMessage = MutableStateFlow<String?>(null)
    val bannerMessage: StateFlow<String?> = _bannerMessage.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    // Profile stream
    val profileState: StateFlow<UiState<UserProfile?>> = repository.observeProfile(currentUserId)
        .map<UserProfile?, UiState<UserProfile?>> { UiState.Success(it) }
        .catch { error -> handleStreamError("profile", error) { emit(UiState.Error(it)) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    // Conversations stream
    val conversationsState: StateFlow<UiState<List<Conversation>>> = repository.observeConversations(currentUserId)
        .map<List<Conversation>, UiState<List<Conversation>>> { UiState.Success(it) }
        .catch { error -> handleStreamError("conversations", error) { emit(UiState.Error(it)) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    // My sessions (hosted + helped)
    val sessionsState: StateFlow<UiState<List<ShareSession>>> = repository.observeMySessions(currentUserId)
        .map<List<ShareSession>, UiState<List<ShareSession>>> { UiState.Success(it) }
        .catch { error -> handleStreamError("sessions", error) { emit(UiState.Error(it)) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    // Active chat thread
    private val _activeConversation = MutableStateFlow<Conversation?>(null)
    val activeConversation: StateFlow<Conversation?> = _activeConversation.asStateFlow()

    private val _messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val messages: StateFlow<List<ChatMessage>> = _messages.asStateFlow()
    private var messagesJob: Job? = null

    // Host mode active session & local-only 6-digit verification code (NEVER stored plaintext in Firestore)
    private val _hostSession = MutableStateFlow<ShareSession?>(null)
    val hostSession: StateFlow<ShareSession?> = _hostSession.asStateFlow()

    private val _hostPlainVerifyCode = MutableStateFlow("")
    val hostPlainVerifyCode: StateFlow<String> = _hostPlainVerifyCode.asStateFlow()
    private var hostSessionJob: Job? = null

    // Helper mode active session & live frame preview
    private val _helperSession = MutableStateFlow<ShareSession?>(null)
    val helperSession: StateFlow<ShareSession?> = _helperSession.asStateFlow()

    private val _helperFrame = MutableStateFlow<ScreenFrame?>(null)
    val helperFrame: StateFlow<ScreenFrame?> = _helperFrame.asStateFlow()
    private var helperSessionJob: Job? = null
    private var helperFrameJob: Job? = null

    // Paired Bluetooth devices (loaded after runtime permission check)
    private val _pairedDevices = MutableStateFlow<List<BluetoothDeviceInfo>>(emptyList())
    val pairedDevices: StateFlow<List<BluetoothDeviceInfo>> = _pairedDevices.asStateFlow()

    init {
        // Ensure initial private profile & Gmail lookup entry exist on first login
        viewModelScope.launch {
            val result = repository.ensureAndUpdateProfile(
                displayName = initialDisplayName.ifBlank { initialEmail.substringBefore("@").ifBlank { "ShareCall User" } },
                phoneNumber = "",
                bluetoothName = ""
            )
            result.onFailure {
                Log.w(TAG, "Initial profile bootstrap note: ${it.message}")
            }
        }
    }

    fun selectTab(tab: AppTab) {
        _selectedTab.value = tab
    }

    fun clearBanner() {
        _bannerMessage.value = null
    }

    fun sendNotificationMessage(message: String) {
        _bannerMessage.value = message
    }

    fun currentDisplayName(): String {
        val loaded = (profileState.value as? UiState.Success)?.data?.displayName
        return loaded?.takeIf { it.isNotBlank() }
            ?: initialDisplayName.ifBlank { initialEmail.substringBefore("@").ifBlank { "User" } }
    }

    fun saveProfile(displayName: String, phoneNumber: String, bluetoothName: String) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = repository.ensureAndUpdateProfile(displayName, phoneNumber, bluetoothName)
            _isBusy.value = false
            res.onSuccess {
                _bannerMessage.value = "প্রোফাইল ও ফোন/Gmail লিংক সংরক্ষিত হয়েছে।"
            }.onFailure {
                _bannerMessage.value = it.localizedMessage ?: "প্রোফাইল সংরক্ষণ ব্যর্থ হয়েছে।"
            }
        }
    }

    fun openConversation(conversation: Conversation) {
        _activeConversation.value = conversation
        _selectedTab.value = AppTab.CHAT
        messagesJob?.cancel()
        messagesJob = viewModelScope.launch {
            repository.observeMessages(conversation.id, currentUserId)
                .catch { error ->
                    val fsError = unwrapFirestoreError(error)
                    if (fsError == null && error is CancellationException) throw error
                    _bannerMessage.value = (fsError ?: error).localizedMessage ?: "চ্যাট লোড করা যায়নি।"
                }
                .collect { list -> _messages.value = list }
        }
    }

    fun closeConversation() {
        messagesJob?.cancel()
        messagesJob = null
        _activeConversation.value = null
        _messages.value = emptyList()
    }

    fun startChatWithContact(phoneOrEmail: String, peerName: String, method: String) {
        if (phoneOrEmail.trim().length < 5) {
            _bannerMessage.value = "সঠিক ফোন নাম্বার বা Gmail লিখুন।"
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            val res = repository.startOrOpenConversation(
                myName = currentDisplayName(),
                contactPhoneOrEmail = phoneOrEmail,
                peerDisplayNameOverride = peerName,
                method = method
            )
            _isBusy.value = false
            res.onSuccess { conv ->
                openConversation(conv)
            }.onFailure {
                _bannerMessage.value = it.localizedMessage ?: "চ্যাট শুরু করা যায়নি।"
            }
        }
    }

    fun sendChatMessage(text: String, messageType: String = "text", sessionIdUpdate: String? = null) {
        val conv = _activeConversation.value ?: return
        if (text.isBlank()) return
        viewModelScope.launch {
            val res = repository.sendMessage(
                conversation = conv,
                senderName = currentDisplayName(),
                text = text,
                messageType = messageType,
                sessionIdUpdate = sessionIdUpdate
            )
            res.onFailure {
                _bannerMessage.value = it.localizedMessage ?: "মেসেজ পাঠানো যায়নি।"
            }
        }
    }

    fun createHostSession(channel: String, deviceLabel: String, sessionPin: String) {
        if (sessionPin.trim().length !in 4..12) {
            _bannerMessage.value = "সেশন পাসওয়ার্ড/PIN ৪ থেকে ১২ অক্ষরের হতে হবে।"
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            val res = repository.createHostSession(
                hostName = currentDisplayName(),
                hostChannel = channel,
                hostDeviceLabel = deviceLabel,
                sessionPin = sessionPin
            )
            _isBusy.value = false
            res.onSuccess { (session, plainCode) ->
                _hostPlainVerifyCode.value = plainCode
                watchHostSession(session.sessionCode)
                _selectedTab.value = AppTab.HOST
                _bannerMessage.value = "সেশন তৈরি হয়েছে: ${session.sessionCode}"
            }.onFailure {
                _bannerMessage.value = it.localizedMessage ?: "সেশন তৈরি করা যায়নি।"
            }
        }
    }

    fun watchHostSession(sessionCode: String) {
        hostSessionJob?.cancel()
        hostSessionJob = viewModelScope.launch {
            repository.observeSession(sessionCode, currentUserId)
                .catch { error ->
                    val fsError = unwrapFirestoreError(error)
                    if (fsError == null && error is CancellationException) throw error
                    _bannerMessage.value = (fsError ?: error).localizedMessage ?: "সেশন আপডেট ব্যর্থ।"
                }
                .collect { session ->
                    _hostSession.value = session
                    if (session?.status == "ended") {
                        _hostPlainVerifyCode.value = ""
                    }
                }
        }
    }

    fun regenerateHostCode() {
        val code = _hostSession.value?.sessionCode ?: return
        viewModelScope.launch {
            val res = repository.regenerateVerifyCode(code)
            res.onSuccess { newCode ->
                _hostPlainVerifyCode.value = newCode
                _bannerMessage.value = "নতুন ৬-ডিজিটের ভেরিফিকেশন কোড তৈরি হয়েছে।"
            }.onFailure {
                _bannerMessage.value = it.localizedMessage ?: "কোড পরিবর্তন করা যায়নি।"
            }
        }
    }

    fun shareCodeInActiveChat() {
        val conv = _activeConversation.value
        val session = _hostSession.value
        val verifyCode = _hostPlainVerifyCode.value
        if (conv == null || session == null) {
            _bannerMessage.value = "প্রথমে চ্যাট ট্যাবে একজন কন্টাক্ট নির্বাচন করুন।"
            return
        }
        val msg = buildString {
            append("ShareCall সেশন কোড: ${session.sessionCode}")
            if (verifyCode.isNotBlank()) {
                append("\nঅনুমোদন ভেরিফিকেশন কোড: $verifyCode")
            }
        }
        sendChatMessage(msg, messageType = "code_share", sessionIdUpdate = session.sessionCode)
        _bannerMessage.value = "চ্যাটে সেশন ও অনুমোদন কোড পাঠানো হয়েছে।"
    }

    fun joinSessionAsHelper(sessionCode: String, pin: String) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = repository.joinSessionWithPin(
                rawSessionCode = sessionCode,
                pin = pin,
                helperName = currentDisplayName()
            )
            _isBusy.value = false
            res.onSuccess { session ->
                watchHelperSession(session.sessionCode)
                _selectedTab.value = AppTab.HELPER
                _bannerMessage.value = "PIN মিলেছে! এখন হোস্টের কাছ থেকে ৬-ডিজিটের কোড নিন।"
            }.onFailure {
                _bannerMessage.value = it.localizedMessage ?: "সেশনে যুক্ত হওয়া যায়নি।"
            }
        }
    }

    fun verifyCodeAsHelper(sixDigitCode: String) {
        val session = _helperSession.value ?: return
        viewModelScope.launch {
            _isBusy.value = true
            val res = repository.verifyConsentCodeAndActivate(session, sixDigitCode)
            _isBusy.value = false
            res.onSuccess {
                _bannerMessage.value = "কোড যাচাই সম্পন্ন! লাইভ স্ক্রিন শেয়ার চালু হচ্ছে।"
            }.onFailure {
                _bannerMessage.value = it.localizedMessage ?: "কোড মিলেনি।"
            }
        }
    }

    fun watchHelperSession(sessionCode: String) {
        helperSessionJob?.cancel()
        helperFrameJob?.cancel()
        helperSessionJob = viewModelScope.launch {
            repository.observeSession(sessionCode, currentUserId)
                .catch { error ->
                    val fsError = unwrapFirestoreError(error)
                    if (fsError == null && error is CancellationException) throw error
                    _bannerMessage.value = (fsError ?: error).localizedMessage ?: "হেল্পার সেশন ত্রুটি।"
                }
                .collect { session ->
                    _helperSession.value = session
                }
        }
        helperFrameJob = viewModelScope.launch {
            repository.observeLatestFrame(sessionCode, currentUserId)
                .catch { error ->
                    val fsError = unwrapFirestoreError(error)
                    if (fsError == null && error is CancellationException) throw error
                    Log.w(TAG, "Frame listener paused: ${(fsError ?: error).message}")
                }
                .collect { frame ->
                    _helperFrame.value = frame
                }
        }
    }

    fun sendGuidancePointer(x: Float, y: Float, label: String) {
        val session = _helperSession.value ?: return
        viewModelScope.launch {
            repository.sendGuidancePointer(session, x, y, label)
                .onFailure {
                    _bannerMessage.value = it.localizedMessage ?: "গাইডেন্স পয়েন্টার পাঠানো যায়নি।"
                }
        }
    }

    fun updateCallState(sessionCode: String, newState: String) {
        viewModelScope.launch {
            repository.updateCallState(sessionCode, newState)
                .onFailure { _bannerMessage.value = it.localizedMessage ?: "কল স্ট্যাটাস আপডেট ব্যর্থ।" }
        }
    }

    fun toggleHostPaused(paused: Boolean) {
        val session = _hostSession.value ?: return
        viewModelScope.launch {
            repository.toggleSharingPaused(session.sessionCode, paused)
        }
    }

    fun endHostSession() {
        val code = _hostSession.value?.sessionCode ?: return
        viewModelScope.launch {
            repository.endSession(code)
            _hostPlainVerifyCode.value = ""
        }
    }

    fun endHelperSession() {
        val code = _helperSession.value?.sessionCode ?: return
        viewModelScope.launch {
            repository.endSession(code)
            helperFrameJob?.cancel()
            _helperFrame.value = null
        }
    }

    fun clearHostSessionView() {
        hostSessionJob?.cancel()
        _hostSession.value = null
        _hostPlainVerifyCode.value = ""
    }

    fun clearHelperSessionView() {
        helperSessionJob?.cancel()
        helperFrameJob?.cancel()
        _helperSession.value = null
        _helperFrame.value = null
    }

    @SuppressLint("MissingPermission")
    fun loadPairedBluetoothDevices(context: Context) {
        try {
            val manager = context.getSystemService(BluetoothManager::class.java)
            val adapter = manager?.adapter
            if (adapter == null) {
                _bannerMessage.value = "এই ডিভাইসে Bluetooth সাপোর্ট পাওয়া যায়নি।"
                return
            }
            val bonded = adapter.bondedDevices.orEmpty().map { device ->
                BluetoothDeviceInfo(
                    name = device.name?.takeIf { it.isNotBlank() } ?: "Bluetooth Device",
                    addressSuffix = device.address?.takeLast(5).orEmpty()
                )
            }
            _pairedDevices.value = bonded
            if (bonded.isEmpty()) {
                _bannerMessage.value = "কোনো পেয়ার করা Bluetooth ডিভাইস পাওয়া যায়নি।"
            }
        } catch (e: SecurityException) {
            _bannerMessage.value = "Bluetooth ডিভাইস দেখতে অনুমতি প্রয়োজন।"
        } catch (e: Exception) {
            _bannerMessage.value = e.localizedMessage ?: "Bluetooth তালিকা পড়া যায়নি।"
        }
    }

    private suspend inline fun handleStreamError(
        name: String,
        error: Throwable,
        emitError: (String) -> Unit
    ) {
        val firestoreError = unwrapFirestoreError(error)
        if (firestoreError == null && error is CancellationException) throw error
        val rootError = firestoreError ?: error
        Log.w(TAG, "Error observing $name", rootError)
        emitError(rootError.message ?: "ডেটা লোড করা যায়নি।")
    }

    private fun unwrapFirestoreError(error: Throwable): FirebaseFirestoreException? {
        return generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
    }

    override fun onCleared() {
        messagesJob?.cancel()
        hostSessionJob?.cancel()
        helperSessionJob?.cancel()
        helperFrameJob?.cancel()
        super.onCleared()
    }

    private companion object {
        const val TAG = "ShareCallVM"
        const val STOP_TIMEOUT_MS = 5000L
    }
}
