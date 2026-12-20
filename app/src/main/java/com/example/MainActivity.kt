package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ai.OfflineCommandProcessor
import com.example.ai.UltronAiEngine
import com.example.background.UltronForegroundService
import com.example.communication.CommunicationManager
import com.example.core.CompatibilityManager
import com.example.core.UltronCommandManager
import com.example.core.configureAppCheck
import com.example.firebase.UltronRepository
import com.example.overlay.FloatingOrbService
import com.example.permissions.PermissionManager
import com.example.phonecontrol.PhoneControlManager
import com.example.ui.UltronViewModel
import com.example.ui.screens.AuthAndOnboardingScreen
import com.example.ui.screens.CommandsScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.MemoryScreen
import com.example.ui.screens.PermissionsScreen
import com.example.ui.screens.SettingsHubScreen
import com.example.ui.screens.SplashScreen
import com.example.ui.screens.VoiceAssistantScreen
import com.example.ui.screens.VoiceDiagnosticsScreen
import com.example.ui.screens.VoiceSelectionScreen
import com.example.ui.theme.UltronCrimson
import com.example.ui.theme.UltronObsidian
import com.example.ui.theme.UltronTextMuted
import com.example.ui.theme.UltronTextPrimary
import com.example.ui.theme.UltronTheme
import com.example.ui.theme.UltronVoid
import com.example.voice.UltronVoiceSystem
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

object UltronRoutes {
    const val DASHBOARD = "dashboard"
    const val VOICE = "voice"
    const val MEMORY = "memory"
    const val SETTINGS = "settings"
    const val HISTORY = "history"
    const val COMMANDS = "commands"
    const val PERMISSIONS = "permissions"
    const val VOICE_SELECTION = "voice_selection"
    const val VOICE_DIAGNOSTICS = "voice_diagnostics"
}

private data class NavDestinationItem(
    val route: String,
    val label: String,
    val icon: ImageVector,
)

class MainActivity : ComponentActivity() {

    private var pendingVoiceLaunch = mutableStateOf(false)
    private var pendingVoiceCenterLaunch = mutableStateOf(false)
    private var pendingDiagnosticsLaunch = mutableStateOf(false)
    private var pendingWakeCommand = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Mandatory Firebase App Check wiring BEFORE Compose UI / ViewModels
        configureAppCheck(this, intent)

        // Ensure global voice singleton is initialized with application context early
        UltronVoiceSystem.get(applicationContext)

        handleIncomingIntent(intent)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )

        setContent {
            UltronTheme {
                UltronAppRoot(
                    startVoiceFlag = pendingVoiceLaunch.value,
                    openVoiceCenterFlag = pendingVoiceCenterLaunch.value,
                    openDiagnosticsFlag = pendingDiagnosticsLaunch.value,
                    incomingWakeCommand = pendingWakeCommand.value,
                    onConsumeTrigger = {
                        pendingVoiceLaunch.value = false
                        pendingVoiceCenterLaunch.value = false
                        pendingDiagnosticsLaunch.value = false
                        pendingWakeCommand.value = null
                    },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.getBooleanExtra(FloatingOrbService.EXTRA_OPEN_VOICE_CENTER, false)) {
            pendingVoiceCenterLaunch.value = true
        }
        if (intent.getBooleanExtra(FloatingOrbService.EXTRA_OPEN_DIAGNOSTICS, false)) {
            pendingDiagnosticsLaunch.value = true
        }
        if (intent.getBooleanExtra(FloatingOrbService.EXTRA_START_LISTENING, false) ||
            intent.getBooleanExtra(UltronForegroundService.EXTRA_WAKE_TRIGGERED, false)
        ) {
            pendingVoiceLaunch.value = true
            pendingWakeCommand.value = intent.getStringExtra(UltronForegroundService.EXTRA_WAKE_COMMAND)
                ?.takeIf { it.isNotBlank() }
        }
    }
}

