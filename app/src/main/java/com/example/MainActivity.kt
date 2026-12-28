package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.ScreenShare
import androidx.compose.material.icons.filled.SupportAgent
import androidx.compose.material.icons.outlined.Chat
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.ScreenShare
import androidx.compose.material.icons.outlined.SupportAgent
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.auth.isFirebaseReady
import com.example.auth.safeCurrentUser
import com.example.auth.signOut
import com.example.data.AppTab
import com.example.data.ShareCallRepository
import com.example.data.UiState
import com.example.service.ScreenShareService
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.ChatScreen
import com.example.ui.screens.HelperConnectScreen
import com.example.ui.screens.HomeDashboardScreen
import com.example.ui.screens.HostShareScreen
import com.example.ui.screens.NoInternetScreen
import com.example.ui.screens.SettingsProfileScreen
import com.example.ui.theme.ShareCallTheme
import com.example.ui.viewmodel.ShareCallViewModel
import com.example.util.ConnectivityObserver
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ShareCallTheme {
                AppContent()
            }
        }
    }
}

private data class NavItem(
    val tab: AppTab,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

private val navItems = listOf(
    NavItem(AppTab.HOME, "হোম", Icons.Filled.Home, Icons.Outlined.Home, "nav_home"),
    NavItem(AppTab.CHAT, "চ্যাট", Icons.Filled.Chat, Icons.Outlined.Chat, "nav_chat"),
    NavItem(AppTab.HOST, "শেয়ার", Icons.Filled.ScreenShare, Icons.Outlined.ScreenShare, "nav_host"),
    NavItem(AppTab.HELPER, "সাহায্য", Icons.Filled.SupportAgent, Icons.Outlined.SupportAgent, "nav_helper"),
    NavItem(AppTab.PROFILE, "প্রোফাইল", Icons.Filled.Person, Icons.Outlined.Person, "nav_profile")
)

@Composable
fun AppContent() {
    val context = LocalContext.current
    var retryTick by remember { mutableStateOf(0) }
    val networkOnline by remember(context, retryTick) {
        ConnectivityObserver.observeIsOnline(context)
    }.collectAsStateWithLifecycle(initialValue = ConnectivityObserver.isOnlineNow(context))
    val firebaseReady = remember(context) { isFirebaseReady(context) }
    var currentUser by remember(firebaseReady) {
        mutableStateOf(if (firebaseReady) safeCurrentUser(context) else null)
    }

    DisposableEffect(firebaseReady) {
        if (!firebaseReady) {
            return@DisposableEffect onDispose {}
        }
        val auth = runCatching { Firebase.auth }.getOrNull() ?: return@DisposableEffect onDispose {}
        val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
            currentUser = firebaseAuth.currentUser
        }
        auth.addAuthStateListener(listener)
        onDispose { runCatching { auth.removeAuthStateListener(listener) } }
    }

    if (!networkOnline) {
        NoInternetScreen(
            onRetry = { retryTick += 1 }
        )
        return
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(
            firebaseReady = firebaseReady,
            onAuthSuccess = { currentUser = safeCurrentUser(context) }
        )
    } else {
        key(user.uid) {
            AuthenticatedShareCallApp(
                currentUserId = user.uid,
                userEmail = user.email.orEmpty(),
                userDisplayName = user.displayName.orEmpty(),
                onSignedOut = { currentUser = null }
            )
        }
    }
}

