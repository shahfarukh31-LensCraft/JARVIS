package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.Radar
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.auth.signOut
import com.example.data.DataUiState
import com.example.data.GeminiAiRepository
import com.example.data.JarvisFirestoreRepository
import com.example.data.JarvisPreferences
import com.example.firebase.configureAppCheck
import com.example.modules.ModuleRegistry
import com.example.service.JarvisForegroundService
import com.example.service.JarvisServiceBridge
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.HudScreen
import com.example.ui.screens.MemoryScreen
import com.example.ui.screens.ModulesScreen
import com.example.ui.screens.SystemScreen
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.JarvisTheme
import com.example.ui.theme.ObsidianBlack
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth

private const val ROUTE_HUD = "hud"
private const val ROUTE_MEMORY = "memory"
private const val ROUTE_MODULES = "modules"
private const val ROUTE_SYSTEM = "system"

private data class NavDestination(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val tag: String
)

private val destinations = listOf(
    NavDestination(ROUTE_HUD, "HUD", Icons.Rounded.Radar, Icons.Outlined.Radar, "nav_hud"),
    NavDestination(ROUTE_MEMORY, "Memory", Icons.Rounded.Forum, Icons.Outlined.Forum, "nav_memory"),
    NavDestination(ROUTE_MODULES, "Modules", Icons.Rounded.Extension, Icons.Outlined.Extension, "nav_modules"),
    NavDestination(ROUTE_SYSTEM, "System", Icons.Rounded.Settings, Icons.Outlined.Settings, "nav_system")
)

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Step 1 (REQUIRED): Configure App Check with launch intent BEFORE Compose UI or ViewModels.
        configureAppCheck(this, intent)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )

        handleWakeIntent(intent)

        setContent {
            JarvisTheme {
                JarvisRoot(
                    onApplyLockScreenMode = { enabled -> applyLockScreenFlags(enabled) }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleWakeIntent(intent)
    }

    private fun handleWakeIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(JarvisForegroundService.EXTRA_WAKE_TRIGGERED, false) == true) {
            val cmd = intent.getStringExtra(JarvisForegroundService.EXTRA_WAKE_COMMAND).orEmpty()
            JarvisServiceBridge.emitWakeCommand(cmd)
        }
    }

    private fun applyLockScreenFlags(enabled: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(enabled)
            setTurnScreenOn(enabled)
        } else {
            @Suppress("DEPRECATION")
            if (enabled) {
                window.addFlags(
                    WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                        WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
                )
            } else {
                window.clearFlags(
                    WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                        WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
                )
            }
        }
    }
}

@Composable
private fun JarvisRoot(
    onApplyLockScreenMode: (Boolean) -> Unit
) {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    if (currentUser == null) {
        AuthScreen(
            onAuthSuccess = { currentUser = Firebase.auth.currentUser }
        )
    } else {
        val user = currentUser!!
        key(user.uid) {
            JarvisAuthenticatedShell(
                userId = user.uid,
                userEmail = user.email.orEmpty(),
                userDisplayName = user.displayName.orEmpty(),
                onApplyLockScreenMode = onApplyLockScreenMode
            )
        }
    }
}

