package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ai.configureAppCheck
import com.example.device.PhoneActionsBridge
import com.example.reminder.PhoneAlarmBridge
import com.example.reminder.ReminderScheduler
import com.example.ui.AetherViewModel
import com.example.ui.screens.AssistantScreen
import com.example.ui.screens.PersonalSettingsScreen
import com.example.ui.screens.RemindersScreen
import com.example.ui.screens.VoiceCommandsScreen
import com.example.ui.theme.AetherTheme
import com.example.voice.WakeListenService
import kotlinx.coroutines.launch

const val ROUTE_ASSISTANT = "assistant"
const val ROUTE_REMINDERS = "reminders"
const val ROUTE_COMMANDS = "voice_commands"
const val ROUTE_PERSONAL = "personal_settings"

private data class NavDestinationItem(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

private val ALPHA_NAV_ITEMS = listOf(
    NavDestinationItem(
        route = ROUTE_ASSISTANT,
        label = "Assistant",
        selectedIcon = Icons.Filled.AutoAwesome,
        unselectedIcon = Icons.Outlined.AutoAwesome,
        testTag = "nav_assistant"
    ),
    NavDestinationItem(
        route = ROUTE_REMINDERS,
        label = "Alarms",
        selectedIcon = Icons.Filled.NotificationsActive,
        unselectedIcon = Icons.Outlined.NotificationsActive,
        testTag = "nav_reminders"
    ),
    NavDestinationItem(
        route = ROUTE_COMMANDS,
        label = "Voice",
        selectedIcon = Icons.Filled.GraphicEq,
        unselectedIcon = Icons.Outlined.GraphicEq,
        testTag = "nav_commands"
    ),
    NavDestinationItem(
        route = ROUTE_PERSONAL,
        label = "Settings",
        selectedIcon = Icons.Filled.Person,
        unselectedIcon = Icons.Outlined.Person,
        testTag = "nav_personal"
    )
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Configure Firebase App Check with launch intent before UI or ViewModel creation.
        configureAppCheck(this, intent)
        ReminderScheduler.ensureNotificationChannels(this)
        applyLockScreenWakeIfRequested(intent)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        )

        setContent {
            val aetherViewModel: AetherViewModel = viewModel()
            val uiState by aetherViewModel.uiState.collectAsStateWithLifecycle()

            AetherTheme(
                useWallpaperDynamicColor = uiState.preferences.useWallpaperDynamicColor
            ) {
                AlphaAppRoot(viewModel = aetherViewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        applyLockScreenWakeIfRequested(intent)
    }

    private fun applyLockScreenWakeIfRequested(launchIntent: Intent?) {
        val wokenFromLockscreen =
            launchIntent?.getBooleanExtra(WakeListenService.EXTRA_WAKE_FROM_LOCKSCREEN, false) == true
        if (wokenFromLockscreen) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                setShowWhenLocked(true)
                setTurnScreenOn(true)
            }
        }
    }
}

