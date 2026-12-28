package com.example.ui.components

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Article
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tab
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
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

data class AgentChatMessage(
    val id: String = java.util.UUID.randomUUID().toString(),
    val role: String, // user | agent | system | safety
    val text: String,
    val badge: String = ""
)

data class PendingAgentApproval(
    val action: String,
    val targetLabel: String,
    val category: AgentSafetyGuard.RiskCategory,
    val reason: String
)

/**
 * Built-in MV3 Pip Pip Agent panel.
 * - Zero user-facing API key or server URL inputs.
 * - Hard 25-step counter & progress bar.
 * - Stop button is ALWAYS visible in the header.
 * - Dedicated Approval Card before pay / send / delete actions.
 * - Dedicated CAPTCHA human hand-over banner.
 */
@Composable
fun AgentPanelOverlay(
    messages: List<AgentChatMessage>,
    isRunning: Boolean,
    currentStep: Int,
    captchaHandover: Boolean,
    pendingApproval: PendingAgentApproval?,
    planSteps: List<AgentPlanStep> = emptyList(),
    resumableCheckpoint: AgentTaskCheckpoint? = null,
    selectedMode: AgentExecutionMode = AgentExecutionMode.AUTO,
    bgAgentTabs: List<BgAgentTabProgress> = emptyList(),
    researchSources: List<ResearchSource> = emptyList(),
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
    onQuickScroll: (String) -> Unit,
    onOpenKeys: () -> Unit = {},
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    var inputText by remember { mutableStateOf("") }
    var voiceLocale by remember { mutableStateOf("bn-BD") }
    var voiceNotice by remember { mutableStateOf<String?>(null) }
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

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 260.dp, max = 440.dp)
            .testTag("agent_panel_sheet"),
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 8.dp,
        shadowElevation = 12.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Header with ALWAYS-VISIBLE Stop button & step counter (max 25)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.AutoAwesome,
                    contentDescription = null,
                    tint = if (isRunning) SafeGreen else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.agent_title),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                    )
                    Text(
                        text = "Step $currentStep / ${AgentSafetyGuard.MAX_AGENT_STEPS} • MV3",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // Always-visible Stop button
                Button(
                    onClick = onStop,
                    shape = RoundedCornerShape(18.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ShieldRed,
                        contentColor = Color.White
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.testTag("agent_stop_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Stop,
                        contentDescription = stringResource(R.string.cd_stop_agent),
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(R.string.agent_stop), style = MaterialTheme.typography.labelLarge)
                }

                IconButton(onClick = onOpenKeys, modifier = Modifier.testTag("agent_keys_button")) {
                    Icon(Icons.Default.Key, contentDescription = "Configure AI provider keys")
                }

                IconButton(onClick = onClose, modifier = Modifier.testTag("agent_close_button")) {
                    Icon(Icons.Default.Close, contentDescription = "Close panel")
                }
            }

            if (isRunning) {
                LinearProgressIndicator(
                    progress = { (currentStep.toFloat() / AgentSafetyGuard.MAX_AGENT_STEPS).coerceIn(0.05f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.5.dp),
                    color = SafeGreen
                )
            }

            // Hayate durable task checkpoint resume banner
            if (!isRunning && !captchaHandover && pendingApproval == null && resumableCheckpoint != null) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .testTag("agent_resume_banner"),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.History,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Saved task • Step ${resumableCheckpoint.currentStep}/${resumableCheckpoint.maxSteps}",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = resumableCheckpoint.goal,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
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
                            Icon(Icons.Default.Close, contentDescription = "Dismiss saved task", modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }

            // Nanobrowser Planner checklist strip
            if (planSteps.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .testTag("agent_plan_strip"),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    planSteps.forEach { step ->
                        val tint = when (step.status) {
                            AgentPlanStep.Status.DONE -> SafeGreen
                            AgentPlanStep.Status.ACTIVE -> MaterialTheme.colorScheme.primary
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        val icon = when (step.status) {
                            AgentPlanStep.Status.DONE -> Icons.Default.CheckCircle
                            else -> Icons.Default.RadioButtonUnchecked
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
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(13.dp))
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

            // CAPTCHA Hand-over banner
            if (captchaHandover) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .testTag("agent_captcha_banner"),
                    colors = CardDefaults.cardColors(containerColor = WarningAmber.copy(alpha = 0.16f)),
                    border = BorderStroke(1.dp, WarningAmber)
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.PanTool, contentDescription = null, tint = WarningAmber, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "CAPTCHA detected — handed over to you",
                                style = MaterialTheme.typography.titleSmall,
                                color = WarningAmber
                            )
                        }
                        Text(
                            text = "Pip Pip Agent paused automatically. Solve the verification challenge directly on the page, then tap Resume.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = onResumeAfterCaptcha, modifier = Modifier.testTag("agent_captcha_resume")) {
                                Text("Resume")
                            }
                            OutlinedButton(onClick = onStop) {
                                Text("Stop")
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
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .testTag("agent_approval_card"),
                    colors = CardDefaults.cardColors(containerColor = ShieldRed.copy(alpha = 0.14f)),
                    border = BorderStroke(1.5.dp, ShieldRed)
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Warning, contentDescription = null, tint = ShieldRed, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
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

            // Mode selector strip: Auto | Chat Research (0 tabs) | Multi-Tab (<=3) | Navigate
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 2.dp)
                    .testTag("agent_mode_strip"),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AgentExecutionMode.entries.forEach { mode ->
                    val label = when (mode) {
                        AgentExecutionMode.AUTO -> "Auto"
                        AgentExecutionMode.CHAT_RESEARCH -> "Chat Research (0 tabs)"
                        AgentExecutionMode.MULTI_TAB -> "Multi-Tab (≤${AgentResearchLogic.MAX_BG_AGENT_TABS})"
                        AgentExecutionMode.NAVIGATE -> "Navigate"
                    }
                    FilterChip(
                        selected = selectedMode == mode,
                        onClick = { onSelectMode(mode) },
                        enabled = !isRunning,
                        label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier.testTag("agent_mode_${mode.name.lowercase()}")
                    )
                }
            }

            // Live parallel background tabs progress strip (RAM capped at <=3)
            if (bgAgentTabs.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 6.dp)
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
                            border = BorderStroke(0.5.dp, tint.copy(alpha = 0.5f))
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
                                        modifier = Modifier.size(12.dp)
                                    )
                                } else {
                                    Icon(
                                        imageVector = if (tab.status == BgAgentTabProgress.Status.DONE) Icons.Default.CheckCircle else Icons.Default.Tab,
                                        contentDescription = null,
                                        tint = tint,
                                        modifier = Modifier.size(12.dp)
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

            // Quick safe browser tools strip (local DOM snapshot + scroll + voice language toggle)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AssistChip(
                    onClick = onQuickSnapshot,
                    label = { Text("DOM Snapshot") },
                    leadingIcon = { Icon(Icons.Default.DocumentScanner, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    modifier = Modifier.testTag("agent_snapshot_chip")
                )
                AssistChip(
                    onClick = onQuickReadPage,
                    label = { Text("Read Page") },
                    leadingIcon = { Icon(Icons.Default.Article, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    modifier = Modifier.testTag("agent_read_page_chip")
                )
                AssistChip(
                    onClick = { onQuickScroll("up") },
                    label = { Text("Up") },
                    leadingIcon = { Icon(Icons.Default.ArrowUpward, contentDescription = null, modifier = Modifier.size(15.dp)) }
                )
                AssistChip(
                    onClick = { onQuickScroll("down") },
                    label = { Text("Down") },
                    leadingIcon = { Icon(Icons.Default.ArrowDownward, contentDescription = null, modifier = Modifier.size(15.dp)) }
                )
                AssistChip(
                    onClick = {
                        voiceLocale = if (voiceLocale == "bn-BD") "en-US" else "bn-BD"
                        voiceNotice = null
                    },
                    label = {
                        Text(
                            if (voiceLocale == "bn-BD") {
                                stringResource(R.string.agent_voice_lang_bn)
                            } else {
                                stringResource(R.string.agent_voice_lang_en)
                            }
                        )
                    },
                    leadingIcon = { Icon(Icons.Default.Translate, contentDescription = null, modifier = Modifier.size(15.dp)) },
                    modifier = Modifier.testTag("agent_voice_lang_chip")
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Chat history
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (messages.isEmpty()) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
                                Icon(Icons.Default.Security, contentDescription = null, tint = SafeGreen, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Built-in MV3 Agent ready. Passwords, OTPs, and card fields are never read or typed. CAPTCHAs pause for you, and pay/send/delete actions always show an approval card. Tap the key icon above to manage encrypted Gemini, Groq & OpenRouter keys with auto fallback.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    items(messages, key = { it.id }) { msg ->
                        val isUser = msg.role == "user"
                        val bg = when (msg.role) {
                            "user" -> MaterialTheme.colorScheme.primaryContainer
                            "safety" -> WarningAmber.copy(alpha = 0.16f)
                            "system" -> MaterialTheme.colorScheme.surfaceContainerHigh
                            else -> MaterialTheme.colorScheme.surfaceContainer
                        }
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = if (isUser) Alignment.CenterEnd else Alignment.CenterStart
                        ) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = bg
                            ) {
                                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                                    if (msg.badge.isNotEmpty()) {
                                        Text(
                                            text = msg.badge,
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    Text(
                                        text = msg.text,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Clickable cited source links from Chat Research / Multi-Tab synthesis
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
                        AssistChip(
                            onClick = { onOpenSourceUrl(src.url) },
                            label = {
                                Text(
                                    text = "[${idx + 1}] ${AgentResearchLogic.hostLabel(src.url)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Language,
                                    contentDescription = "Open source ${src.title}",
                                    modifier = Modifier.size(14.dp)
                                )
                            },
                            modifier = Modifier.testTag("agent_source_chip_$idx")
                        )
                    }
                }
            }

            // Optional voice status feedback (e.g. if recognizer unavailable)
            voiceNotice?.let { notice ->
                Text(
                    text = notice,
                    style = MaterialTheme.typography.labelSmall,
                    color = WarningAmber,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .padding(horizontal = 14.dp, vertical = 4.dp)
                        .testTag("agent_voice_notice")
                )
            }

            // Prompt bar (zero API key or URL fields!)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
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
                        runCatching {
                            voiceLauncher.launch(intent)
                        }.onFailure {
                            voiceNotice = voiceUnavailable
                        }
                    },
                    enabled = !isRunning,
                    modifier = Modifier.testTag("agent_voice_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Mic,
                        contentDescription = stringResource(R.string.cd_voice_input),
                        tint = if (!isRunning) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OutlinedTextField(
                    value = inputText,
                    onValueChange = {
                        inputText = it
                        voiceNotice = null
                    },
                    placeholder = { Text(stringResource(R.string.agent_prompt_hint), style = MaterialTheme.typography.bodySmall) },
                    singleLine = true,
                    shape = RoundedCornerShape(22.dp),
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
                        .weight(1f)
                        .testTag("agent_prompt_input")
                )
                Spacer(modifier = Modifier.width(6.dp))
                IconButton(
                    onClick = {
                        if (inputText.isNotBlank() && !isRunning) {
                            onRunGoal(inputText.trim())
                            inputText = ""
                        }
                    },
                    enabled = inputText.isNotBlank() && !isRunning,
                    modifier = Modifier.testTag("agent_send_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Send,
                        contentDescription = stringResource(R.string.agent_send),
                        tint = if (inputText.isNotBlank() && !isRunning) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
