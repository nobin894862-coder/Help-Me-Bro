package com.example

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.outlined.Analytics
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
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
import com.example.ui.AssistantViewModel
import com.example.ui.MainViewModel
import com.example.ui.components.FullScreenChatDialog
import com.example.ui.components.OnboardingWizardDialog
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.LogsReportScreen
import androidx.compose.foundation.BorderStroke
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import com.example.core.agent.IntelligentRetryExecutor
import com.example.core.safety.AppSecurityManager
import com.example.core.safety.BlockedAutomatedAction
import com.example.core.safety.EncryptedRuleCache
import com.example.core.safety.HumanConsentGate
import com.example.core.safety.IntegrityStatus
import com.example.core.safety.SystemIntegrityMonitor
import com.example.core.safety.ZeroTrustActionPolicy
import com.example.ui.FacebookPostConfirmationGate
import com.example.ui.ToolsViewModel
import com.example.ui.components.ActionPreviewDialogHost
import com.example.ui.components.ContactDisambiguationDialogHost
import com.example.ui.components.HumanConsentDialogHost
import com.example.ui.components.SetupHealthChecklistCard
import com.example.ui.screens.AppLockScreen
import com.example.ui.screens.MessageGuardScreen
import com.example.ui.screens.SecurityVaultScreen
import com.example.ui.screens.SettingsSafetyScreen
import com.example.ui.screens.WriterDayScreen
import com.example.ui.screens.CallScreeningScreen
import com.example.ui.screens.ExpenseTrackerScreen
import com.example.ui.screens.VoiceMemoScreen
import com.example.ui.screens.SocialEngagementScreen
import com.example.ui.screens.NumberIntelligenceScreen
import com.example.ui.screens.DualStreamCameraScreen
import com.example.ui.screens.Step1WakeWordScreen
import com.example.core.overlay.AgentStatus
import com.example.core.overlay.OverlayAgentHub
import com.example.core.service.HelpMeBroOverlayService
import com.example.core.service.WakeWordForegroundService
import kotlinx.coroutines.flow.MutableStateFlow
import com.example.ui.theme.HelpMeBroTheme
import com.example.ui.theme.LocalAppStrings