@Composable
private fun AlphaAppRoot(viewModel: AetherViewModel) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    var hasMicPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var hasNotificationPermission by remember {
        mutableStateOf(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                    PackageManager.PERMISSION_GRANTED
            } else {
                true
            }
        )
    }
    var hasOverlayPermission by remember {
        mutableStateOf(Settings.canDrawOverlays(context))
    }
    var hasExactAlarmPermission by remember {
        mutableStateOf(PhoneAlarmBridge.hasExactAlarmPermission(context))
    }
    var isIgnoringBatteryOptimizations by remember {
        mutableStateOf(
            context.getSystemService(PowerManager::class.java)
                ?.isIgnoringBatteryOptimizations(context.packageName) == true
        )
    }
    var hasContactsPermission by remember {
        mutableStateOf(PhoneActionsBridge.hasReadContactsPermission(context))
    }
    var hasCallPhonePermission by remember {
        mutableStateOf(PhoneActionsBridge.hasCallPhonePermission(context))
    }
    var pendingEnableWakeWord by remember { mutableStateOf(false) }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasMicPermission = granted
        if (granted && pendingEnableWakeWord) {
            pendingEnableWakeWord = false
            viewModel.setWakeWordEnabled(true)
            scope.launch {
                snackbarHostState.showSnackbar("Alpha wake listening enabled.")
            }
        } else if (!granted) {
            pendingEnableWakeWord = false
            scope.launch {
                snackbarHostState.showSnackbar("Microphone permission is needed for Alpha voice.")
            }
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotificationPermission = granted
    }

    val contactsPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasContactsPermission = granted
        viewModel.refreshConnectivity()
        scope.launch {
            snackbarHostState.showSnackbar(
                if (granted) "Contacts access allowed for calling by name."
                else "Contacts permission denied. You can still call by speaking a phone number."
            )
        }
    }

    val callPhonePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCallPhonePermission = granted
        viewModel.refreshConnectivity()
        scope.launch {
            snackbarHostState.showSnackbar(
                if (granted) "Direct phone calling enabled."
                else "Direct call denied; Alpha will open the dialer instead."
            )
        }
    }

    val overlaySettingsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        hasOverlayPermission = Settings.canDrawOverlays(context)
        if (hasOverlayPermission) {
            viewModel.setFloatingOrbEnabled(true)
            scope.launch {
                snackbarHostState.showSnackbar("Floating Push-to-Talk button is now active!")
            }
        }
    }

    val exactAlarmSettingsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        hasExactAlarmPermission = PhoneAlarmBridge.hasExactAlarmPermission(context)
        viewModel.refreshConnectivity()
        if (hasExactAlarmPermission) {
            scope.launch {
                snackbarHostState.showSnackbar("Alarms & Reminders permission granted.")
            }
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasMicPermission = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
                hasNotificationPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.POST_NOTIFICATIONS
                    ) == PackageManager.PERMISSION_GRANTED
                } else {
                    true
                }
                hasOverlayPermission = Settings.canDrawOverlays(context)
                hasExactAlarmPermission = PhoneAlarmBridge.hasExactAlarmPermission(context)
                hasContactsPermission = PhoneActionsBridge.hasReadContactsPermission(context)
                hasCallPhonePermission = PhoneActionsBridge.hasCallPhonePermission(context)
                isIgnoringBatteryOptimizations = context.getSystemService(PowerManager::class.java)
                    ?.isIgnoringBatteryOptimizations(context.packageName) == true
                viewModel.refreshConnectivity()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    androidx.compose.runtime.LaunchedEffect(uiState.preferences.wakeWordEnabled, hasMicPermission) {
        if (uiState.preferences.wakeWordEnabled && hasMicPermission && !WakeListenService.isRunning) {
            runCatching { WakeListenService.start(context) }
        }
    }

    fun launchOverlayPermissionSettings() {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${context.packageName}")
        )
        overlaySettingsLauncher.launch(intent)
    }

    fun launchExactAlarmPermissionSettings() {
        val intent = PhoneAlarmBridge.buildExactAlarmPermissionIntent(context)
        if (intent != null) {
            exactAlarmSettingsLauncher.launch(intent)
        }
    }

    fun launchBatteryOptimizationSettings() {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
        }
    }

    fun handleToggleWakeWord(enabled: Boolean) {
        if (enabled && !hasMicPermission) {
            pendingEnableWakeWord = true
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        viewModel.setWakeWordEnabled(enabled)
        scope.launch {
            snackbarHostState.showSnackbar(
                if (enabled) "Alpha now listens for \"Alpha\" even when locked."
                else "Alpha background wake listening turned off."
            )
        }
    }

    fun handleToggleFloatingOrbQuick() {
        if (!hasOverlayPermission) {
            launchOverlayPermissionSettings()
            return
        }
        val next = !uiState.preferences.floatingOrbEnabled
        viewModel.setFloatingOrbEnabled(next)
        scope.launch {
            snackbarHostState.showSnackbar(
                if (next) "Floating Push-to-Talk button enabled across your phone."
                else "Floating Push-to-Talk button hidden."
            )
        }
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination
    val colors = MaterialTheme.colorScheme

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
    ) {
        val useRail = maxWidth >= 680.dp

        Scaffold(
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(
                        containerColor = colors.surfaceContainerLow,
                        tonalElevation = 2.dp
                    ) {
                        ALPHA_NAV_ITEMS.forEach { item ->
                            val selected = currentDestination?.hierarchy?.any { it.route == item.route } == true
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    navController.navigate(item.route) {
                                        popUpTo(navController.graph.findStartDestination().id) {
                                            saveState = true
                                        }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                        contentDescription = item.label
                                    )
                                },
                                label = { Text(item.label) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = colors.onPrimaryContainer,
                                    selectedTextColor = colors.primary,
                                    indicatorColor = colors.primaryContainer,
                                    unselectedIconColor = colors.onSurfaceVariant,
                                    unselectedTextColor = colors.onSurfaceVariant
                                ),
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
                    NavigationRail(
                        containerColor = colors.surfaceContainerLow
                    ) {
                        ALPHA_NAV_ITEMS.forEach { item ->
                            val selected = currentDestination?.hierarchy?.any { it.route == item.route } == true
                            NavigationRailItem(
                                selected = selected,
                                onClick = {
                                    navController.navigate(item.route) {
                                        popUpTo(navController.graph.findStartDestination().id) {
                                            saveState = true
                                        }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                        contentDescription = item.label
                                    )
                                },
                                label = { Text(item.label) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = colors.onPrimaryContainer,
                                    selectedTextColor = colors.primary,
                                    indicatorColor = colors.primaryContainer
                                ),
                                modifier = Modifier.testTag(item.testTag)
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    NavHost(
                        navController = navController,
                        startDestination = ROUTE_ASSISTANT
                    ) {
                        composable(ROUTE_ASSISTANT) {
                            AssistantScreen(
                                uiState = uiState,
                                hasMicPermission = hasMicPermission,
                                hasOverlayPermission = hasOverlayPermission,
                                onRequestMicPermission = {
                                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                },
                                onRequestExactAlarmPermission = {
                                    launchExactAlarmPermissionSettings()
                                },
                                onDismissExactAlarmPrompt = {
                                    viewModel.dismissExactAlarmPrompt()
                                },
                                onRequestContactsPermission = {
                                    contactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
                                },
                                onDismissContactsPrompt = {
                                    viewModel.dismissContactsPrompt()
                                },
                                onRequestCallPhonePermission = {
                                    callPhonePermissionLauncher.launch(Manifest.permission.CALL_PHONE)
                                },
                                onDismissCallPhonePrompt = {
                                    viewModel.dismissCallPhonePrompt()
                                },
                                onSendQuery = { viewModel.sendQuery(it) },
                                onAskOnlineOnce = { viewModel.sendQuery(it, forceCloud = true) },
                                onDismissError = { viewModel.dismissError() },
                                onStartPushToTalk = { viewModel.startVoicePushToTalk() },
                                onFinishPushToTalk = { viewModel.finishVoicePushToTalk() },
                                onCancelListening = { viewModel.cancelVoiceListening() },
                                onToggleCloudBoost = { viewModel.setCloudBoostEnabled(it) },
                                onToggleFloatingOrb = { handleToggleFloatingOrbQuick() },
                                onToggleWakeWord = { handleToggleWakeWord(it) },
                                onRunQuickCommand = { viewModel.runQuickCommand(it) },
                                onClearChat = { viewModel.clearChatHistory() }
                            )
                        }

                        composable(ROUTE_REMINDERS) {
                            RemindersScreen(
                                reminders = uiState.reminders,
                                hasNotificationPermission = hasNotificationPermission,
                                hasExactAlarmPermission = hasExactAlarmPermission,
                                onRequestNotificationPermission = {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                },
                                onRequestExactAlarmPermission = {
                                    launchExactAlarmPermissionSettings()
                                },
                                onOpenPhoneClockApp = {
                                    val opened = viewModel.openPhoneClockAlarms()
                                    if (!opened) {
                                        scope.launch {
                                            snackbarHostState.showSnackbar("No default Clock app found on this device.")
                                        }
                                    }
                                },
                                onAddReminder = { title, cat, mins, repeat, alsoClock ->
                                    viewModel.addReminder(title, cat, mins, repeat, alsoClock)
                                },
                                onToggleReminder = { viewModel.toggleReminderCompleted(it) },
                                onDeleteReminder = { viewModel.deleteReminder(it) },
                                onClearCompleted = { viewModel.clearCompletedReminders() }
                            )
                        }

                        composable(ROUTE_COMMANDS) {
                            VoiceCommandsScreen(
                                commands = uiState.voiceCommands,
                                onRunCommand = { cmd ->
                                    viewModel.runQuickCommand(cmd)
                                    navController.navigate(ROUTE_ASSISTANT) {
                                        popUpTo(navController.graph.findStartDestination().id) {
                                            saveState = true
                                        }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                onAddCustomCommand = { phrase, label, type, payload ->
                                    viewModel.addCustomVoiceCommand(phrase, label, type, payload)
                                },
                                onDeleteCustomCommand = { viewModel.deleteCustomVoiceCommand(it) }
                            )
                        }

                        composable(ROUTE_PERSONAL) {
                            PersonalSettingsScreen(
                                preferences = uiState.preferences,
                                hasOverlayPermission = hasOverlayPermission,
                                hasMicPermission = hasMicPermission,
                                hasExactAlarmPermission = hasExactAlarmPermission,
                                hasNotificationPermission = hasNotificationPermission,
                                hasContactsPermission = hasContactsPermission,
                                hasCallPhonePermission = hasCallPhonePermission,
                                isIgnoringBatteryOptimizations = isIgnoringBatteryOptimizations,
                                onRequestOverlayPermission = { launchOverlayPermissionSettings() },
                                onRequestMicPermission = {
                                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                },
                                onRequestExactAlarmPermission = {
                                    launchExactAlarmPermissionSettings()
                                },
                                onRequestNotificationPermission = {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                },
                                onRequestContactsPermission = {
                                    contactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
                                },
                                onRequestCallPhonePermission = {
                                    callPhonePermissionLauncher.launch(Manifest.permission.CALL_PHONE)
                                },
                                onRequestBatteryOptimizationSettings = {
                                    launchBatteryOptimizationSettings()
                                },
                                onToggleFloatingOrb = { enabled ->
                                    viewModel.setFloatingOrbEnabled(enabled)
                                },
                                onToggleWakeWord = { enabled ->
                                    handleToggleWakeWord(enabled)
                                },
                                onToggleCloudBoost = { viewModel.setCloudBoostEnabled(it) },
                                onToggleVoiceFeedback = { viewModel.setVoiceFeedbackEnabled(it) },
                                onToggleDynamicColor = { viewModel.setUseWallpaperDynamicColor(it) },
                                onUpdatePersonalName = { name ->
                                    viewModel.setPersonalName(name)
                                    scope.launch {
                                        snackbarHostState.showSnackbar("Personal profile saved locally.")
                                    }
                                },
                                onClearChat = {
                                    viewModel.clearChatHistory()
                                    scope.launch {
                                        snackbarHostState.showSnackbar("Local conversation cleared.")
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}