@Composable
private fun JarvisAuthenticatedShell(
    userId: String,
    userEmail: String,
    userDisplayName: String,
    onApplyLockScreenMode: (Boolean) -> Unit
) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: JarvisViewModel = viewModel(
        key = userId,
        factory = viewModelFactory {
            initializer {
                JarvisViewModel(
                    appContext = appContext,
                    firestoreRepository = JarvisFirestoreRepository(appContext),
                    geminiRepository = GeminiAiRepository(),
                    moduleRegistry = ModuleRegistry()
                )
            }
        }
    )

    val preferencesState by viewModel.preferencesState.collectAsStateWithLifecycle()
    val messagesState by viewModel.messagesState.collectAsStateWithLifecycle()
    val aiStreamState by viewModel.aiStreamState.collectAsStateWithLifecycle()
    val assistantStatus by viewModel.assistantStatus.collectAsStateWithLifecycle()
    val rmsLevel by viewModel.rmsDb.collectAsStateWithLifecycle()
    val partialTranscript by viewModel.partialTranscript.collectAsStateWithLifecycle()
    val telemetry by viewModel.telemetry.collectAsStateWithLifecycle()
    val statusBanner by viewModel.statusBanner.collectAsStateWithLifecycle()
    val lastModuleAction by viewModel.lastModuleAction.collectAsStateWithLifecycle()
    val hasMicPermission by viewModel.hasMicPermission.collectAsStateWithLifecycle()
    val isServiceRunning by viewModel.isForegroundServiceRunning.collectAsStateWithLifecycle()
    val availableVoices by viewModel.availableVoices.collectAsStateWithLifecycle()
    val updateStatus by viewModel.updateStatus.collectAsStateWithLifecycle()

    val prefs = (preferencesState as? DataUiState.Success)?.data ?: JarvisPreferences(userId = userId)
    val messages = (messagesState as? DataUiState.Success)?.data.orEmpty()
    val latestReply = messages.lastOrNull { it.role == "model" }

    var hasNotifPermission by remember {
        mutableStateOf(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
            } else true
        )
    }

    val micLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.setMicPermissionGranted(granted)
    }

    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotifPermission = granted
    }

    LaunchedEffect(Unit) {
        val micGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        viewModel.setMicPermissionGranted(micGranted)
        viewModel.refreshTelemetry()
    }

    LaunchedEffect(prefs.lockScreenEnabled) {
        onApplyLockScreenMode(prefs.lockScreenEnabled)
    }

    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route ?: ROUTE_HUD

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(ObsidianBlack, CarbonSurface, ObsidianBlack)
                )
            )
    ) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            containerColor = androidx.compose.ui.graphics.Color.Transparent,
            contentWindowInsets = WindowInsets.safeDrawing,
            bottomBar = {
                if (!useRail) {
                    NavigationBar(
                        containerColor = CarbonSurface.copy(alpha = 0.96f),
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        windowInsets = WindowInsets.navigationBars
                    ) {
                        destinations.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    if (currentRoute != dest.route) {
                                        navController.navigate(dest.route) {
                                            popUpTo(ROUTE_HUD) { saveState = true }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    }
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label
                                    )
                                },
                                label = { Text(dest.label, style = MaterialTheme.typography.labelSmall) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                ),
                                modifier = Modifier.testTag(dest.tag)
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
                    NavigationRail(
                        containerColor = CarbonSurface.copy(alpha = 0.96f),
                        modifier = Modifier.statusBarsPadding()
                    ) {
                        destinations.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = {
                                    if (currentRoute != dest.route) {
                                        navController.navigate(dest.route) {
                                            popUpTo(ROUTE_HUD) { saveState = true }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    }
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label
                                    )
                                },
                                label = { Text(dest.label, style = MaterialTheme.typography.labelSmall) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                ),
                                modifier = Modifier.testTag(dest.tag)
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    NavHost(
                        navController = navController,
                        startDestination = ROUTE_HUD
                    ) {
                        composable(ROUTE_HUD) {
                            HudScreen(
                                preferences = prefs,
                                status = assistantStatus,
                                rmsLevel = rmsLevel,
                                partialTranscript = partialTranscript,
                                aiStreamState = aiStreamState,
                                latestReply = latestReply,
                                telemetry = telemetry,
                                statusBanner = statusBanner,
                                lastModuleAction = lastModuleAction,
                                hasMicPermission = hasMicPermission,
                                isServiceRunning = isServiceRunning,
                                onReactorClick = { viewModel.activateDirectListening() },
                                onStopVoice = { viewModel.stopVoiceOrSpeech() },
                                onSubmitText = { viewModel.submitCommand(it) },
                                onSelectLanguage = { mode ->
                                    viewModel.updatePreferences { it.copy(languageMode = mode.name) }
                                },
                                onToggleWakeWord = { enabled ->
                                    viewModel.updatePreferences { it.copy(wakeWordEnabled = enabled) }
                                },
                                onQuickFlashlight = { enable -> viewModel.toggleFlashlightQuick(enable) },
                                onRequestMicPermission = {
                                    micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                },
                                onDismissBanner = { viewModel.dismissBanner() },
                                onReplayLatest = { latestReply?.let { viewModel.replayMessage(it) } }
                            )
                        }
                        composable(ROUTE_MEMORY) {
                            MemoryScreen(
                                messagesState = messagesState,
                                onSendMessage = { viewModel.submitCommand(it) },
                                onReplayMessage = { viewModel.replayMessage(it) },
                                onDeleteMessage = { viewModel.deleteMessage(it) },
                                onClearAll = { viewModel.clearHistory() }
                            )
                        }
                        composable(ROUTE_MODULES) {
                            ModulesScreen(
                                modules = viewModel.modules,
                                enabledModuleIds = prefs.enabledModules.toSet(),
                                updateStatus = updateStatus,
                                onToggleModule = { id, enabled -> viewModel.toggleModule(id, enabled) },
                                onRunSampleCommand = { sample ->
                                    viewModel.submitCommand(sample)
                                    navController.navigate(ROUTE_HUD) {
                                        popUpTo(ROUTE_HUD) { saveState = true }
                                        launchSingleTop = true
                                    }
                                },
                                onCheckUpdates = { viewModel.checkForUpdates() }
                            )
                        }
                        composable(ROUTE_SYSTEM) {
                            SystemScreen(
                                userEmail = userEmail,
                                userDisplayName = userDisplayName,
                                preferences = prefs,
                                telemetry = telemetry,
                                availableVoices = availableVoices,
                                hasMicPermission = hasMicPermission,
                                hasNotificationPermission = hasNotifPermission,
                                isServiceRunning = isServiceRunning,
                                onRequestMicPermission = {
                                    micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                },
                                onRequestNotificationPermission = {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                },
                                onUpdatePreferences = { transform -> viewModel.updatePreferences(transform) },
                                onToggleBackgroundService = { enable ->
                                    if (enable && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotifPermission) {
                                        notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                    viewModel.setBackgroundService(enable)
                                },
                                onToggleLockScreenMode = { enable ->
                                    onApplyLockScreenMode(enable)
                                    viewModel.updatePreferences { it.copy(lockScreenEnabled = enable) }
                                },
                                onTestVoice = {
                                    val msg = if (prefs.resolvedLanguageMode().name == "HINDI") {
                                        "नमस्ते ${prefs.preferredName}, जार्विस आपके आदेश के लिए तैयार है।"
                                    } else {
                                        "All systems online, ${prefs.preferredName}. JARVIS is at your command."
                                    }
                                    viewModel.voiceEngine.speak(msg, prefs.resolvedLanguageMode().bcp47)
                                },
                                onSignOut = {
                                    viewModel.stopVoiceOrSpeech()
                                    if (isServiceRunning) {
                                        JarvisForegroundService.stop(appContext)
                                    }
                                    signOut(credentialManager = credentialManager, scope = scope)
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}
