package com.example.ui.components

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Article
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tab
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.agent.AgentExecutionMode
import com.example.agent.AgentPlanStep
import com.example.agent.AgentResearchLogic
import com.example.agent.AgentSafetyGuard
import com.example.agent.AgentTaskCheckpoint
import com.example.agent.BgAgentTabProgress
import com.example.agent.ResearchSource
import com.example.ui.theme.SafeGreen
import com.example.ui.theme.ShieldRed
import com.example.ui.theme.WarningAmber

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.speech.tts.TextToSpeech
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import com.example.agent.AgentAuditEntry
import com.example.agent.AgentRecipe
import com.example.agent.AgentWorkflowTools
import com.example.mcp.McpBridgeLogic
import com.example.mcp.McpConnectionStatus
import org.mozilla.geckoview.GeckoSession
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class AgentChatMessage(
    val id: String = java.util.UUID.randomUUID().toString(),
    val role: String, // user | agent | system | safety
    val text: String,
    val badge: String = "",
    val csvData: String = "",
    val csvTitle: String = ""
)

data class PendingAgentApproval(
    val action: String,
    val targetLabel: String,
    val category: AgentSafetyGuard.RiskCategory,
    val reason: String
)

private enum class AgentSheetDetent { MINIMIZED, COMPACT, EXPANDED, FULLSCREEN }

/**
 * Professional collapsible Pip Pip Agent floating sheet.
 * Supports 4 smooth detents:
 *  - MINIMIZED: floating dock bar keeping ~85% of the live webpage visible, with input + voice + send always reachable.
 *  - COMPACT: balanced split showing webpage above and chat/controls below (default).
 *  - EXPANDED: tall reader view for multi-source research comparisons & citations.
 *  - FULLSCREEN: full-screen workspace ideal for Muse Live chat and long agent threads.
 */