@Composable
private fun UltronAppRoot(
    startVoiceFlag: Boolean,
    openVoiceCenterFlag: Boolean,
    openDiagnosticsFlag: Boolean,
    incomingWakeCommand: String?,
    onConsumeTrigger: () -> Unit,
) {
    var showSplash by remember { mutableStateOf(true) }
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    when {
        showSplash -> SplashScreen(onFinished = { showSplash = false })
        currentUser == null -> AuthAndOnboardingScreen(
            onAuthSuccess = { currentUser = Firebase.auth.currentUser }
        )
        else -> {
            val uid = currentUser!!.uid
            key(uid) {
                UltronAuthenticatedShell(
                    userId = uid,
                    startVoiceFlag = startVoiceFlag,
                    openVoiceCenterFlag = openVoiceCenterFlag,
                    openDiagnosticsFlag = openDiagnosticsFlag,
                    incomingWakeCommand = incomingWakeCommand,
                    onConsumeTrigger = onConsumeTrigger,
                )
            }
        }
    }
}

@Composable
private fun UltronAuthenticatedShell(
    userId: String,
    startVoiceFlag: Boolean,
    openVoiceCenterFlag: Boolean,
    openDiagnosticsFlag: Boolean,
    incomingWakeCommand: String?,
    onConsumeTrigger: () -> Unit,
) {
    val context = LocalContext.current.applicationContext
    val dbId = remember(context) { context.getString(R.string.firestore_database_id) }

    val viewModel: UltronViewModel = viewModel(
        key = userId,
        factory = viewModelFactory {
            initializer {
                val phoneControl = PhoneControlManager(context)
                val communication = CommunicationManager(context)
                val voiceSystem = UltronVoiceSystem.get(context)
                UltronViewModel(
                    appContext = context,
                    userId = userId,
                    repository = UltronRepository(FirebaseFirestore.getInstance(dbId)),
                    voiceSystem = voiceSystem,
                    aiEngine = UltronAiEngine(),
                    offlineProcessor = OfflineCommandProcessor(),
                    phoneControl = phoneControl,
                    communication = communication,
                    commandManager = UltronCommandManager(phoneControl, communication),
                    permissionManager = PermissionManager(context),
                    compatibilityManager = CompatibilityManager(context),
                )
            }
        },
    )

    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route ?: UltronRoutes.DASHBOARD
    val snackbarHostState = remember { SnackbarHostState() }
    val banner by viewModel.banner.collectAsState()

    LaunchedEffect(banner) {
        banner?.let {
            snackbarHostState.showSnackbar(it.messageSi)
            viewModel.clearBanner()
        }
    }

    LaunchedEffect(startVoiceFlag, openVoiceCenterFlag, openDiagnosticsFlag, incomingWakeCommand) {
        when {
            openDiagnosticsFlag -> {
                navController.navigate(UltronRoutes.VOICE_DIAGNOSTICS) { launchSingleTop = true }
                onConsumeTrigger()
            }
            openVoiceCenterFlag -> {
                navController.navigate(UltronRoutes.VOICE_SELECTION) { launchSingleTop = true }
                onConsumeTrigger()
            }
            startVoiceFlag -> {
                navController.navigate(UltronRoutes.VOICE) { launchSingleTop = true }
                if (!incomingWakeCommand.isNullOrBlank()) {
                    viewModel.submitCommand(incomingWakeCommand, autoSpeak = true)
                } else {
                    // Stage B: begin command recognition after wake-word greeting
                    viewModel.startVoiceListening()
                }
                onConsumeTrigger()
            }
        }
    }

    LaunchedEffect(Unit) {
        viewModel.openVoiceCenterEvent.collect {
            navController.navigate(UltronRoutes.VOICE_SELECTION) { launchSingleTop = true }
        }
    }

    val topDestinations = remember {
        listOf(
            NavDestinationItem(UltronRoutes.DASHBOARD, "මුල් පිටුව", Icons.Filled.Dashboard),
            NavDestinationItem(UltronRoutes.VOICE, "ULTRON", Icons.Filled.Mic),
            NavDestinationItem(UltronRoutes.MEMORY, "මතකය", Icons.Filled.Psychology),
            NavDestinationItem(UltronRoutes.SETTINGS, "සැකසුම්", Icons.Filled.Settings),
        )
    }

    val showChrome = currentRoute in topDestinations.map { it.route }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(UltronVoid),
    ) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            containerColor = UltronVoid,
            snackbarHost = {
                SnackbarHost(hostState = snackbarHostState) { data ->
                    Snackbar(
                        snackbarData = data,
                        containerColor = UltronObsidian,
                        contentColor = UltronTextPrimary,
                    )
                }
            },
            bottomBar = {
                if (showChrome && !useRail) {
                    NavigationBar(containerColor = UltronObsidian) {
                        topDestinations.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    navController.navigate(dest.route) {
                                        popUpTo(UltronRoutes.DASHBOARD) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = { Icon(dest.icon, contentDescription = dest.label) },
                                label = { Text(dest.label) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = UltronCrimson,
                                    selectedTextColor = UltronCrimson,
                                    indicatorColor = UltronCrimson.copy(alpha = 0.16f),
                                    unselectedIconColor = UltronTextMuted,
                                    unselectedTextColor = UltronTextMuted,
                                ),
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (showChrome && useRail) {
                    NavigationRail(containerColor = UltronObsidian) {
                        topDestinations.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = {
                                    navController.navigate(dest.route) {
                                        popUpTo(UltronRoutes.DASHBOARD) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = { Icon(dest.icon, contentDescription = dest.label) },
                                label = { Text(dest.label) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = UltronCrimson,
                                    selectedTextColor = UltronCrimson,
                                    indicatorColor = UltronCrimson.copy(alpha = 0.16f),
                                    unselectedIconColor = UltronTextMuted,
                                    unselectedTextColor = UltronTextMuted,
                                ),
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    NavHost(
                        navController = navController,
                        startDestination = UltronRoutes.DASHBOARD,
                    ) {
                        composable(UltronRoutes.DASHBOARD) {
                            DashboardScreen(
                                viewModel = viewModel,
                                onOpenVoice = { navController.navigate(UltronRoutes.VOICE) },
                                onOpenPermissions = { navController.navigate(UltronRoutes.PERMISSIONS) },
                                onOpenHistory = { navController.navigate(UltronRoutes.HISTORY) },
                            )
                        }
                        composable(UltronRoutes.VOICE) {
                            VoiceAssistantScreen(
                                viewModel = viewModel,
                                onOpenVoiceCenter = { navController.navigate(UltronRoutes.VOICE_SELECTION) },
                            )
                        }
                        composable(UltronRoutes.MEMORY) {
                            MemoryScreen(viewModel = viewModel)
                        }
                        composable(UltronRoutes.SETTINGS) {
                            SettingsHubScreen(
                                viewModel = viewModel,
                                onOpenHistory = { navController.navigate(UltronRoutes.HISTORY) },
                                onOpenMemory = { navController.navigate(UltronRoutes.MEMORY) },
                                onOpenCommands = { navController.navigate(UltronRoutes.COMMANDS) },
                                onOpenPermissions = { navController.navigate(UltronRoutes.PERMISSIONS) },
                                onOpenVoiceCenter = { navController.navigate(UltronRoutes.VOICE_SELECTION) },
                                onOpenVoiceDiagnostics = { navController.navigate(UltronRoutes.VOICE_DIAGNOSTICS) },
                            )
                        }
                        composable(UltronRoutes.HISTORY) {
                            HistoryScreen(
                                viewModel = viewModel,
                                onBack = { navController.popBackStack() },
                            )
                        }
                        composable(UltronRoutes.COMMANDS) {
                            CommandsScreen(
                                viewModel = viewModel,
                                onBack = { navController.popBackStack() },
                            )
                        }
                        composable(UltronRoutes.PERMISSIONS) {
                            PermissionsScreen(
                                viewModel = viewModel,
                                onBack = { navController.popBackStack() },
                            )
                        }
                        composable(UltronRoutes.VOICE_SELECTION) {
                            VoiceSelectionScreen(
                                viewModel = viewModel,
                                onBack = { navController.popBackStack() },
                                onOpenDiagnostics = { navController.navigate(UltronRoutes.VOICE_DIAGNOSTICS) },
                            )
                        }
                        composable(UltronRoutes.VOICE_DIAGNOSTICS) {
                            VoiceDiagnosticsScreen(
                                viewModel = viewModel,
                                onBack = { navController.popBackStack() },
                            )
                        }
                    }
                }
            }
        }
    }
}
