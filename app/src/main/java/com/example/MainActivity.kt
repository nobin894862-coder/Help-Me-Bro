package com.example

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.outlined.Analytics
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.core.ai.configureAppCheck
import com.example.core.service.AgentForegroundService
import com.example.ui.MainViewModel
import com.example.ui.components.FullScreenChatDialog
import com.example.ui.components.OnboardingWizardDialog
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.LogsReportScreen
import com.example.ui.screens.SettingsSafetyScreen
import com.example.ui.theme.HelpMeBroTheme

private data class AppTab(
    val titleRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

private val appTabs = listOf(
    AppTab(R.string.tab_dashboard, Icons.Filled.Dashboard, Icons.Outlined.Dashboard, "tab_dashboard"),
    AppTab(R.string.tab_logs, Icons.Filled.Analytics, Icons.Outlined.Analytics, "tab_logs"),
    AppTab(R.string.tab_settings, Icons.Filled.Security, Icons.Outlined.Security, "tab_settings")
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Mandatory Firebase App Check wiring with launch intent BEFORE UI or ViewModels.
        configureAppCheck(this, intent)
        AgentForegroundService.ensureNotificationChannels(this)

        enableEdgeToEdge()
        setContent {
            HelpMeBroTheme {
                HelpMeBroApp()
            }
        }
    }
}