@Composable
private fun AuthenticatedShareCallApp(
    currentUserId: String,
    userEmail: String,
    userDisplayName: String,
    onSignedOut: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { runCatching { CredentialManager.create(context) }.getOrNull() }

    val vm: ShareCallViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                ShareCallViewModel(
                    repository = ShareCallRepository(db),
                    currentUserId = currentUserId,
                    initialEmail = userEmail,
                    initialDisplayName = userDisplayName
                )
            }
        }
    )

    val selectedTab by vm.selectedTab.collectAsStateWithLifecycle()
    val profileState by vm.profileState.collectAsStateWithLifecycle()
    val conversationsState by vm.conversationsState.collectAsStateWithLifecycle()
    val sessionsState by vm.sessionsState.collectAsStateWithLifecycle()
    val activeConversation by vm.activeConversation.collectAsStateWithLifecycle()
    val messages by vm.messages.collectAsStateWithLifecycle()
    val hostSession by vm.hostSession.collectAsStateWithLifecycle()
    val plainVerifyCode by vm.hostPlainVerifyCode.collectAsStateWithLifecycle()
    val helperSession by vm.helperSession.collectAsStateWithLifecycle()
    val helperFrame by vm.helperFrame.collectAsStateWithLifecycle()
    val pairedDevices by vm.pairedDevices.collectAsStateWithLifecycle()
    val isBusy by vm.isBusy.collectAsStateWithLifecycle()
    val bannerMessage by vm.bannerMessage.collectAsStateWithLifecycle()
    val isScreenSharingLive by ScreenShareService.isSharing.collectAsStateWithLifecycle()

    var prefilledHelperCode by remember { mutableStateOf("") }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(bannerMessage) {
        val msg = bannerMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        vm.clearBanner()
    }

    val currentProfile = (profileState as? UiState.Success)?.data

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (!useRail) {
                    NavigationBar {
                        navItems.forEach { item ->
                            val selected = selectedTab == item.tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { vm.selectTab(item.tab) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                        contentDescription = item.label
                                    )
                                },
                                label = { Text(item.label) },
                                modifier = Modifier.testTag(item.testTag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail {
                        navItems.forEach { item ->
                            val selected = selectedTab == item.tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { vm.selectTab(item.tab) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                        contentDescription = item.label
                                    )
                                },
                                label = { Text(item.label) },
                                modifier = Modifier.testTag(item.testTag)
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    val contentModifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 720.dp)

                    when (selectedTab) {
                        AppTab.HOME -> HomeDashboardScreen(
                            profileState = profileState,
                            sessionsState = sessionsState,
                            currentUserId = currentUserId,
                            isScreenSharingLive = isScreenSharingLive,
                            onNavigate = { vm.selectTab(it) },
                            onOpenHostSession = { session ->
                                vm.watchHostSession(session.sessionCode)
                                vm.selectTab(AppTab.HOST)
                            },
                            onOpenHelperSession = { session ->
                                vm.watchHelperSession(session.sessionCode)
                                vm.selectTab(AppTab.HELPER)
                            },
                            modifier = contentModifier
                        )

                        AppTab.CHAT -> ChatScreen(
                            conversationsState = conversationsState,
                            activeConversation = activeConversation,
                            messages = messages,
                            activeHostSession = hostSession,
                            currentUserId = currentUserId,
                            onOpenConversation = { vm.openConversation(it) },
                            onCloseConversation = { vm.closeConversation() },
                            onStartChat = { contact, peerName, method ->
                                vm.startChatWithContact(contact, peerName, method)
                            },
                            onSendMessage = { vm.sendChatMessage(it) },
                            onShareCodeInChat = { vm.shareCodeInActiveChat() },
                            onJumpToHelperWithCode = { code ->
                                prefilledHelperCode = code
                                vm.selectTab(AppTab.HELPER)
                            },
                            modifier = contentModifier
                        )

                        AppTab.HOST -> HostShareScreen(
                            profile = currentProfile,
                            hostSession = hostSession,
                            plainVerifyCode = plainVerifyCode,
                            pairedDevices = pairedDevices,
                            isBusy = isBusy,
                            isScreenSharingLive = isScreenSharingLive,
                            onCreateSession = { channel, label, pin ->
                                vm.createHostSession(channel, label, pin)
                            },
                            onRegenerateCode = { vm.regenerateHostCode() },
                            onShareCodeInChat = { vm.shareCodeInActiveChat() },
                            onTogglePaused = { vm.toggleHostPaused(it) },
                            onUpdateCallState = { code, state -> vm.updateCallState(code, state) },
                            onEndSession = { vm.endHostSession() },
                            onResetView = { vm.clearHostSessionView() },
                            onLoadPairedBluetooth = { vm.loadPairedBluetoothDevices(context) },
                            onNotify = { msg ->
                                // Trigger snackbar directly via coroutine
                                vm.sendNotificationMessage(msg)
                            },
                            modifier = contentModifier
                        )

                        AppTab.HELPER -> HelperConnectScreen(
                            prefilledSessionCode = prefilledHelperCode,
                            helperSession = helperSession,
                            liveFrame = helperFrame,
                            isBusy = isBusy,
                            onJoinWithPin = { code, pin -> vm.joinSessionAsHelper(code, pin) },
                            onVerifyCode = { vm.verifyCodeAsHelper(it) },
                            onSendPointer = { x, y, label -> vm.sendGuidancePointer(x, y, label) },
                            onUpdateCallState = { code, state -> vm.updateCallState(code, state) },
                            onEndSession = { vm.endHelperSession() },
                            onResetView = { vm.clearHelperSessionView() },
                            modifier = contentModifier
                        )

                        AppTab.PROFILE -> SettingsProfileScreen(
                            profile = currentProfile,
                            userEmail = userEmail,
                            isBusy = isBusy,
                            onSaveProfile = { name, phone, bt -> vm.saveProfile(name, phone, bt) },
                            onSignOut = {
                                ScreenShareService.stop(context)
                                signOut(credentialManager, scope, onSignedOut)
                            },
                            modifier = contentModifier
                        )
                    }
                }
            }
        }
    }
}