private data class AppTab(
    val labelSelector: (com.example.ui.theme.AppStrings) -> String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

private val appTabs = listOf(
    AppTab({ it.tabTrade }, Icons.Filled.Dashboard, Icons.Outlined.Dashboard, "tab_trade"),
    AppTab({ it.tabWakeOverlay }, Icons.Filled.Mic, Icons.Outlined.Mic, "tab_wake"),
    AppTab({ it.tabGuard }, Icons.Filled.Shield, Icons.Outlined.Shield, "tab_guard"),
    AppTab({ it.tabWriter }, Icons.Filled.EditNote, Icons.Outlined.EditNote, "tab_writer"),
    AppTab({ it.tabMore }, Icons.Filled.Analytics, Icons.Outlined.Analytics, "tab_more")
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Mandatory Security, Vaults, Retry Diagnostics & Integrity Monitor wiring BEFORE UI.
        AppSecurityManager.init(this)
        com.example.core.safety.ApiKeySecureVault.init(this)
        EncryptedRuleCache.init(this)
        com.example.core.preferences.UserExperiencePrefs.init(this)
        com.example.core.agent.RoutineMacroManager.init(this)
        com.example.core.agent.ActionConfidenceTracker.init(this)
        com.example.core.agent.ScreenMemoryVault.init(this)
        com.example.core.service.ScheduledBriefingScheduler.syncSchedules(this)
        IntelligentRetryExecutor.init(this)
        com.example.core.overlay.CollaborativeInspectionCoordinator.init(this)
        SystemIntegrityMonitor.startMonitoring(this)
        configureAppCheck(this, intent)
        AgentForegroundService.ensureNotificationChannels(this)
        WakeWordForegroundService.ensureNotificationChannel(this)
        HelpMeBroOverlayService.ensureNotificationChannel(this)
        updateFlagSecure(AppSecurityManager.securityConfig.value.flagSecureAntiSnoop)
        if (intent?.getBooleanExtra(EXTRA_OPEN_DUAL_CAMERA, false) == true) {
            intent.removeExtra(EXTRA_OPEN_DUAL_CAMERA)
            pendingOpenDualCamera.value = true
        }

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT
            ),
            navigationBarStyle = SystemBarStyle.light(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT
            )
        )
        setContent {
            val activeTheme by com.example.core.preferences.UserExperiencePrefs.themeMode.collectAsStateWithLifecycle()
            LaunchedEffect(activeTheme) {
                val style = if (activeTheme == com.example.core.preferences.AppThemeMode.DARK) {
                    SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(
                        android.graphics.Color.TRANSPARENT,
                        android.graphics.Color.TRANSPARENT
                    )
                }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }
            HelpMeBroTheme {
                HelpMeBroApp()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(EXTRA_OPEN_DUAL_CAMERA, false)) {
            intent.removeExtra(EXTRA_OPEN_DUAL_CAMERA)
            pendingOpenDualCamera.value = true
        }
    }

    override fun onStop() {
        super.onStop()
        AppSecurityManager.onAppBackgrounded()
    }

    fun updateFlagSecure(enable: Boolean) {
        if (enable) {
            window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    companion object {
        const val EXTRA_OPEN_DUAL_CAMERA = "com.example.EXTRA_OPEN_DUAL_CAMERA"
        internal val pendingOpenDualCamera = MutableStateFlow(false)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HelpMeBroApp(
    vm: MainViewModel = viewModel(),
    assistantVm: AssistantViewModel = viewModel(),
    toolsVm: ToolsViewModel = viewModel()
) {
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
    val hasConfiguredApiKey by vm.hasConfiguredApiKey.collectAsStateWithLifecycle()
    val maskedApiKeyPreview by vm.maskedApiKeyPreview.collectAsStateWithLifecycle()

    val assistantConfig by assistantVm.config.collectAsStateWithLifecycle()
    val guardedMessages by assistantVm.guardedMessages.collectAsStateWithLifecycle()
    val trustedContacts by assistantVm.trustedContacts.collectAsStateWithLifecycle()
    val dailyTasks by assistantVm.dailyTasks.collectAsStateWithLifecycle()
    val listenerConnected by assistantVm.listenerConnected.collectAsStateWithLifecycle()
    val testResults by assistantVm.testResults.collectAsStateWithLifecycle()
    val customTestResult by assistantVm.customTestResult.collectAsStateWithLifecycle()
    val postDraftState by assistantVm.postDraftState.collectAsStateWithLifecycle()
    val selectedDraft by assistantVm.selectedDraft.collectAsStateWithLifecycle()
    val pickedImageUri by assistantVm.pickedImageUri.collectAsStateWithLifecycle()
    val assistantFeedback by assistantVm.feedbackMessage.collectAsStateWithLifecycle()

    val isAppLocked by AppSecurityManager.isAppLocked.collectAsStateWithLifecycle()
    val ownerProfile by AppSecurityManager.ownerProfile.collectAsStateWithLifecycle()
    val securityConfig by AppSecurityManager.securityConfig.collectAsStateWithLifecycle()
    val lockoutUntilMs by AppSecurityManager.lockoutUntilMs.collectAsStateWithLifecycle()
    val failedAttempts by AppSecurityManager.failedAttempts.collectAsStateWithLifecycle()

    val context = androidx.compose.ui.platform.LocalContext.current
    val strings = LocalAppStrings.current

    LaunchedEffect(securityConfig.flagSecureAntiSnoop) {
        (context as? MainActivity)?.updateFlagSecure(securityConfig.flagSecureAntiSnoop)
    }

    val snackbarHostState = remember { SnackbarHostState() }
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var moreSubTab by rememberSaveable { mutableIntStateOf(0) } // 0 = Logs, 1 = Settings, 2 = Vault
    var showFullScreenChat by rememberSaveable { mutableStateOf(false) }
    var currentSubScreen by rememberSaveable { mutableStateOf("MAIN") }
    var eveningSummaryText by remember { mutableStateOf("") }

    // Keep combined evening summary in sync whenever key stats change
    LaunchedEffect(summary, guardedMessages.size, dailyTasks.size, dailyTasks.count { it.isCompleted }) {
        eveningSummaryText = assistantVm.buildCombinedEveningSummary(summary)
    }

    LaunchedEffect(orchState, guardedMessages.size, listenerConnected, postDraftState) {
        com.example.core.service.FloatingCockpitController.currentPair.value = orchState.currentPair
        com.example.core.service.FloatingCockpitController.isDemoVerified.value = orchState.isDemoVerified
        com.example.core.service.FloatingCockpitController.agentRunStatus.value = orchState.runState.labelBn

        OverlayAgentHub.updateSubAgent(
            id = "trading_op",
            status = when (orchState.runState) {
                com.example.core.agent.AgentRunState.RUNNING -> AgentStatus.LISTENING
                com.example.core.agent.AgentRunState.KILLED,
                com.example.core.agent.AgentRunState.HALTED_SAFETY -> AgentStatus.CRITICAL
                else -> AgentStatus.IDLE
            },
            activeTask = "${orchState.currentPair} • ${orchState.runState.labelBn}"
        )
        OverlayAgentHub.updateSubAgent(
            id = "message_guard",
            status = if (listenerConnected) AgentStatus.LISTENING else AgentStatus.IDLE,
            activeTask = if (listenerConnected) "${guardedMessages.size} guarded msgs" else "Listener ready"
        )
        OverlayAgentHub.updateSubAgent(
            id = "content_writer",
            status = if (postDraftState is com.example.ui.PostDraftUiState.Loading) AgentStatus.PROCESSING else AgentStatus.IDLE,
            activeTask = if (dailyTasks.isNotEmpty()) "${dailyTasks.count { it.isCompleted }}/${dailyTasks.size} tasks" else "Drafts ready"
        )
    }

    val globalKillSwitch: () -> Unit = {
        vm.emergencyKillSwitch()
        assistantVm.killPhoneAssistant()
        WakeWordForegroundService.stop(context)
        OverlayAgentHub.stopAllOperations(context)
    }

    val openDualCameraSignal by MainActivity.pendingOpenDualCamera.collectAsStateWithLifecycle()
    LaunchedEffect(openDualCameraSignal) {
        if (openDualCameraSignal) {
            currentSubScreen = "DUAL_CAMERA"
            MainActivity.pendingOpenDualCamera.value = false
        }
    }

    LaunchedEffect(Unit) {
        com.example.core.service.FloatingCockpitController.onQuickKillSwitch = globalKillSwitch
        com.example.core.service.FloatingCockpitController.onQuickCyclePair = { vm.cycleNextPair() }
        OverlayAgentHub.onOpenDualCameraScreen = {
            MainActivity.pendingOpenDualCamera.value = true
            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(MainActivity.EXTRA_OPEN_DUAL_CAMERA, true)
            }
            context.startActivity(openIntent)
        }
    }

    BackHandler(enabled = showFullScreenChat || currentSubScreen != "MAIN" || selectedTab != 0) {
        if (showFullScreenChat) showFullScreenChat = false
        else if (currentSubScreen != "MAIN") currentSubScreen = "MAIN"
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

    LaunchedEffect(assistantFeedback) {
        assistantFeedback?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            assistantVm.consumeFeedback()
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        if (currentSubScreen == "CALL_SCREENING") {
            CallScreeningScreen(toolsVm = toolsVm) { currentSubScreen = "MAIN" }
            return@BoxWithConstraints
        }
        if (currentSubScreen == "EXPENSE") {
            ExpenseTrackerScreen(toolsVm = toolsVm) { currentSubScreen = "MAIN" }
            return@BoxWithConstraints
        }
        if (currentSubScreen == "VOICE_MEMO") {
            VoiceMemoScreen(toolsVm = toolsVm) { currentSubScreen = "MAIN" }
            return@BoxWithConstraints
        }
        if (currentSubScreen == "SOCIAL") {
            SocialEngagementScreen(toolsVm = toolsVm) { currentSubScreen = "MAIN" }
            return@BoxWithConstraints
        }
        if (currentSubScreen == "NUMBER_INTELLIGENCE") {
            NumberIntelligenceScreen(toolsVm = toolsVm) { currentSubScreen = "MAIN" }
            return@BoxWithConstraints
        }
        if (currentSubScreen == "DUAL_CAMERA") {
            DualStreamCameraScreen(
                onNavigateBack = { currentSubScreen = "MAIN" },
                onEmergencyStop = globalKillSwitch
            )
            return@BoxWithConstraints
        }

        val useRail = maxWidth >= 840.dp
        val integrityReport by SystemIntegrityMonitor.report.collectAsStateWithLifecycle()
        var integrityBannerDismissed by remember { mutableStateOf(false) }
        LaunchedEffect(integrityReport) {
            integrityBannerDismissed = !SystemIntegrityMonitor.shouldShowBanner(integrityReport)
        }

        val screenContent: @Composable (Modifier) -> Unit = { contentModifier ->
            Column(modifier = contentModifier.fillMaxSize()) {
                if (integrityReport.status == IntegrityStatus.DEGRADED &&
                    integrityReport.issues.isNotEmpty() &&
                    !integrityBannerDismissed
                ) {
                    val primaryIssue = integrityReport.issues.first()
                    val isEn = strings.language == com.example.core.ai.AgentLanguage.ENGLISH
                    Surface(
                        color = if (primaryIssue.isCritical) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.tertiaryContainer,
                        shape = MaterialTheme.shapes.medium,
                        border = BorderStroke(
                            1.dp,
                            if (primaryIssue.isCritical) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.tertiary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                            .testTag("system_integrity_alert_banner")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Warning,
                                contentDescription = null,
                                tint = if (primaryIssue.isCritical) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.tertiary
                            )
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(horizontal = 10.dp)
                            ) {
                                Text(
                                    text = if (isEn) primaryIssue.titleEn else primaryIssue.titleBn,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = if (isEn) primaryIssue.detailEn else primaryIssue.detailBn,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            TextButton(
                                onClick = {
                                    SystemIntegrityMonitor.evaluateHealthNow(context)
                                    if (primaryIssue.code == "AI_NOT_CONFIGURED") {
                                        selectedTab = 4
                                        moreSubTab = 1
                                    } else if (primaryIssue.code == "ACCESSIBILITY_DISCONNECTED" || primaryIssue.code == "OVERLAY_PERMISSION_LOST") {
                                        selectedTab = 1
                                    }
                                },
                                modifier = Modifier.testTag("integrity_banner_fix_btn")
                            ) {
                                Text(if (isEn) "Check" else "সমাধান")
                            }
                            IconButton(
                                onClick = {
                                    SystemIntegrityMonitor.dismissCurrentBanner()
                                    integrityBannerDismissed = true
                                },
                                modifier = Modifier.testTag("integrity_banner_dismiss_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = if (isEn) "Dismiss" else "বন্ধ করুন"
                                )
                            }
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    when (selectedTab) {
                0 -> DashboardScreen(
                    orchState = orchState,
                    settings = settings,
                    chatMessages = chatMessages,
                    chatSendState = chatSendState,
                    voiceUiState = voiceUiState,
                    isAccessibilityConnected = isAccessibilityConnected,
                    onStartAgent = vm::startAgent,
                    onKillSwitch = globalKillSwitch,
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
                    setupChecklist = {
                        SetupHealthChecklistCard(
                            isAccessibilityReady = isAccessibilityConnected || vm.isAccessibilityEnabledInSystem(),
                            isNotificationListenerReady = listenerConnected || assistantVm.isListenerEnabledInSystem(),
                            isAiReady = vm.isFirebaseAiReady() || hasConfiguredApiKey,
                            onOpenOverlayTab = { selectedTab = 1 },
                            onOpenSettingsTab = {
                                selectedTab = 4
                                moreSubTab = 1
                            },
                            onOpenGuardTab = { selectedTab = 2 }
                        )
                    },
                    modifier = contentModifier
                )
                1 -> Step1WakeWordScreen(
                    onGlobalEmergencyStop = globalKillSwitch,
                    onShowMessage = vm::showMessage,
                    onOpenDualCamera = { currentSubScreen = "DUAL_CAMERA" },
                    modifier = contentModifier
                )
                2 -> MessageGuardScreen(
                    config = assistantConfig,
                    listenerConnected = listenerConnected,
                    listenerEnabledInSystem = assistantVm.isListenerEnabledInSystem(),
                    guardedMessages = guardedMessages,
                    trustedContacts = trustedContacts,
                    testResults = testResults,
                    customTestResult = customTestResult,
                    onGlobalKillSwitch = globalKillSwitch,
                    onResumeAssistant = assistantVm::resumePhoneAssistant,
                    onSetReadOnlyMode = assistantVm::setReadOnlyMode,
                    onToggleAppEnabled = assistantVm::toggleAppEnabled,
                    onToggleGreenAutoReplyApp = assistantVm::toggleGreenAutoReplyApp,
                    onUpdateSleepSettings = assistantVm::updateSleepSettings,
                    onAddTrustedContact = { assistantVm.addTrustedContact(it) },
                    onRemoveTrustedContact = assistantVm::removeTrustedContact,
                    onApproveReply = { msg, reply ->
                        if (ZeroTrustActionPolicy.isAutomatedActionBlocked(BlockedAutomatedAction.AUTOMATED_MESSAGING)) {
                            HumanConsentGate.requestConsent(
                                actionId = "approve_reply_${msg.id}",
                                titleBn = "উত্তর পাঠানোর অনুমোদন দিন",
                                titleEn = "Authorize Reply Send",
                                messageBn = "${msg.sender}-কে আপনার তৈরি উত্তরটি পাঠাতে অনুমোদন প্রয়োজন। এজেন্ট স্বয়ংক্রিয়ভাবে কোনো মেসেজ পাঠায় না।",
                                messageEn = "Explicit authorization required before sending your reply to ${msg.sender}.",
                                isDestructive = false
                            ) {
                                assistantVm.approveAndSendReply(msg, reply)
                            }
                        }
                    },
                    onDismissMessage = assistantVm::dismissGuardedMessage,
                    onClearMessages = {
                        HumanConsentGate.requestConsent(
                            actionId = "clear_guarded_messages",
                            titleBn = "মেসেজ গার্ড লগ মুছুন",
                            titleEn = "Clear Message Guard Logs",
                            messageBn = "সংরক্ষিত সব মেসেজ গার্ড লগ স্থায়ীভাবে মুছে ফেলা হবে। এগোতে অনুমোদন দিন।",
                            messageEn = "This will permanently delete all Message Guard logs. Authorize to continue.",
                            isDestructive = true
                        ) {
                            assistantVm.clearGuardedMessages()
                        }
                    },
                    onSimulateIncoming = assistantVm::simulateIncomingMessage,
                    onRunTestNotebook = assistantVm::runTestNotebook,
                    onRunCustomTest = assistantVm::runCustomTest,
                    modifier = contentModifier
                )
                3 -> WriterDayScreen(
                    config = assistantConfig,
                    pickedImageUri = pickedImageUri,
                    postDraftState = postDraftState,
                    selectedDraft = selectedDraft,
                    dailyTasks = dailyTasks,
                    eveningSummaryBn = eveningSummaryText,
                    onPickImage = assistantVm::setPickedImageUri,
                    onGenerateDrafts = { topic, platform -> assistantVm.generatePostDrafts(topic, platform) },
                    onSelectDraft = assistantVm::selectPostDraft,
                    onConfirmAndShare = { phrase, title, caption, hashtags, platform ->
                        if (!FacebookPostConfirmationGate.isConfirmed(phrase)) {
                            assistantVm.confirmAndLaunchPostShare(phrase, title, caption, hashtags, platform)
                        } else {
                            // Zero-Trust: never auto-post; require explicit Biometric/PIN/Confirm gate before opening share sheet.
                            ZeroTrustActionPolicy.isAutomatedActionBlocked(BlockedAutomatedAction.AUTOMATED_POSTING)
                            HumanConsentGate.requestConsent(
                                actionId = "share_post_draft_${platform}",
                                titleBn = "$platform শেয়ার শিট খোলার অনুমোদন",
                                titleEn = "Authorize $platform Share Sheet",
                                messageBn = "পোস্টটি সরাসরি শেয়ার শিটে পাঠাতে অনুমোদন দিন (স্বয়ংক্রিয় পোস্ট ব্লকড)।",
                                messageEn = "Authorize opening the native share sheet for $platform. Automated posting is strictly disabled.",
                                isDestructive = false
                            ) {
                                assistantVm.confirmAndLaunchPostShare(phrase, title, caption, hashtags, platform)
                            }
                            true
                        }
                    },
                    onCancelAndClearDraft = assistantVm::cancelAndClearPostDraft,
                    onUpdateStylePreferences = assistantVm::updateStylePreferences,
                    onAddTask = assistantVm::addDailyTask,
                    onToggleTask = assistantVm::toggleDailyTask,
                    onDeleteTask = assistantVm::deleteDailyTask,
                    onRefreshSummary = {
                        eveningSummaryText = assistantVm.buildCombinedEveningSummary(summary)
                    },
                    modifier = contentModifier
                )
                else -> Column(modifier = contentModifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.Center
                    ) {
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            SegmentedButton(
                                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 3),
                                onClick = { moreSubTab = 0 },
                                selected = moreSubTab == 0,
                                modifier = Modifier.testTag("more_subtab_logs")
                            ) {
                                Text(strings.subTabLogs)
                            }
                            SegmentedButton(
                                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 3),
                                onClick = { moreSubTab = 1 },
                                selected = moreSubTab == 1,
                                modifier = Modifier.testTag("more_subtab_settings")
                            ) {
                                Text(strings.subTabSettings)
                            }
                            SegmentedButton(
                                shape = SegmentedButtonDefaults.itemShape(index = 2, count = 3),
                                onClick = { moreSubTab = 2 },
                                selected = moreSubTab == 2,
                                modifier = Modifier.testTag("more_subtab_vault")
                            ) {
                                Text(strings.subTabVault)
                            }
                        }
                    }

                    if (moreSubTab == 0) {
                        LogsReportScreen(
                            logs = logs,
                            summary = summary,
                            payoutPercent = settings.payoutPercent,
                            reportAiState = reportAiState,
                            onGenerateAiSummary = vm::generateAiDailyReport,
                            onBuildCsv = vm::buildCsvExport,
                            onBuildJson = vm::buildJsonExport,
                            onClearLogs = {
                                HumanConsentGate.requestConsent(
                                    actionId = "clear_trade_logs",
                                    titleBn = "সব অ্যাক্টিভিটি লগ মুছবেন?",
                                    titleEn = "Clear All Activity Logs?",
                                    messageBn = "সব ট্রেড ও অ্যাক্টিভিটি লগ স্থায়ীভাবে মুছে ফেলা হবে। নিশ্চিত করতে অনুমোদন দিন।",
                                    messageEn = "All recorded trade and activity logs will be permanently cleared. Authorize to proceed.",
                                    isDestructive = true
                                ) {
                                    vm.clearLogs()
                                }
                            },
                            onShowMessage = vm::showMessage,
                            modifier = Modifier.weight(1f)
                        )
                    } else if (moreSubTab == 1) {
                        SettingsSafetyScreen(
                            settings = settings,
                            voiceUiState = voiceUiState,
                            dailyReminderEnabled = dailyReminderEnabled,
                            subAgents = orchState.registeredSubAgents,
                            isAccessibilityConnected = isAccessibilityConnected,
                            isAccessibilityEnabledInSystem = vm.isAccessibilityEnabledInSystem(),
                            isNotificationListenerReady = listenerConnected || assistantVm.isListenerEnabledInSystem(),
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
                            onOpenCallScreening = { currentSubScreen = "CALL_SCREENING" },
                            onOpenExpenseTracker = { currentSubScreen = "EXPENSE" },
                            onOpenVoiceMemo = { currentSubScreen = "VOICE_MEMO" },
                            onOpenSocialEngagement = { currentSubScreen = "SOCIAL" },
                            onOpenNumberIntelligence = { currentSubScreen = "NUMBER_INTELLIGENCE" },
                            isFirebaseReady = vm.isFirebaseAiReady(),
                            hasConfiguredApiKey = hasConfiguredApiKey,
                            maskedApiKeyPreview = maskedApiKeyPreview,
                            onSaveGeminiApiKey = vm::saveGeminiApiKey,
                            onClearGeminiApiKey = vm::clearGeminiApiKey,
                            onShowMessage = vm::showMessage,
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        SecurityVaultScreen(
                            ownerProfile = ownerProfile,
                            securityConfig = securityConfig,
                            isPinSet = AppSecurityManager.isPinSet(context),
                            onSetPin = { AppSecurityManager.setMasterPin(context, it) },
                            onRemovePin = { AppSecurityManager.removeMasterPin(context) },
                            onToggleFlagSecure = { AppSecurityManager.toggleFlagSecure(context, it) },
                            onToggleBiometric = { AppSecurityManager.toggleBiometric(context, it) },
                            onToggleAutoLock = { AppSecurityManager.toggleAutoLockOnExit(context, it) },
                            onLinkOwner = { email, name, phone, prov, photo ->
                                AppSecurityManager.linkOwnerAccount(context, email, name, phone, prov, photo)
                            },
                            onUnlinkOwner = { AppSecurityManager.unlinkOwnerAccount(context) },
                            onUpdateOwnerPhoto = { AppSecurityManager.setOwnerPhotoUri(context, it) },
                            onUpdateCustomCockpitPhoto = { AppSecurityManager.setCustomCockpitThemePhotoUri(context, it) },
                            onResetCustomCockpitPhoto = { AppSecurityManager.resetCustomCockpitThemePhoto(context) },
                            onInstantLock = { AppSecurityManager.lockApp() },
                            onShowMessage = vm::showMessage,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
                }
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
                            val tabLabel = tab.labelSelector(strings)
                            NavigationRailItem(
                                selected = selected,
                                onClick = { selectedTab = index },
                                icon = {
                                    Icon(
                                        if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tabLabel
                                    )
                                },
                                label = { Text(tabLabel) },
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
                            val tabLabel = tab.labelSelector(strings)
                            NavigationBarItem(
                                selected = selected,
                                onClick = { selectedTab = index },
                                icon = {
                                    Icon(
                                        if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tabLabel
                                    )
                                },
                                label = { Text(tabLabel, maxLines = 1) },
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

    ActionPreviewDialogHost()
    ContactDisambiguationDialogHost()
    HumanConsentDialogHost()

    if (isAppLocked) {
        AppLockScreen(
            ownerProfile = ownerProfile,
            securityConfig = securityConfig,
            lockoutUntilMs = lockoutUntilMs,
            failedAttempts = failedAttempts,
            onPinSuccess = {
                // PIN verified, AppSecurityManager handled unlock
            }
        )
    }
}