@Composable
fun HelpMeBroApp(vm: MainViewModel = viewModel()) {
    val orchState by vm.orchestratorState.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val logs by vm.logs.collectAsStateWithLifecycle()
    val summary by vm.performanceSummary.collectAsStateWithLifecycle()
    val chatMessages by vm.chatMessages.collectAsStateWithLifecycle()
    val chatSendState by vm.chatSendState.collectAsStateWithLifecycle()
    val reportAiState by vm.reportAiState.collectAsStateWithLifecycle()
    val voiceUiState by vm.voiceUiState.collectAsStateWithLifecycle()
    val showOnboarding by vm.showOnboarding.collectAsStateWithLifecycle()
    val dailyReminderEnabled by vm.dailyReminderEnabled.collectAsStateWithLifecycle()
    val isAccessibilityConnected by vm.isAccessibilityConnected.collectAsStateWithLifecycle()
    val toastMessage by vm.toastMessage.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var showFullScreenChat by rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }

    BackHandler(enabled = showFullScreenChat || selectedTab != 0) {
        if (showFullScreenChat) showFullScreenChat = false
        else selectedTab = 0
    }

    val notificationPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        vm.showMessage(
            if (granted) "নোটিফিকেশন অনুমতি চালু হয়েছে।"
            else "নোটিফিকেশন অনুমতি বন্ধ আছে — ঘণ্টায় অ্যালার্ট পেতে চালু করুন।"
        )
    }

    LaunchedEffect(toastMessage) {
        toastMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            vm.consumeToast()
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 840.dp

        val screenContent: @Composable (Modifier) -> Unit = { contentModifier ->
            when (selectedTab) {
                0 -> DashboardScreen(
                    orchState = orchState,
                    settings = settings,
                    chatMessages = chatMessages,
                    chatSendState = chatSendState,
                    voiceUiState = voiceUiState,
                    isAccessibilityConnected = isAccessibilityConnected,
                    onStartAgent = vm::startAgent,
                    onKillSwitch = vm::emergencyKillSwitch,
                    onResumeFromBreak = vm::resumeFromBreak,
                    onOpenQuotexDemo = vm::openQuotexDemo,
                    onOpenApexPulse = vm::openApexPulse,
                    onVerifyLiveScreen = vm::verifyLiveScreen,
                    onCycleNextPair = vm::cycleNextPair,
                    onToggleAutoScan = vm::toggleAutoScanLoop,
                    onSetScanInterval = vm::setScanIntervalSec,
                    onScanLiveApexPulse = vm::scanLiveApexPulseScreen,
                    onSettleOpenTrade = vm::settleOpenDemoTrade,
                    onAnswerQuestion = vm::answerPendingQuestion,
                    onSimulateDemoVerified = vm::simulateDemoVerified,
                    onSimulateRealMode = vm::simulateRealModeDetected,
                    onSimulateAmbiguous = vm::simulateAmbiguousScreen,
                    onSimulateRecovery = vm::simulateRecoveryAttempt,
                    onSimulateNoSignalSkip = vm::simulateNoSignalSkip,
                    onSimulateConflictingSignal = vm::simulateConflictingSignal,
                    onSimulateSignalEntry = vm::simulateSignalEntry,
                    onTestHeartbeat = vm::triggerTestHeartbeat,
                    onSendChat = { text, uri -> vm.sendChatMessage(text, uri) },
                    onClearChat = vm::clearChat,
                    onOpenFullScreenChat = { showFullScreenChat = true },
                    onStartVoice = vm::startVoiceListening,
                    onStopVoice = vm::stopVoiceListening,
                    onStopSpeaking = vm::stopVoiceSpeaking,
                    onShowMessage = vm::showMessage,
                    modifier = contentModifier
                )
                1 -> LogsReportScreen(
                    logs = logs,
                    summary = summary,
                    payoutPercent = settings.payoutPercent,
                    reportAiState = reportAiState,
                    onGenerateAiSummary = vm::generateAiDailyReport,
                    onBuildCsv = vm::buildCsvExport,
                    onBuildJson = vm::buildJsonExport,
                    onClearLogs = vm::clearLogs,
                    onShowMessage = vm::showMessage,
                    modifier = contentModifier
                )
                else -> SettingsSafetyScreen(
                    settings = settings,
                    voiceUiState = voiceUiState,
                    dailyReminderEnabled = dailyReminderEnabled,
                    subAgents = orchState.registeredSubAgents,
                    isAccessibilityConnected = isAccessibilityConnected,
                    isAccessibilityEnabledInSystem = vm.isAccessibilityEnabledInSystem(),
                    onSaveSettings = vm::saveSettings,
                    onStartBreakNow = vm::startScheduledBreak,
                    onSetVoiceLanguage = vm::setVoiceLanguageTag,
                    onSetSpeakReplies = vm::setSpeakRepliesEnabled,
                    onSetDailyReminder = vm::setDailyReportReminder,
                    onOpenOnboarding = vm::openOnboarding,
                    onRequestNotificationPermission = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            vm.showMessage("এই অ্যান্ড্রয়েড ভার্সনে আলাদা নোটিফিকেশন অনুমতি লাগে না।")
                        }
                    },
                    modifier = contentModifier
                )
            }
        }

        if (useRail) {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                snackbarHost = { SnackbarHost(snackbarHostState) },
                contentWindowInsets = WindowInsets.safeDrawing
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        appTabs.forEachIndexed { index, tab ->
                            val selected = selectedTab == index
                            NavigationRailItem(
                                selected = selected,
                                onClick = { selectedTab = index },
                                icon = {
                                    Icon(
                                        if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = stringResource(tab.titleRes)
                                    )
                                },
                                label = { Text(stringResource(tab.titleRes)) },
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                    Box(modifier = Modifier.weight(1f)) {
                        screenContent(Modifier.fillMaxSize())
                    }
                }
            }
        } else {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                snackbarHost = { SnackbarHost(snackbarHostState) },
                contentWindowInsets = WindowInsets.safeDrawing,
                bottomBar = {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.windowInsetsPadding(WindowInsets(0, 0, 0, 0))
                    ) {
                        appTabs.forEachIndexed { index, tab ->
                            val selected = selectedTab == index
                            NavigationBarItem(
                                selected = selected,
                                onClick = { selectedTab = index },
                                icon = {
                                    Icon(
                                        if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = stringResource(tab.titleRes)
                                    )
                                },
                                label = { Text(stringResource(tab.titleRes), maxLines = 1) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer
                                ),
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }
            ) { innerPadding ->
                screenContent(Modifier.padding(innerPadding))
            }
        }
    }

    if (showOnboarding) {
        OnboardingWizardDialog(
            initialSettings = settings,
            isAccessibilityReady = isAccessibilityConnected || vm.isAccessibilityEnabledInSystem(),
            onRequestNotificationPermission = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            },
            onComplete = vm::completeOnboarding,
            onDismiss = vm::dismissOnboarding
        )
    }

    if (showFullScreenChat) {
        FullScreenChatDialog(
            messages = chatMessages,
            chatSendState = chatSendState,
            voiceUiState = voiceUiState,
            onDismiss = { showFullScreenChat = false },
            onSendChat = { text, uri -> vm.sendChatMessage(text, uri) },
            onClearChat = vm::clearChat,
            onStartVoice = vm::startVoiceListening,
            onStopVoice = vm::stopVoiceListening,
            onStopSpeaking = vm::stopVoiceSpeaking,
            onShowMessage = vm::showMessage
        )
    }
}
