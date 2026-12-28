package com.example.data

import android.content.Context
import com.example.R
import com.example.util.CryptoHelper
import com.example.util.OperationType
import com.example.util.handleFirestoreError
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class ShareCallRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("Google Sign-In required before accessing Firestore.")
    }

    // --- USER PROFILE & BLIND DIRECTORY INDEX ---

    fun observeProfile(userId: String): Flow<UserProfile?> = flow {
        val path = "users/$userId"
        emitAll(
            db.collection("users").document(userId)
                .snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else {
                        null
                    }
                }
                .catch { error ->
                    val fsError = unwrapFirestoreError(error)
                    if (fsError == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == userId) {
                        handleFirestoreError(fsError ?: error, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    suspend fun ensureAndUpdateProfile(
        displayName: String,
        phoneNumber: String,
        bluetoothName: String
    ): Result<UserProfile> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}"
        return try {
            val uid = requireUserId()
            val email = auth.currentUser?.email?.trim().orEmpty().ifBlank { "unknown@gmail.com" }
            val safeName = displayName.trim().take(60).ifBlank { email.substringBefore("@").ifBlank { "User" } }
            val safePhone = CryptoHelper.normalizePhone(phoneNumber).take(24)
            val safeBt = bluetoothName.trim().take(80)

            val docRef = db.collection("users").document(uid)
            path = docRef.path
            val existing = docRef.get().await()

            if (!existing.exists()) {
                val payload = mapOf(
                    "userId" to uid,
                    "email" to email,
                    "displayName" to safeName,
                    "phoneNumber" to safePhone,
                    "bluetoothName" to safeBt,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            } else {
                val oldPhone = existing.getString("phoneNumber").orEmpty()
                if (oldPhone.isNotBlank() && oldPhone != safePhone) {
                    val oldHash = CryptoHelper.phoneLookupHash(oldPhone)
                    runCatching {
                        val oldEntry = db.collection("directory").document(oldHash).get().await()
                        if (oldEntry.exists() && oldEntry.getString("ownerUid") == uid) {
                            db.collection("directory").document(oldHash).delete().await()
                        }
                    }
                }
                docRef.update(
                    mapOf(
                        "email" to email,
                        "displayName" to safeName,
                        "phoneNumber" to safePhone,
                        "bluetoothName" to safeBt,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            // Upsert blind email lookup index
            if (email.contains("@")) {
                upsertDirectoryEntry(
                    lookupHash = CryptoHelper.emailLookupHash(email),
                    ownerUid = uid,
                    displayName = safeName,
                    lookupType = "email"
                )
            }
            // Upsert blind phone lookup index
            if (safePhone.length >= 6) {
                upsertDirectoryEntry(
                    lookupHash = CryptoHelper.phoneLookupHash(safePhone),
                    ownerUid = uid,
                    displayName = safeName,
                    lookupType = "phone"
                )
            }

            Result.success(
                UserProfile(
                    id = uid,
                    userId = uid,
                    email = email,
                    displayName = safeName,
                    phoneNumber = safePhone,
                    bluetoothName = safeBt
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    private suspend fun upsertDirectoryEntry(
        lookupHash: String,
        ownerUid: String,
        displayName: String,
        lookupType: String
    ) {
        val ref = db.collection("directory").document(lookupHash)
        val snap = ref.get().await()
        if (!snap.exists()) {
            ref.set(
                mapOf(
                    "ownerUid" to ownerUid,
                    "displayName" to displayName.take(60),
                    "lookupType" to lookupType,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        } else if (snap.getString("ownerUid") == ownerUid) {
            ref.update(
                mapOf(
                    "displayName" to displayName.take(60),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        }
    }

    suspend fun lookupContactByPhoneOrEmail(rawInput: String): Result<DirectoryEntry?> {
        val trimmed = rawInput.trim()
        val isEmail = trimmed.contains("@")
        val lookupHash = if (isEmail) {
            CryptoHelper.emailLookupHash(trimmed)
        } else {
            val digits = CryptoHelper.normalizePhone(trimmed)
            if (digits.length < 6) {
                return Result.failure(IllegalArgumentException("সঠিক ফোন নাম্বার বা Gmail লিখুন।"))
            }
            CryptoHelper.phoneLookupHash(digits)
        }
        val path = "directory/$lookupHash"
        return try {
            requireUserId()
            val snap = db.collection("directory").document(lookupHash).get().await()
            val entry = if (snap.exists()) {
                snap.toObject(DirectoryEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            } else {
                null
            }
            Result.success(entry)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path)
            Result.failure(e)
        }
    }

    // --- CONVERSATIONS & REAL-TIME CHAT ---

    fun observeConversations(userId: String): Flow<List<Conversation>> = flow {
        val path = "conversations"
        emitAll(
            db.collection(path)
                .whereArrayContains("participantUids", userId)
                .snapshots()
                .map { snap ->
                    snap.toObjects(Conversation::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.updatedAt ?: it.createdAt }
                }
                .catch { error ->
                    val fsError = unwrapFirestoreError(error)
                    if (fsError == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == userId) {
                        handleFirestoreError(fsError ?: error, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeMessages(conversationId: String, userId: String): Flow<List<ChatMessage>> = flow {
        val path = "conversations/$conversationId/messages"
        emitAll(
            db.collection("conversations").document(conversationId)
                .collection("messages")
                .whereArrayContains("participantUids", userId)
                .snapshots()
                .map { snap ->
                    snap.toObjects(ChatMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.createdAt?.toDate()?.time ?: Long.MAX_VALUE }
                }
                .catch { error ->
                    val fsError = unwrapFirestoreError(error)
                    if (fsError == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == userId) {
                        handleFirestoreError(fsError ?: error, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun startOrOpenConversation(
        myName: String,
        contactPhoneOrEmail: String,
        peerDisplayNameOverride: String,
        method: String
    ): Result<Conversation> {
        var path = "conversations"
        return try {
            val uid = requireUserId()
            val trimmed = contactPhoneOrEmail.trim()
            val isEmail = trimmed.contains("@")
            val normalizedPhone = if (isEmail) "" else CryptoHelper.normalizePhone(trimmed).take(24)
            val safeMethod = when (method) {
                "email", "bluetooth" -> method
                else -> if (isEmail) "email" else "phone"
            }

            val lookup = lookupContactByPhoneOrEmail(trimmed).getOrNull()
            val peerUid = lookup?.ownerUid?.takeIf { it.isNotBlank() && it != uid }.orEmpty()
            val participants = if (peerUid.isNotBlank()) listOf(uid, peerUid).sorted() else listOf(uid)
            val convId = CryptoHelper.conversationIdFor(uid, peerUid, normalizedPhone.ifBlank { trimmed })

            val ref = db.collection("conversations").document(convId)
            path = ref.path
            val existing = ref.get().await()
            if (existing.exists()) {
                val conv = existing.toObject(Conversation::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                if (conv != null) return Result.success(conv)
            }

            val peerName = lookup?.displayName?.takeIf { it.isNotBlank() }
                ?: peerDisplayNameOverride.trim().take(60)
                ?: if (normalizedPhone.isNotBlank()) normalizedPhone else trimmed.substringBefore("@")
            val safePeerName = peerName.ifBlank { "Contact" }.take(60)
            val safeMyName = myName.trim().take(60).ifBlank { "User" }
            val intro = if (peerUid.isNotBlank()) {
                "ShareCall এ যুক্ত হয়েছেন। কল বা স্ক্রিন শেয়ারের আগে এখানে কথা বলুন।"
            } else {
                "নম্বর সংরক্ষিত হয়েছে। বন্ধুকে ShareCall এ যুক্ত হতে আমন্ত্রণ জানান।"
            }

            val payload = mapOf(
                "participantUids" to participants,
                "initiatorUid" to uid,
                "creatorDisplayName" to safeMyName,
                "peerDisplayName" to safePeerName,
                "contactPhone" to normalizedPhone,
                "contactMethod" to safeMethod,
                "lastMessage" to intro.take(300),
                "activeSessionId" to "",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            ref.set(payload).await()

            Result.success(
                Conversation(
                    id = convId,
                    participantUids = participants,
                    initiatorUid = uid,
                    creatorDisplayName = safeMyName,
                    peerDisplayName = safePeerName,
                    contactPhone = normalizedPhone,
                    contactMethod = safeMethod,
                    lastMessage = intro
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun sendMessage(
        conversation: Conversation,
        senderName: String,
        text: String,
        messageType: String = "text",
        sessionIdUpdate: String? = null
    ): Result<Unit> {
        val path = "conversations/${conversation.id}/messages"
        return try {
            val uid = requireUserId()
            val cleanText = text.trim().take(500)
            require(cleanText.isNotEmpty()) { "মেসেজ খালি হতে পারে না।" }
            val safeType = if (messageType in listOf("text", "call_log", "code_share", "session_invite")) {
                messageType
            } else {
                "text"
            }

            val convRef = db.collection("conversations").document(conversation.id)
            val msgRef = convRef.collection("messages").document()
            val safeName = senderName.trim().take(60).ifBlank { "User" }

            msgRef.set(
                mapOf(
                    "conversationId" to conversation.id,
                    "senderUid" to uid,
                    "senderName" to safeName,
                    "participantUids" to conversation.participantUids,
                    "text" to cleanText,
                    "messageType" to safeType,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()

            val convUpdate = mutableMapOf<String, Any>(
                "lastMessage" to cleanText.take(300),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (sessionIdUpdate != null) {
                convUpdate["activeSessionId"] = sessionIdUpdate.take(128)
            }
            convRef.update(convUpdate).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    // --- SHARE SESSIONS (CONSENT-BASED SCREEN SHARING) ---

    fun observeMySessions(userId: String): Flow<List<ShareSession>> {
        val hostFlow = db.collection("shareSessions")
            .whereEqualTo("hostUid", userId)
            .snapshots()
            .map { snap -> snap.toObjects(ShareSession::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
        val helperFlow = db.collection("shareSessions")
            .whereEqualTo("helperUid", userId)
            .snapshots()
            .map { snap -> snap.toObjects(ShareSession::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }

        return combine(hostFlow, helperFlow) { hosted, helped ->
            (hosted + helped)
                .distinctBy { it.id }
                .sortedByDescending { it.updatedAt ?: it.createdAt }
        }.catch { error ->
            val fsError = unwrapFirestoreError(error)
            if (fsError == null && error is CancellationException) throw error
            if (auth.currentUser?.uid == userId) {
                handleFirestoreError(fsError ?: error, OperationType.LIST, "shareSessions")
            }
            throw error
        }
    }

    fun observeSession(sessionId: String, userId: String): Flow<ShareSession?> = flow {
        val path = "shareSessions/$sessionId"
        emitAll(
            db.collection("shareSessions").document(sessionId)
                .snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(ShareSession::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else {
                        null
                    }
                }
                .catch { error ->
                    val fsError = unwrapFirestoreError(error)
                    if (fsError == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == userId) {
                        handleFirestoreError(fsError ?: error, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    fun observeLatestFrame(sessionId: String, userId: String): Flow<ScreenFrame?> = flow {
        val path = "shareSessions/$sessionId/frames/latest"
        emitAll(
            db.collection("shareSessions").document(sessionId)
                .collection("frames").document("latest")
                .snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(ScreenFrame::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else {
                        null
                    }
                }
                .catch { error ->
                    val fsError = unwrapFirestoreError(error)
                    if (fsError == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == userId) {
                        handleFirestoreError(fsError ?: error, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    suspend fun createHostSession(
        hostName: String,
        hostChannel: String,
        hostDeviceLabel: String,
        sessionPin: String
    ): Result<Pair<ShareSession, String>> {
        var path = "shareSessions"
        return try {
            val uid = requireUserId()
            val cleanPin = sessionPin.trim()
            require(cleanPin.length in 4..12) { "সেশন পাসওয়ার্ড/PIN ৪ থেকে ১২ অক্ষরের হতে হবে।" }

            val sessionCode = CryptoHelper.generateSessionCode()
            val verifyCode = CryptoHelper.generateSixDigitCode()
            val pinSalt = CryptoHelper.generateSaltHex(16)
            val pinHash = CryptoHelper.hashSecret(pinSalt, cleanPin)
            val codeSalt = CryptoHelper.generateSaltHex(16)
            val codeHash = CryptoHelper.hashSecret(codeSalt, verifyCode)
            val safeChannel = if (hostChannel == "bluetooth") "bluetooth" else "gmail"
            val safeName = hostName.trim().take(60).ifBlank { "Host" }
            val safeDevice = hostDeviceLabel.trim().take(80)

            val ref = db.collection("shareSessions").document(sessionCode)
            path = ref.path
            val payload = mapOf(
                "sessionCode" to sessionCode,
                "hostUid" to uid,
                "hostName" to safeName,
                "hostChannel" to safeChannel,
                "hostDeviceLabel" to safeDevice,
                "helperUid" to "",
                "helperName" to "",
                "pinSalt" to pinSalt,
                "pinHash" to pinHash,
                "verifyCodeSalt" to codeSalt,
                "verifyCodeHash" to codeHash,
                "status" to "waiting_helper",
                "callState" to "idle",
                "pointerX" to 0.5,
                "pointerY" to 0.5,
                "pointerAction" to "",
                "pointerSeq" to 0,
                "sharingPaused" to false,
                "frameCount" to 0,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            ref.set(payload).await()

            val session = ShareSession(
                id = sessionCode,
                sessionCode = sessionCode,
                hostUid = uid,
                hostName = safeName,
                hostChannel = safeChannel,
                hostDeviceLabel = safeDevice,
                pinSalt = pinSalt,
                pinHash = pinHash,
                verifyCodeSalt = codeSalt,
                verifyCodeHash = codeHash,
                status = "waiting_helper",
                callState = "idle"
            )
            Result.success(session to verifyCode)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun joinSessionWithPin(
        rawSessionCode: String,
        pin: String,
        helperName: String
    ): Result<ShareSession> {
        val sessionCode = rawSessionCode.trim().uppercase().filter { it.isLetterOrDigit() }
        val path = "shareSessions/$sessionCode"
        return try {
            val uid = requireUserId()
            require(sessionCode.length in 6..16) { "সঠিক সেশন কোড দিন (যেমন: SCAB1234)।" }
            require(pin.trim().length in 4..12) { "সঠিক সেশন PIN/পাসওয়ার্ড দিন।" }

            val ref = db.collection("shareSessions").document(sessionCode)
            val snap = ref.get().await()
            if (!snap.exists()) {
                return Result.failure(IllegalArgumentException("এই সেশন কোডটি পাওয়া যায়নি।"))
            }
            val session = snap.toObject(ShareSession::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: return Result.failure(IllegalStateException("সেশন ডেটা পড়া যায়নি।"))

            if (session.status == "ended") {
                return Result.failure(IllegalStateException("এই সেশনটি ইতিমধ্যে শেষ হয়ে গেছে।"))
            }
            if (session.hostUid == uid) {
                return Result.failure(IllegalStateException("নিজের তৈরি সেশনে Helper হিসেবে যুক্ত হওয়া যাবে না। অন্য ফোন থেকে চেষ্টা করুন।"))
            }
            if (!CryptoHelper.verifySecret(session.pinSalt, pin, session.pinHash)) {
                return Result.failure(IllegalArgumentException("ভুল পাসওয়ার্ড/PIN! অনুগ্রহ করে সঠিক PIN দিন।"))
            }

            if (session.helperUid == uid && (session.status == "pin_verified" || session.status == "active")) {
                return Result.success(session)
            }
            if (session.helperUid.isNotBlank() && session.helperUid != uid) {
                return Result.failure(IllegalStateException("এই সেশনটিতে ইতিমধ্যে অন্য একজন যুক্ত আছেন।"))
            }

            val safeHelperName = helperName.trim().take(60).ifBlank { "Helper" }
            ref.update(
                mapOf(
                    "helperUid" to uid,
                    "helperName" to safeHelperName,
                    "status" to "pin_verified",
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            Result.success(session.copy(helperUid = uid, helperName = safeHelperName, status = "pin_verified"))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun verifyConsentCodeAndActivate(
        session: ShareSession,
        sixDigitCode: String
    ): Result<ShareSession> {
        val path = "shareSessions/${session.sessionCode}"
        return try {
            val uid = requireUserId()
            val cleanCode = sixDigitCode.trim().filter { it.isDigit() }
            require(cleanCode.length == 6) { "৬-ডিজিটের ভেরিফিকেশন কোড লিখুন।" }
            check(session.helperUid == uid) { "আপনি এই সেশনের অনুমোদিত Helper নন।" }

            if (!CryptoHelper.verifySecret(session.verifyCodeSalt, cleanCode, session.verifyCodeHash)) {
                return Result.failure(IllegalArgumentException("ভুল কোড! হোস্টের ফোনে দেখানো সঠিক ৬-ডিজিটের কোড দিন।"))
            }

            db.collection("shareSessions").document(session.sessionCode)
                .update(
                    mapOf(
                        "status" to "active",
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()

            Result.success(session.copy(status = "active"))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun sendGuidancePointer(
        session: ShareSession,
        x: Float,
        y: Float,
        actionLabel: String
    ): Result<Unit> {
        val path = "shareSessions/${session.sessionCode}"
        return try {
            requireUserId()
            val nextSeq = (session.pointerSeq + 1L).coerceAtMost(999999L)
            db.collection("shareSessions").document(session.sessionCode)
                .update(
                    mapOf(
                        "pointerX" to x.toDouble().coerceIn(0.0, 1.0),
                        "pointerY" to y.toDouble().coerceIn(0.0, 1.0),
                        "pointerAction" to actionLabel.trim().take(80),
                        "pointerSeq" to nextSeq,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateCallState(sessionCode: String, newCallState: String): Result<Unit> {
        val path = "shareSessions/$sessionCode"
        return try {
            requireUserId()
            require(newCallState in listOf("idle", "ringing", "connected", "ended"))
            db.collection("shareSessions").document(sessionCode)
                .update(
                    mapOf(
                        "callState" to newCallState,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun toggleSharingPaused(sessionCode: String, paused: Boolean): Result<Unit> {
        val path = "shareSessions/$sessionCode"
        return try {
            requireUserId()
            db.collection("shareSessions").document(sessionCode)
                .update(
                    mapOf(
                        "sharingPaused" to paused,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun regenerateVerifyCode(sessionCode: String): Result<String> {
        val path = "shareSessions/$sessionCode"
        return try {
            requireUserId()
            val newCode = CryptoHelper.generateSixDigitCode()
            val salt = CryptoHelper.generateSaltHex(16)
            val hash = CryptoHelper.hashSecret(salt, newCode)
            db.collection("shareSessions").document(sessionCode)
                .update(
                    mapOf(
                        "verifyCodeSalt" to salt,
                        "verifyCodeHash" to hash,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(newCode)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun endSession(sessionCode: String): Result<Unit> {
        val path = "shareSessions/$sessionCode"
        return try {
            requireUserId()
            db.collection("shareSessions").document(sessionCode)
                .update(
                    mapOf(
                        "status" to "ended",
                        "callState" to "ended",
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    private fun unwrapFirestoreError(error: Throwable): FirebaseFirestoreException? {
        return generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
    }
}