@Composable
fun AgentPanelOverlay(
    messages: List<AgentChatMessage>,
    isRunning: Boolean,
    currentStep: Int,
    captchaHandover: Boolean,
    handoverReason: String = "",
    handoverReadyToResume: Boolean = false,
    pendingApproval: PendingAgentApproval?,
    planSteps: List<AgentPlanStep> = emptyList(),
    resumableCheckpoint: AgentTaskCheckpoint? = null,
    selectedMode: AgentExecutionMode = AgentExecutionMode.AUTO,
    bgAgentTabs: List<BgAgentTabProgress> = emptyList(),
    researchSources: List<ResearchSource> = emptyList(),
    recipes: List<AgentRecipe> = AgentWorkflowTools.DEFAULT_RECIPES,
    auditLog: List<AgentAuditEntry> = emptyList(),
    onSelectMode: (AgentExecutionMode) -> Unit = {},
    onOpenSourceUrl: (String) -> Unit = {},
    onRunGoal: (String) -> Unit,
    onStop: () -> Unit,
    onResumeAfterCaptcha: () -> Unit,
    onResumeSavedTask: () -> Unit = {},
    onDismissSavedTask: () -> Unit = {},
    onApprovePending: () -> Unit,
    onDenyPending: () -> Unit,
    onQuickSnapshot: () -> Unit,
    onQuickReadPage: () -> Unit = {},
    onQuickExtractTable: () -> Unit = {},
    onQuickScroll: (String) -> Unit,
    onSaveRecipe: (title: String, prompt: String, mode: AgentExecutionMode) -> Unit = { _, _, _ -> },
    onDeleteRecipe: (String) -> Unit = {},
    onClearAuditLog: () -> Unit = {},
    onOpenKeys: () -> Unit = {},
    onOpenAutofill: () -> Unit = {},
    mcpStatus: McpConnectionStatus = McpConnectionStatus.OFFLINE,
    mcpEndpointConfigured: Boolean = false,
    activePageUrl: String = "",
    activePageTitle: String = "",
    museWebSession: GeckoSession? = null,
    museWebUrl: String = McpBridgeLogic.DEFAULT_MUSE_WEB_URL,
    onEnsureMuseSession: () -> Unit = {},
    onSleepMuseSession: () -> Unit = {},
    onUpdateMuseUrl: (String) -> Unit = {},
    onMusePanelOpened: () -> Unit = {},
    onSendPromptToMuse: (String) -> Unit = {},
    onOpenMcpBridge: () -> Unit = {},
    startInMuseLive: Boolean = false,
    onMuseModeChanged: (Boolean) -> Unit = {},
    onFullscreenChanged: (Boolean) -> Unit = {},
    onEnterSystemPip: (() -> Unit)? = null,
    renderRecoveryKey: Int = 0,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    var inputText by remember { mutableStateOf("") }
    var voiceLocale by remember { mutableStateOf("bn-BD") }
    var voiceNotice by remember { mutableStateOf<String?>(null) }
    var detent by remember { mutableStateOf(AgentSheetDetent.COMPACT) }
    var inputFocused by remember { mutableStateOf(false) }
    var dragAccumulator by remember { mutableFloatStateOf(0f) }
    var showAuditDialog by remember { mutableStateOf(false) }
    var showAddRecipeDialog by remember { mutableStateOf(false) }
    var showMuseDialog by remember { mutableStateOf(false) }
    var showMuseLivePane by remember { mutableStateOf(startInMuseLive) }
    var speakingMessageId by remember { mutableStateOf<String?>(null) }
    var ttsReady by remember { mutableStateOf(false) }

    LaunchedEffect(detent) {
        onFullscreenChanged(detent == AgentSheetDetent.FULLSCREEN)
    }

    LaunchedEffect(showMuseLivePane) {
        onMuseModeChanged(showMuseLivePane)
    }

    DisposableEffect(Unit) {
        onDispose {
            onFullscreenChanged(false)
        }
    }

    BackHandler(enabled = detent == AgentSheetDetent.FULLSCREEN) {
        detent = AgentSheetDetent.COMPACT
    }

    val context = LocalContext.current
    var ttsInstance by remember { mutableStateOf<TextToSpeech?>(null) }
    DisposableEffect(context) {
        val engine = TextToSpeech(context) { status ->
            ttsReady = status == TextToSpeech.SUCCESS
        }
        ttsInstance = engine
        onDispose {
            runCatching {
                engine.stop()
                engine.shutdown()
            }
            ttsInstance = null
        }
    }

    fun toggleSpeak(msg: AgentChatMessage) {
        val engine = ttsInstance ?: return
        if (speakingMessageId == msg.id) {
            runCatching { engine.stop() }
            speakingMessageId = null
            return
        }
        if (!ttsReady) return
        val locale = if (AgentWorkflowTools.looksBengali(msg.text)) {
            Locale.forLanguageTag("bn-BD")
        } else {
            Locale.US
        }
        runCatching {
            val langRes = engine.setLanguage(locale)
            if (langRes == TextToSpeech.LANG_MISSING_DATA || langRes == TextToSpeech.LANG_NOT_SUPPORTED) {
                engine.setLanguage(Locale.US)
            }
            engine.speak(msg.text.take(1500), TextToSpeech.QUEUE_FLUSH, null, msg.id)
            speakingMessageId = msg.id
        }
    }

    val voicePrompt = stringResource(R.string.agent_voice_prompt)
    val voiceUnavailable = stringResource(R.string.agent_voice_unavailable)
    val listState = rememberLazyListState()

    val voiceLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
                .orEmpty()
            val normalized = AgentSafetyGuard.normalizeVoiceGoal(spoken)
            if (normalized.isNotBlank()) {
                inputText = normalized
                voiceNotice = null
            }
        }
    }

    // Minimize on human handover so the user can see the webpage clearly, and resurface for approval cards
    LaunchedEffect(captchaHandover, pendingApproval) {
        when {
            pendingApproval != null && detent == AgentSheetDetent.MINIMIZED -> detent = AgentSheetDetent.COMPACT
            captchaHandover -> detent = AgentSheetDetent.MINIMIZED
        }
    }

    LaunchedEffect(messages.size, detent) {
        if (messages.isNotEmpty() && detent != AgentSheetDetent.MINIMIZED) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    val pulseTransition = rememberInfiniteTransition(label = "agent_pulse")
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(750), RepeatMode.Reverse),
        label = "pulse_alpha"
    )

    val isFullscreen = detent == AgentSheetDetent.FULLSCREEN
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .then(if (isFullscreen) Modifier.fillMaxSize() else Modifier)
            .padding(horizontal = if (detent == AgentSheetDetent.MINIMIZED) 10.dp else 0.dp)
            .padding(
                bottom = when (detent) {
                    AgentSheetDetent.MINIMIZED -> 8.dp
                    AgentSheetDetent.FULLSCREEN -> 0.dp
                    else -> 4.dp
                }
            ),
        contentAlignment = Alignment.BottomCenter
    ) {
        val compactTargetHeight = (maxHeight * 0.44f).coerceIn(270.dp, 340.dp)
        val expandedTargetHeight = (maxHeight * 0.76f).coerceIn(380.dp, 580.dp)
        val bodyHeight by animateDpAsState(
            targetValue = when (detent) {
                AgentSheetDetent.MINIMIZED -> 0.dp
                AgentSheetDetent.COMPACT -> compactTargetHeight
                AgentSheetDetent.EXPANDED -> expandedTargetHeight
                AgentSheetDetent.FULLSCREEN -> maxHeight
            },
            animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
            label = "agent_body_height"
        )

        val borderBrush = Brush.horizontalGradient(
            colors = listOf(
                MaterialTheme.colorScheme.primary.copy(alpha = if (isRunning) 0.75f else 0.40f),
                MaterialTheme.colorScheme.secondary.copy(alpha = if (isRunning) 0.65f else 0.25f),
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.70f)
            )
        )
        val shape = when (detent) {
            AgentSheetDetent.MINIMIZED -> RoundedCornerShape(24.dp)
            AgentSheetDetent.FULLSCREEN -> RoundedCornerShape(0.dp)
            else -> RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
        }

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (isFullscreen) Modifier.fillMaxSize()
                    else Modifier.widthIn(max = 620.dp)
                )
                .testTag("agent_panel_sheet"),
            shape = shape,
            color = MaterialTheme.colorScheme.surface.copy(alpha = if (isFullscreen) 1f else 0.97f),
            tonalElevation = if (isFullscreen) 0.dp else 10.dp,
            shadowElevation = if (isFullscreen) 0.dp else 16.dp,
            border = if (isFullscreen) null else BorderStroke(1.dp, borderBrush)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (isFullscreen) Modifier.fillMaxSize() else Modifier)
            ) {
                // Sleek drag handle + tap-to-cycle detent
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f),
                                    MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.40f)
                                )
                            )
                        )
                        .pointerInput(detent) {
                            detectVerticalDragGestures(
                                onDragStart = { dragAccumulator = 0f },
                                onVerticalDrag = { _, dragAmount -> dragAccumulator += dragAmount },
                                onDragEnd = {
                                    if (dragAccumulator > 36f) {
                                        detent = when (detent) {
                                            AgentSheetDetent.FULLSCREEN -> AgentSheetDetent.COMPACT
                                            AgentSheetDetent.EXPANDED -> AgentSheetDetent.COMPACT
                                            AgentSheetDetent.COMPACT -> AgentSheetDetent.MINIMIZED
                                            AgentSheetDetent.MINIMIZED -> AgentSheetDetent.MINIMIZED
                                        }
                                    } else if (dragAccumulator < -36f) {
                                        detent = when (detent) {
                                            AgentSheetDetent.MINIMIZED -> AgentSheetDetent.COMPACT
                                            AgentSheetDetent.COMPACT -> AgentSheetDetent.EXPANDED
                                            AgentSheetDetent.EXPANDED -> AgentSheetDetent.FULLSCREEN
                                            AgentSheetDetent.FULLSCREEN -> AgentSheetDetent.FULLSCREEN
                                        }
                                    }
                                    dragAccumulator = 0f
                                }
                            )
                        }
                        .clickable {
                            detent = when (detent) {
                                AgentSheetDetent.MINIMIZED -> AgentSheetDetent.COMPACT
                                AgentSheetDetent.COMPACT -> AgentSheetDetent.FULLSCREEN
                                AgentSheetDetent.EXPANDED -> AgentSheetDetent.FULLSCREEN
                                AgentSheetDetent.FULLSCREEN -> AgentSheetDetent.COMPACT
                            }
                        }
                        .padding(top = 8.dp, bottom = 4.dp)
                        .testTag("agent_drag_handle"),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .width(38.dp)
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.42f))
                    )
                }

                // Refined Header Bar
                val statusSubtitle = when {
                    isRunning && bgAgentTabs.isNotEmpty() -> {
                        val done = bgAgentTabs.count { it.status == BgAgentTabProgress.Status.DONE }
                        "Multi-Tab $done/${bgAgentTabs.size} • Running"
                    }
                    isRunning -> "Step $currentStep/${AgentSafetyGuard.MAX_AGENT_STEPS} • Running"
                    detent == AgentSheetDetent.MINIMIZED && messages.isNotEmpty() -> {
                        messages.last().text.replace('\n', ' ').take(46)
                    }
                    else -> "Ready • ${selectedMode.label}"
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 4.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Glowing emblem badge
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.linearGradient(
                                    listOf(
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.24f),
                                        MaterialTheme.colorScheme.secondary.copy(alpha = 0.24f)
                                    )
                                )
                            )
                            .border(
                                1.dp,
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.45f),
                                CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = null,
                            tint = if (isRunning) SafeGreen else MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .size(16.dp)
                                .alpha(if (isRunning) pulseAlpha else 1f)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clickable {
                                detent = if (detent == AgentSheetDetent.MINIMIZED) {
                                    AgentSheetDetent.COMPACT
                                } else {
                                    AgentSheetDetent.MINIMIZED
                                }
                            }
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = stringResource(R.string.agent_title),
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (isRunning) {
                                Spacer(modifier = Modifier.width(6.dp))
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(SafeGreen.copy(alpha = pulseAlpha))
                                )
                            }
                        }
                        Text(
                            text = statusSubtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isRunning) SafeGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    // Show prominent compact Stop button ONLY when running/paused on gate
                    if (isRunning || captchaHandover || pendingApproval != null) {
                        Surface(
                            onClick = onStop,
                            shape = RoundedCornerShape(16.dp),
                            color = ShieldRed.copy(alpha = 0.92f),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .padding(horizontal = 2.dp)
                                .testTag("agent_stop_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Stop,
                                    contentDescription = stringResource(R.string.cd_stop_agent),
                                    tint = Color.White,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = stringResource(R.string.agent_stop),
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = Color.White
                                )
                            }
                        }
                    } else if (detent != AgentSheetDetent.MINIMIZED) {
                        IconButton(
                            onClick = onOpenKeys,
                            modifier = Modifier.testTag("agent_keys_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Key,
                                contentDescription = "Configure AI provider keys",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }

                    // Shrink straight to Floating PiP Mini Pill while active or in handover
                    if (isRunning || captchaHandover) {
                        IconButton(
                            onClick = onClose,
                            modifier = Modifier.testTag("agent_pip_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.PictureInPictureAlt,
                                contentDescription = "Float as mini pill",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }

                    // Fullscreen toggle right beside the API Key icon (Compact <-> Fullscreen)
                    IconButton(
                        onClick = {
                            detent = if (detent == AgentSheetDetent.FULLSCREEN) {
                                AgentSheetDetent.COMPACT
                            } else {
                                AgentSheetDetent.FULLSCREEN
                            }
                        },
                        modifier = Modifier.testTag("agent_fullscreen_button")
                    ) {
                        Icon(
                            imageVector = if (detent == AgentSheetDetent.FULLSCREEN) {
                                Icons.Default.FullscreenExit
                            } else {
                                Icons.Default.Fullscreen
                            },
                            contentDescription = if (detent == AgentSheetDetent.FULLSCREEN) {
                                "Exit fullscreen"
                            } else {
                                "Expand to fullscreen"
                            },
                            tint = if (detent == AgentSheetDetent.FULLSCREEN) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(21.dp)
                        )
                    }

                    // Minimize / Restore toggle
                    IconButton(
                        onClick = {
                            detent = when (detent) {
                                AgentSheetDetent.MINIMIZED -> AgentSheetDetent.COMPACT
                                AgentSheetDetent.COMPACT -> AgentSheetDetent.MINIMIZED
                                AgentSheetDetent.EXPANDED -> AgentSheetDetent.MINIMIZED
                                AgentSheetDetent.FULLSCREEN -> AgentSheetDetent.MINIMIZED
                            }
                        },
                        modifier = Modifier.testTag("agent_minimize_button")
                    ) {
                        Icon(
                            imageVector = if (detent == AgentSheetDetent.MINIMIZED) {
                                Icons.Default.KeyboardArrowUp
                            } else {
                                Icons.Default.KeyboardArrowDown
                            },
                            contentDescription = if (detent == AgentSheetDetent.MINIMIZED) {
                                "Restore agent panel"
                            } else {
                                "Minimize agent panel"
                            },
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.testTag("agent_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close panel",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }

                if (isRunning) {
                    LinearProgressIndicator(
                        progress = {
                            (currentStep.toFloat() / AgentSafetyGuard.MAX_AGENT_STEPS).coerceIn(0.08f, 1f)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.dp),
                        color = SafeGreen,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
                    )
                }

                // Expandable body (completely collapsed in MINIMIZED so the webpage stays ~85% visible!)
                AnimatedVisibility(
                    visible = detent != AgentSheetDetent.MINIMIZED,
                    enter = expandVertically(spring(stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
                    exit = shrinkVertically(spring(stiffness = Spring.StiffnessMedium)) + fadeOut(),
                    modifier = if (isFullscreen) Modifier.weight(1f).fillMaxWidth() else Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(if (isFullscreen) Modifier.fillMaxSize() else Modifier.height(bodyHeight))
                    ) {
                        // Sleek Agent vs Muse Live switcher right under header
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 3.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                onClick = { showMuseLivePane = false },
                                shape = RoundedCornerShape(12.dp),
                                color = if (!showMuseLivePane) {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerLow
                                },
                                border = BorderStroke(
                                    0.8.dp,
                                    if (!showMuseLivePane) MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)
                                    else MaterialTheme.colorScheme.outlineVariant
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("agent_tab_builtin")
                            ) {
                                Box(
                                    modifier = Modifier.padding(vertical = 6.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "Pip Pip Agent",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = if (!showMuseLivePane) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1
                                    )
                                }
                            }
                            Surface(
                                onClick = {
                                    showMuseLivePane = true
                                    onMusePanelOpened()
                                    if (detent == AgentSheetDetent.MINIMIZED) {
                                        detent = AgentSheetDetent.COMPACT
                                    }
                                },
                                shape = RoundedCornerShape(12.dp),
                                color = if (showMuseLivePane) {
                                    SafeGreen.copy(alpha = 0.18f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerLow
                                },
                                border = BorderStroke(
                                    0.8.dp,
                                    if (showMuseLivePane) SafeGreen.copy(alpha = 0.8f)
                                    else MaterialTheme.colorScheme.outlineVariant
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("agent_tab_muse_live")
                            ) {
                                Row(
                                    modifier = Modifier.padding(vertical = 6.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(7.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (mcpStatus == McpConnectionStatus.ONLINE) SafeGreen
                                                else MaterialTheme.colorScheme.primary
                                            )
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Muse Live",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = if (showMuseLivePane) SafeGreen
                                        else MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1
                                    )
                                }
                            }
                        }

                        if (showMuseLivePane) {
                            MuseWebPanelHost(
                                session = museWebSession,
                                museWebUrl = museWebUrl,
                                mcpStatus = mcpStatus,
                                onEnsureSession = onEnsureMuseSession,
                                onSleepSession = onSleepMuseSession,
                                onUpdateMuseUrl = onUpdateMuseUrl,
                                onOpenMcpBridge = onOpenMcpBridge,
                                onOpenDispatchDialog = { showMuseDialog = true },
                                onEnterSystemPip = onEnterSystemPip,
                                renderRecoveryKey = renderRecoveryKey,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                            )
                        } else {
                        // Segmented mode selector (sleek & compact)
                        AgentModeSegmentedBar(
                            selectedMode = selectedMode,
                            enabled = !isRunning,
                            onSelectMode = onSelectMode
                        )

                        // Quick tools strip
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 12.dp, vertical = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                onClick = {
                                    showMuseLivePane = true
                                    onMusePanelOpened()
                                },
                                shape = RoundedCornerShape(14.dp),
                                color = if (mcpStatus == McpConnectionStatus.ONLINE) {
                                    SafeGreen.copy(alpha = 0.16f)
                                } else {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
                                },
                                border = BorderStroke(
                                    0.8.dp,
                                    if (mcpStatus == McpConnectionStatus.ONLINE) {
                                        SafeGreen.copy(alpha = 0.7f)
                                    } else {
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                                    }
                                ),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("agent_muse_mcp_chip")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(7.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (mcpStatus == McpConnectionStatus.ONLINE) SafeGreen
                                                else MaterialTheme.colorScheme.primary
                                            )
                                    )
                                    Text(
                                        text = "Muse",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = if (mcpStatus == McpConnectionStatus.ONLINE) {
                                            SafeGreen
                                        } else {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        },
                                        maxLines = 1
                                    )
                                }
                            }
                            CompactToolPill(
                                label = "DOM",
                                icon = Icons.Default.DocumentScanner,
                                onClick = onQuickSnapshot,
                                testTag = "agent_snapshot_chip"
                            )
                            CompactToolPill(
                                label = "Read",
                                icon = Icons.AutoMirrored.Filled.Article,
                                onClick = onQuickReadPage,
                                testTag = "agent_read_page_chip"
                            )
                            CompactToolPill(
                                label = "Table",
                                icon = Icons.Default.TableChart,
                                onClick = onQuickExtractTable,
                                testTag = "agent_extract_table_chip"
                            )
                            CompactToolPill(
                                label = "Recipe",
                                icon = Icons.Default.BookmarkAdd,
                                onClick = { showAddRecipeDialog = true },
                                testTag = "agent_add_recipe_chip"
                            )
                            CompactToolPill(
                                label = "Up",
                                icon = Icons.Default.ArrowUpward,
                                onClick = { onQuickScroll("up") }
                            )
                            CompactToolPill(
                                label = "Down",
                                icon = Icons.Default.ArrowDownward,
                                onClick = { onQuickScroll("down") }
                            )
                            CompactToolPill(
                                label = if (voiceLocale == "bn-BD") {
                                    stringResource(R.string.agent_voice_lang_bn)
                                } else {
                                    stringResource(R.string.agent_voice_lang_en)
                                },
                                icon = Icons.Default.Translate,
                                onClick = {
                                    voiceLocale = if (voiceLocale == "bn-BD") "en-US" else "bn-BD"
                                    voiceNotice = null
                                },
                                testTag = "agent_voice_lang_chip"
                            )
                            CompactToolPill(
                                label = "Profile",
                                icon = Icons.Default.Badge,
                                onClick = onOpenAutofill,
                                testTag = "agent_autofill_chip"
                            )
                            CompactToolPill(
                                label = "Logs",
                                icon = Icons.Default.History,
                                onClick = { showAuditDialog = true },
                                testTag = "agent_audit_chip"
                            )
                            CompactToolPill(
                                label = when (detent) {
                                    AgentSheetDetent.FULLSCREEN -> "Compact"
                                    AgentSheetDetent.EXPANDED -> "Full"
                                    else -> "Tall"
                                },
                                icon = if (detent == AgentSheetDetent.FULLSCREEN) {
                                    Icons.Default.FullscreenExit
                                } else if (detent == AgentSheetDetent.EXPANDED) {
                                    Icons.Default.Fullscreen
                                } else {
                                    Icons.Default.KeyboardArrowUp
                                },
                                onClick = {
                                    detent = when (detent) {
                                        AgentSheetDetent.COMPACT -> AgentSheetDetent.EXPANDED
                                        AgentSheetDetent.EXPANDED -> AgentSheetDetent.FULLSCREEN
                                        AgentSheetDetent.FULLSCREEN -> AgentSheetDetent.COMPACT
                                        AgentSheetDetent.MINIMIZED -> AgentSheetDetent.COMPACT
                                    }
                                },
                                testTag = "agent_resize_chip"
                            )
                        }

                        // Hayate durable task checkpoint resume banner
                        if (!isRunning && !captchaHandover && pendingApproval == null && resumableCheckpoint != null) {
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 4.dp)
                                    .testTag("agent_resume_banner"),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(Icons.Default.History, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Saved • Step ${resumableCheckpoint.currentStep}/${resumableCheckpoint.maxSteps}",
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = resumableCheckpoint.goal,
                                            style = MaterialTheme.typography.bodySmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer
                                        )
                                    }
                                    Button(
                                        onClick = onResumeSavedTask,
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        modifier = Modifier.testTag("agent_resume_saved_button")
                                    ) {
                                        Text("Resume", style = MaterialTheme.typography.labelMedium)
                                    }
                                    IconButton(
                                        onClick = onDismissSavedTask,
                                        modifier = Modifier.testTag("agent_dismiss_saved_button")
                                    ) {
                                        Icon(Icons.Default.Close, contentDescription = "Dismiss saved task", modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }

                        // Nanobrowser Planner checklist strip
                        if (planSteps.isNotEmpty()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(horizontal = 12.dp, vertical = 3.dp)
                                    .testTag("agent_plan_strip"),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                planSteps.forEach { step ->
                                    val tint = when (step.status) {
                                        AgentPlanStep.Status.DONE -> SafeGreen
                                        AgentPlanStep.Status.ACTIVE -> MaterialTheme.colorScheme.primary
                                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (step.status == AgentPlanStep.Status.ACTIVE) {
                                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                                        } else {
                                            MaterialTheme.colorScheme.surfaceContainer
                                        }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(
                                                imageVector = if (step.status == AgentPlanStep.Status.DONE) {
                                                    Icons.Default.CheckCircle
                                                } else {
                                                    Icons.Default.RadioButtonUnchecked
                                                },
                                                contentDescription = null,
                                                tint = tint,
                                                modifier = Modifier.size(12.dp)
                                            )
                                            Text(
                                                text = "${step.index + 1}. ${step.title}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = tint,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Live parallel background tabs progress strip (RAM capped <=3)
                        if (bgAgentTabs.isNotEmpty()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(horizontal = 12.dp, vertical = 3.dp)
                                    .testTag("agent_bg_tabs_strip"),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                bgAgentTabs.forEach { tab ->
                                    val isBusy = tab.status == BgAgentTabProgress.Status.LOADING ||
                                        tab.status == BgAgentTabProgress.Status.EXTRACTING
                                    val tint = when (tab.status) {
                                        BgAgentTabProgress.Status.DONE -> SafeGreen
                                        BgAgentTabProgress.Status.FAILED -> ShieldRed
                                        else -> MaterialTheme.colorScheme.primary
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        border = BorderStroke(0.5.dp, tint.copy(alpha = 0.55f))
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            if (isBusy) {
                                                CircularProgressIndicator(
                                                    strokeWidth = 1.5.dp,
                                                    color = tint,
                                                    modifier = Modifier.size(11.dp)
                                                )
                                            } else {
                                                Icon(
                                                    imageVector = if (tab.status == BgAgentTabProgress.Status.DONE) {
                                                        Icons.Default.CheckCircle
                                                    } else {
                                                        Icons.Default.Tab
                                                    },
                                                    contentDescription = null,
                                                    tint = tint,
                                                    modifier = Modifier.size(11.dp)
                                                )
                                            }
                                            Text(
                                                text = "${tab.title.take(18)} • ${tab.status.name.lowercase()}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = tint,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Approval Card before pay / send / delete
                        if (pendingApproval != null) {
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                                    .testTag("agent_approval_card"),
                                colors = CardDefaults.cardColors(containerColor = ShieldRed.copy(alpha = 0.14f)),
                                border = BorderStroke(1.5.dp, ShieldRed)
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Default.Warning, contentDescription = null, tint = ShieldRed, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "Approval required: ${pendingApproval.category.label}",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.error
                                        )
                                    }
                                    Text(
                                        text = "${pendingApproval.reason}\nAction: ${pendingApproval.action} -> \"${pendingApproval.targetLabel}\"",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(
                                            onClick = onApprovePending,
                                            colors = ButtonDefaults.buttonColors(containerColor = ShieldRed, contentColor = Color.White),
                                            modifier = Modifier.testTag("agent_approve_button")
                                        ) {
                                            Text("Approve once")
                                        }
                                        OutlinedButton(
                                            onClick = onDenyPending,
                                            modifier = Modifier.testTag("agent_deny_button")
                                        ) {
                                            Text("Cancel")
                                        }
                                    }
                                }
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

                        // Chat History
                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (messages.isEmpty()) {
                                item {
                                    AgentEmptyWelcomeCard(
                                        recipes = recipes,
                                        onPickRecipe = { recipe ->
                                            if (!isRunning) {
                                                onSelectMode(recipe.mode)
                                                onRunGoal(recipe.prompt)
                                            }
                                        },
                                        onDeleteRecipe = onDeleteRecipe,
                                        onAddRecipe = { showAddRecipeDialog = true },
                                        onOpenKeys = onOpenKeys
                                    )
                                }
                            } else {
                                items(messages, key = { it.id }) { msg ->
                                    AgentMessageBubble(
                                        msg = msg,
                                        isSpeaking = speakingMessageId == msg.id,
                                        onToggleSpeak = if (msg.role == "agent") { { toggleSpeak(msg) } } else null,
                                        onCopyCsv = if (msg.csvData.isNotBlank()) {
                                            {
                                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                                cm?.setPrimaryClip(ClipData.newPlainText(msg.csvTitle.ifBlank { "table.csv" }, msg.csvData))
                                                voiceNotice = "CSV copied to clipboard"
                                            }
                                        } else null,
                                        onShareCsv = if (msg.csvData.isNotBlank()) {
                                            {
                                                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                                    type = "text/csv"
                                                    putExtra(Intent.EXTRA_SUBJECT, msg.csvTitle.ifBlank { "Pip Pip Table Export" })
                                                    putExtra(Intent.EXTRA_TEXT, msg.csvData)
                                                }
                                                runCatching {
                                                    context.startActivity(Intent.createChooser(shareIntent, "Share CSV"))
                                                }
                                            }
                                        } else null
                                    )
                                }
                            }
                        }

                        // Clickable cited sources strip
                        if (researchSources.isNotEmpty()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                    .horizontalScroll(rememberScrollState())
                                    .padding(horizontal = 12.dp, vertical = 4.dp)
                                    .testTag("agent_sources_strip"),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                researchSources.forEachIndexed { idx, src ->
                                    Surface(
                                        onClick = { onOpenSourceUrl(src.url) },
                                        shape = RoundedCornerShape(14.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("agent_source_chip_$idx")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Language,
                                                contentDescription = "Open source ${src.title}",
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(13.dp)
                                            )
                                            Text(
                                                text = "[${idx + 1}] ${AgentResearchLogic.hostLabel(src.url)}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        }
                    }
                }

                // Always-visible floating Hand Back strip during human handover (even when minimized!)
                if (captchaHandover) {
                    val accent = if (handoverReadyToResume) SafeGreen else WarningAmber
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = accent.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, accent.copy(alpha = 0.8f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                            .testTag("agent_handback_bar")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = if (handoverReadyToResume) Icons.Default.CheckCircle else Icons.Default.PanTool,
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(16.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (handoverReadyToResume) {
                                        "কাজ সম্পন্ন মনে হচ্ছে — Hand Back দিন"
                                    } else {
                                        "আপনার পালা • পেজে কাজ শেষ হলে Hand Back"
                                    },
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = accent,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (handoverReason.isNotBlank()) {
                                    Text(
                                        text = handoverReason,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Button(
                                onClick = onResumeAfterCaptcha,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = accent,
                                    contentColor = Color.Black
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.testTag("agent_captcha_resume")
                            ) {
                                Text(
                                    text = "Hand Back",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                                )
                            }
                        }
                    }
                }

                // Voice feedback
                voiceNotice?.let { notice ->
                    Text(
                        text = notice,
                        style = MaterialTheme.typography.labelSmall,
                        color = WarningAmber,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 2.dp)
                            .testTag("agent_voice_notice")
                    )
                }

                // ALWAYS-VISIBLE Glassmorphic Input & Send Dock Bar (hidden when Muse Live web chat has focus!)
                if (!showMuseLivePane || detent == AgentSheetDetent.MINIMIZED) {
                val inputBorderColor = when {
                    inputFocused -> MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)
                    inputText.isNotBlank() -> MaterialTheme.colorScheme.primary.copy(alpha = 0.50f)
                    else -> MaterialTheme.colorScheme.outlineVariant
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                        .clip(RoundedCornerShape(26.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f))
                        .border(1.dp, inputBorderColor, RoundedCornerShape(26.dp))
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = {
                            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                putExtra(RecognizerIntent.EXTRA_LANGUAGE, voiceLocale)
                                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, voiceLocale)
                                putExtra(RecognizerIntent.EXTRA_PROMPT, voicePrompt)
                            }
                            runCatching { voiceLauncher.launch(intent) }
                                .onFailure { voiceNotice = voiceUnavailable }
                        },
                        enabled = !isRunning,
                        modifier = Modifier.testTag("agent_voice_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Mic,
                            contentDescription = stringResource(R.string.cd_voice_input),
                            tint = if (!isRunning) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (inputText.isEmpty()) {
                            Text(
                                text = stringResource(R.string.agent_prompt_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        BasicTextField(
                            value = inputText,
                            onValueChange = {
                                inputText = it
                                voiceNotice = null
                            },
                            singleLine = detent == AgentSheetDetent.MINIMIZED,
                            maxLines = if (detent == AgentSheetDetent.MINIMIZED) 1 else 3,
                            textStyle = MaterialTheme.typography.bodySmall.copy(
                                color = MaterialTheme.colorScheme.onSurface
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                            keyboardActions = KeyboardActions(
                                onSend = {
                                    if (inputText.isNotBlank() && !isRunning) {
                                        onRunGoal(inputText.trim())
                                        inputText = ""
                                    }
                                }
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .onFocusChanged { inputFocused = it.isFocused }
                                .testTag("agent_prompt_input")
                        )
                    }

                    Spacer(modifier = Modifier.width(4.dp))

                    val canSend = inputText.isNotBlank() && !isRunning
                    IconButton(
                        onClick = {
                            if (isRunning) {
                                onStop()
                            } else if (canSend) {
                                onRunGoal(inputText.trim())
                                inputText = ""
                            }
                        },
                        enabled = canSend || isRunning,
                        modifier = Modifier.testTag("agent_send_button")
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        isRunning -> SolidColor(ShieldRed)
                                        canSend -> Brush.linearGradient(
                                            listOf(
                                                MaterialTheme.colorScheme.primary,
                                                MaterialTheme.colorScheme.secondary
                                            )
                                        )
                                        else -> SolidColor(MaterialTheme.colorScheme.surfaceContainerHighest)
                                    }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isRunning) Icons.Default.Stop else Icons.AutoMirrored.Filled.Send,
                                contentDescription = if (isRunning) {
                                    stringResource(R.string.cd_stop_agent)
                                } else {
                                    stringResource(R.string.agent_send)
                                },
                                tint = if (canSend || isRunning) {
                                    MaterialTheme.colorScheme.onPrimary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }
                }
                }
            }
        }
    }

    if (showAuditDialog) {
        AgentAuditHistoryDialog(
            entries = auditLog,
            onClear = onClearAuditLog,
            onRerun = { goal ->
                showAuditDialog = false
                if (!isRunning) onRunGoal(goal)
            },
            onDismiss = { showAuditDialog = false }
        )
    }

    if (showAddRecipeDialog) {
        AddAgentRecipeDialog(
            initialPrompt = inputText,
            initialMode = selectedMode,
            onSave = { title, prompt, mode ->
                onSaveRecipe(title, prompt, mode)
                showAddRecipeDialog = false
            },
            onDismiss = { showAddRecipeDialog = false }
        )
    }

    if (showMuseDialog) {
        AgentMuseDispatchDialog(
            initialPrompt = inputText,
            mcpStatus = mcpStatus,
            mcpEndpointConfigured = mcpEndpointConfigured,
            activePageUrl = activePageUrl,
            activePageTitle = activePageTitle,
            onQueueToBridge = { prompt ->
                onSendPromptToMuse(prompt)
                inputText = ""
                showMuseDialog = false
            },
            onShareToApp = { prompt ->
                val shareText = McpBridgeLogic.formatMuseShareMessage(prompt, activePageUrl, activePageTitle)
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, shareText)
                }
                runCatching {
                    context.startActivity(Intent.createChooser(shareIntent, "Send to Muse / WhatsApp"))
                }
                inputText = ""
                showMuseDialog = false
            },
            onOpenSettings = {
                showMuseDialog = false
                onOpenMcpBridge()
            },
            onDismiss = { showMuseDialog = false }
        )
    }
}

@Composable
private fun AgentModeSegmentedBar(
    selectedMode: AgentExecutionMode,
    enabled: Boolean,
    onSelectMode: (AgentExecutionMode) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .testTag("agent_mode_strip")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            AgentExecutionMode.entries.forEach { mode ->
                val selected = selectedMode == mode
                val shortLabel = when (mode) {
                    AgentExecutionMode.AUTO -> "Auto"
                    AgentExecutionMode.CHAT_RESEARCH -> "Research"
                    AgentExecutionMode.MULTI_TAB -> "Tabs ≤${AgentResearchLogic.MAX_BG_AGENT_TABS}"
                    AgentExecutionMode.NAVIGATE -> "Browse"
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .height(32.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(
                            if (selected) {
                                Brush.horizontalGradient(
                                    listOf(
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.28f),
                                        MaterialTheme.colorScheme.secondary.copy(alpha = 0.22f)
                                    )
                                )
                            } else {
                                SolidColor(Color.Transparent)
                            }
                        )
                        .border(
                            width = if (selected) 0.8.dp else 0.dp,
                            color = if (selected) {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                            } else {
                                Color.Transparent
                            },
                            shape = RoundedCornerShape(11.dp)
                        )
                        .clickable(enabled = enabled) { onSelectMode(mode) }
                        .testTag("agent_mode_${mode.name.lowercase()}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = shortLabel,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                        ),
                        color = if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun CompactToolPill(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    testTag: String? = null
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun AgentEmptyWelcomeCard(
    recipes: List<AgentRecipe>,
    onPickRecipe: (AgentRecipe) -> Unit,
    onDeleteRecipe: (String) -> Unit,
    onAddRecipe: () -> Unit,
    onOpenKeys: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(12.dp),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Security,
                    contentDescription = null,
                    tint = SafeGreen,
                    modifier = Modifier.size(18.dp)
                )
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Private MV3 Agent & Fast Research",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Research uses 0 extra tabs. Passwords, OTPs & cards are never touched. Use saved recipes below or extract tables to CSV.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Manage API Keys →",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clickable(onClick = onOpenKeys)
                            .padding(vertical = 4.dp)
                    )
                }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            recipes.forEach { recipe ->
                Surface(
                    onClick = { onPickRecipe(recipe) },
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                    border = BorderStroke(0.7.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("agent_recipe_chip_${recipe.id}")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = recipe.title,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1
                        )
                        if (!recipe.isBuiltIn) {
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clickable { onDeleteRecipe(recipe.id) },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Delete recipe ${recipe.title}",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                }
            }
            Surface(
                onClick = onAddRecipe,
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(0.7.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("agent_new_recipe_chip")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(14.dp))
                    Text("Save", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

@Composable
private fun AgentMessageBubble(
    msg: AgentChatMessage,
    isSpeaking: Boolean = false,
    onToggleSpeak: (() -> Unit)? = null,
    onCopyCsv: (() -> Unit)? = null,
    onShareCsv: (() -> Unit)? = null
) {
    val isUser = msg.role == "user"
    val bg = when (msg.role) {
        "user" -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f)
        "safety" -> WarningAmber.copy(alpha = 0.14f)
        "system" -> MaterialTheme.colorScheme.surfaceContainerLow
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val borderColor = when (msg.role) {
        "user" -> MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
        "safety" -> WarningAmber.copy(alpha = 0.45f)
        "system" -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
        else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
    }
    val badgeColor = when {
        msg.badge.contains("VERIFIED") -> SafeGreen
        msg.badge.contains("SAFETY") || msg.badge.contains("ERROR") || msg.badge.contains("BLOCKED") -> WarningAmber
        msg.badge.contains("STOPPED") -> ShieldRed
        else -> MaterialTheme.colorScheme.primary
    }

    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = if (isUser) Alignment.CenterEnd else Alignment.CenterStart
    ) {
        Surface(
            shape = RoundedCornerShape(
                topStart = 14.dp,
                topEnd = 14.dp,
                bottomStart = if (isUser) 14.dp else 4.dp,
                bottomEnd = if (isUser) 4.dp else 14.dp
            ),
            color = bg,
            border = BorderStroke(0.6.dp, borderColor),
            modifier = Modifier.widthIn(max = 320.dp)
        ) {
            SelectionContainer {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                    if (msg.badge.isNotEmpty()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier.padding(bottom = 2.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(badgeColor)
                            )
                            Text(
                                text = msg.badge,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = badgeColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Text(
                        text = msg.text,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (onToggleSpeak != null || onCopyCsv != null || onShareCsv != null) {
                        Row(
                            modifier = Modifier.padding(top = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            if (onToggleSpeak != null) {
                                IconButton(
                                    onClick = onToggleSpeak,
                                    modifier = Modifier.testTag("agent_tts_button_${msg.id}")
                                ) {
                                    Icon(
                                        imageVector = if (isSpeaking) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                                        contentDescription = if (isSpeaking) "Stop reading" else "Read answer aloud",
                                        tint = if (isSpeaking) SafeGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            if (onCopyCsv != null) {
                                IconButton(
                                    onClick = onCopyCsv,
                                    modifier = Modifier.testTag("agent_csv_copy_${msg.id}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.ContentCopy,
                                        contentDescription = "Copy CSV",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                            }
                            if (onShareCsv != null) {
                                IconButton(
                                    onClick = onShareCsv,
                                    modifier = Modifier.testTag("agent_csv_share_${msg.id}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Share,
                                        contentDescription = "Share CSV",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AgentAuditHistoryDialog(
    entries: List<AgentAuditEntry>,
    onClear: () -> Unit,
    onRerun: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val formatter = remember { SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Agent Run Audit Log") },
        text = {
            if (entries.isEmpty()) {
                Text(
                    "No recorded runs yet. Completed, blocked, and handover runs appear here.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                LazyColumn(
                    modifier = Modifier.height(300.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(entries, key = { it.id }) { e ->
                        val statusColor = when (e.status) {
                            "DONE" -> SafeGreen
                            "BLOCKED", "ERROR" -> ShieldRed
                            else -> WarningAmber
                        }
                        Surface(
                            onClick = { onRerun(e.goal) },
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "${e.status} • ${e.mode} • ${e.steps} steps",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = statusColor
                                    )
                                    Text(
                                        text = formatter.format(Date(e.timestampMs)),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    text = e.goal,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val meta = listOf(e.host, e.providerModel).filter { it.isNotBlank() }.joinToString(" • ")
                                if (meta.isNotBlank()) {
                                    Text(
                                        text = meta,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
        dismissButton = {
            if (entries.isNotEmpty()) {
                TextButton(onClick = onClear) {
                    Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Clear", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    )
}

@Composable
private fun AddAgentRecipeDialog(
    initialPrompt: String,
    initialMode: AgentExecutionMode,
    onSave: (String, String, AgentExecutionMode) -> Unit,
    onDismiss: () -> Unit
) {
    var title by remember { mutableStateOf("") }
    var prompt by remember { mutableStateOf(initialPrompt) }
    var mode by remember { mutableStateOf(initialMode) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Save One-Tap Recipe") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Short label (e.g. Daily News)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("recipe_title_input")
                )
                OutlinedTextField(
                    value = prompt,
                    onValueChange = { prompt = it },
                    label = { Text("Agent instruction") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth().testTag("recipe_prompt_input")
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AgentExecutionMode.entries.forEach { m ->
                        FilterChip(
                            selected = mode == m,
                            onClick = { mode = m },
                            label = { Text(m.label, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(title, prompt, mode) },
                enabled = title.isNotBlank() && prompt.isNotBlank(),
                modifier = Modifier.testTag("recipe_save_confirm_button")
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun AgentMuseDispatchDialog(
    initialPrompt: String,
    mcpStatus: McpConnectionStatus,
    mcpEndpointConfigured: Boolean,
    activePageUrl: String,
    activePageTitle: String,
    onQueueToBridge: (String) -> Unit,
    onShareToApp: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    var prompt by remember { mutableStateOf(initialPrompt) }
    val statusColor = when (mcpStatus) {
        McpConnectionStatus.ONLINE -> SafeGreen
        McpConnectionStatus.CONNECTING -> MaterialTheme.colorScheme.primary
        McpConnectionStatus.PAUSED -> WarningAmber
        McpConnectionStatus.ERROR -> ShieldRed
        McpConnectionStatus.OFFLINE -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Send to Muse (MCP)")
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = statusColor.copy(alpha = 0.16f)
                ) {
                    Text(
                        text = mcpStatus.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = statusColor,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (mcpEndpointConfigured) {
                        "Queue your instruction to the Render MCP bridge (Muse runs it via check_pending_prompt) or share directly to Muse / WhatsApp for instant execution on Pip Pip."
                    } else {
                        "No Render bridge URL set yet. Configure chrome://mcp-bridge for queueing, or share straight to Muse / WhatsApp."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = prompt,
                    onValueChange = { prompt = it },
                    label = { Text("Instruction for Muse") },
                    placeholder = { Text("Read this page and summarize the key points...") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth().testTag("muse_prompt_input")
                )
                if (McpBridgeLogic.isSafeNavigationUrl(activePageUrl)) {
                    Text(
                        text = "Active tab: ${activePageTitle.ifBlank { McpBridgeLogic.extractHostLabel(activePageUrl) }}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                OutlinedButton(
                    onClick = { onShareToApp(prompt.trim()) },
                    enabled = prompt.isNotBlank(),
                    modifier = Modifier.fillMaxWidth().testTag("muse_share_whatsapp_button")
                ) {
                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Send via Muse / WhatsApp (Instant)")
                }
                TextButton(
                    onClick = onOpenSettings,
                    modifier = Modifier.align(Alignment.End).testTag("muse_bridge_settings_button")
                ) {
                    Text("Bridge Settings")
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onQueueToBridge(prompt.trim()) },
                enabled = prompt.isNotBlank() && mcpEndpointConfigured,
                modifier = Modifier.testTag("muse_queue_send_button")
            ) {
                Text("Queue to Bridge")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
