package com.example.ui.screens

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.mcp.McpActivityEntry
import com.example.mcp.McpActivityStatus
import com.example.mcp.McpBridgeLogic
import com.example.mcp.McpBridgeUiState
import com.example.mcp.McpConnectionStatus
import com.example.ui.theme.MintGreen
import com.example.ui.theme.ShieldRed
import com.example.ui.theme.WarningAmber

@Composable
fun McpBridgeControlScreen(
    bridgeState: McpBridgeUiState,
    blockedDomains: Set<String>,
    onUpdateEndpoint: (String) -> Unit,
    onConnect: (String) -> Unit,
    onDisconnect: () -> Unit,
    onTogglePause: () -> Unit,
    onRotateToken: () -> Unit,
    onSetAutoAllowRead: (Boolean) -> Unit,
    onSetAlwaysAskWrite: (Boolean) -> Unit,
    onSetVaultMasking: (Boolean) -> Unit,
    onSetAllowBackground: (Boolean) -> Unit,
    onSetAutoWakeOnLaunch: (Boolean) -> Unit = {},
    onClearLog: () -> Unit,
    onAddBlockedDomain: (String) -> Unit,
    onRemoveBlockedDomain: (String) -> Unit,
    onNotice: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var endpointDraft by remember { mutableStateOf(bridgeState.config.endpointUrl) }
    var lastLoadedEndpoint by remember { mutableStateOf(bridgeState.config.endpointUrl) }
    if (endpointDraft == lastLoadedEndpoint && bridgeState.config.endpointUrl != lastLoadedEndpoint) {
        endpointDraft = bridgeState.config.endpointUrl
        lastLoadedEndpoint = bridgeState.config.endpointUrl
    }
    var showBlocklistDialog by remember { mutableStateOf(false) }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { /* Service runs regardless; granting lets notification & Pause/Disconnect actions show. */ }

    fun ensureNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    val statusColor = when (bridgeState.status) {
        McpConnectionStatus.ONLINE -> MintGreen
        McpConnectionStatus.CONNECTING -> MaterialTheme.colorScheme.primary
        McpConnectionStatus.PAUSED -> WarningAmber
        McpConnectionStatus.ERROR -> ShieldRed
        McpConnectionStatus.OFFLINE -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp)
        ) {
            // Top bar matching preview artifact
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = {
                        onUpdateEndpoint(endpointDraft.trim())
                        onBack()
                    },
                    modifier = Modifier.testTag("mcp_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.cd_back),
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = stringResource(R.string.mcp_bridge_title),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = statusColor.copy(alpha = 0.16f),
                    modifier = Modifier
                        .border(1.dp, statusColor.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
                        .padding(end = 4.dp)
                        .testTag("mcp_status_pill")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (bridgeState.status == McpConnectionStatus.CONNECTING) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                color = statusColor,
                                modifier = Modifier.size(10.dp)
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(statusColor)
                            )
                        }
                        Text(
                            text = bridgeState.status.label,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = statusColor
                        )
                    }
                }
            }

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Card 1: Remote Server Connection
                item {
                    McpSectionCard(title = stringResource(R.string.mcp_section_connection)) {
                        OutlinedTextField(
                            value = endpointDraft,
                            onValueChange = { endpointDraft = it },
                            label = { Text(stringResource(R.string.mcp_endpoint_label)) },
                            placeholder = { Text("https://your-app.onrender.com/ws") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Link,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("mcp_endpoint_input")
                        )

                        if (bridgeState.statusDetail.isNotBlank()) {
                            Text(
                                text = bridgeState.statusDetail,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (bridgeState.status == McpConnectionStatus.ERROR) {
                                    ShieldRed
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }

                        // Encrypted Token Row
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = MintGreen,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (bridgeState.status == McpConnectionStatus.ONLINE) {
                                        "Paired · Encrypted"
                                    } else {
                                        "Token ready · AES-GCM Encrypted"
                                    },
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = McpBridgeLogic.maskToken(bridgeState.config.token),
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    cm.setPrimaryClip(
                                        ClipData.newPlainText("Pip Pip MCP Token", bridgeState.config.token)
                                    )
                                    onNotice("Pairing token copied to clipboard.")
                                },
                                modifier = Modifier.testTag("mcp_copy_token_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ContentCopy,
                                    contentDescription = stringResource(R.string.cd_copy_token),
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        OutlinedButton(
                            onClick = {
                                val trimmed = endpointDraft.trim()
                                onUpdateEndpoint(trimmed)
                                val snippet = McpBridgeLogic.buildFastMcpEnvSnippet(trimmed)
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText("Pip Pip MCP Env Config", snippet))
                                onNotice("Server env snippet copied (paste your token locally).")
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("mcp_copy_snippet_button")
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Copy FastMCP / Server Env Snippet", maxLines = 1)
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = onRotateToken,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("mcp_rotate_token_button")
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.mcp_rotate_token), maxLines = 1)
                            }
                            Button(
                                onClick = {
                                    if (bridgeState.status == McpConnectionStatus.ONLINE ||
                                        bridgeState.status == McpConnectionStatus.PAUSED
                                    ) {
                                        onTogglePause()
                                    } else if (bridgeState.status != McpConnectionStatus.CONNECTING) {
                                        if (bridgeState.config.allowBackgroundBridge) {
                                            ensureNotificationPermissionIfNeeded()
                                        }
                                        onConnect(endpointDraft)
                                    }
                                },
                                enabled = bridgeState.status != McpConnectionStatus.CONNECTING,
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (bridgeState.status == McpConnectionStatus.ONLINE) {
                                        WarningAmber
                                    } else {
                                        MintGreen
                                    },
                                    contentColor = MaterialTheme.colorScheme.background
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("mcp_connect_button")
                            ) {
                                when (bridgeState.status) {
                                    McpConnectionStatus.ONLINE -> {
                                        Icon(Icons.Default.PauseCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Pause", maxLines = 1)
                                    }
                                    McpConnectionStatus.PAUSED -> {
                                        Text("Resume", maxLines = 1)
                                    }
                                    McpConnectionStatus.CONNECTING -> {
                                        CircularProgressIndicator(
                                            strokeWidth = 2.dp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = if (bridgeState.statusDetail.startsWith("Waking")) "Waking…" else "Connecting…",
                                            maxLines = 1
                                        )
                                    }
                                    else -> {
                                        Text(stringResource(R.string.mcp_connect), maxLines = 1)
                                    }
                                }
                            }
                        }
                    }
                }

                // Card 2: Security & Approvals
                item {
                    McpSectionCard(title = stringResource(R.string.mcp_section_security)) {
                        McpToggleRow(
                            title = "Auto-allow Read Tools",
                            subtitle = "Lets Muse read page text, DOM refs, and tables without prompting each time.",
                            checked = bridgeState.config.autoAllowReadTools,
                            onCheckedChange = onSetAutoAllowRead,
                            tag = "mcp_toggle_auto_read"
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        McpToggleRow(
                            title = "Strict Mode: Ask on Every Action",
                            subtitle = "Off (recommended): auto-allows browsing, tabs, search, scroll, and normal clicks — still asks before pay, send, delete, vault/login, submit, and screenshots.",
                            checked = bridgeState.config.alwaysAskWriteActions,
                            onCheckedChange = onSetAlwaysAskWrite,
                            tag = "mcp_toggle_ask_write"
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        McpToggleRow(
                            title = "Local Vault Masking {{VAULT}}",
                            subtitle = "Keeps saved NID/vault secrets strictly on-device and scrubs them from MCP responses.",
                            checked = bridgeState.config.vaultMaskingEnabled,
                            onCheckedChange = onSetVaultMasking,
                            tag = "mcp_toggle_vault_mask"
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        McpToggleRow(
                            title = "Allow Background Bridge",
                            subtitle = "Runs a quiet foreground notification so Android Doze won't kill pings when switching apps.",
                            checked = bridgeState.config.allowBackgroundBridge,
                            onCheckedChange = { enabled ->
                                if (enabled) ensureNotificationPermissionIfNeeded()
                                onSetAllowBackground(enabled)
                            },
                            tag = "mcp_toggle_background"
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        McpToggleRow(
                            title = "Auto-wake Server on Launch",
                            subtitle = "Pings /health when you open Pip Pip to wake sleeping Render free-tier servers, then connects automatically.",
                            checked = bridgeState.config.autoWakeOnLaunch,
                            onCheckedChange = onSetAutoWakeOnLaunch,
                            tag = "mcp_toggle_auto_wake"
                        )
                    }
                }

                // Card 3: Live Activity Log
                item {
                    McpSectionCard(
                        title = stringResource(R.string.mcp_section_log),
                        headerTrailing = if (bridgeState.activityLog.isNotEmpty()) {
                            {
                                IconButton(
                                    onClick = onClearLog,
                                    modifier = Modifier.testTag("mcp_clear_log_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.DeleteSweep,
                                        contentDescription = "Clear activity log",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        } else null
                    ) {
                        if (bridgeState.activityLog.isEmpty()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Lock,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "No remote tool calls yet. Connect your FastMCP or mcp-kotlin-sdk server over wss:// to see live events here.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                bridgeState.activityLog.take(12).forEach { entry ->
                                    McpActivityRow(entry)
                                }
                            }
                        }
                    }
                }

                // Compact setup helper note
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.7f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Security,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp).padding(top = 2.dp)
                            )
                            Text(
                                text = "Send your Authorization: Bearer token when upgrading to WebSocket. Plain ws:// is allowed only for localhost/LAN dev servers; remote servers require wss:// or https://.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Bottom Action Row matching preview artifact
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.background)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = { showBlocklistDialog = true },
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("mcp_blocked_domains_button")
                ) {
                    Text(
                        text = "Blocked Domains (${blockedDomains.size})",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Button(
                    onClick = onDisconnect,
                    enabled = bridgeState.status != McpConnectionStatus.OFFLINE || bridgeState.pendingApproval != null,
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ShieldRed.copy(alpha = 0.9f),
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("mcp_disconnect_button")
                ) {
                    Text(stringResource(R.string.mcp_disconnect), maxLines = 1)
                }
            }
        }
    }

    if (showBlocklistDialog) {
        AgentBlocklistDialog(
            blockedDomains = blockedDomains,
            onAdd = onAddBlockedDomain,
            onRemove = onRemoveBlockedDomain,
            onDismiss = { showBlocklistDialog = false }
        )
    }
}

@Composable
private fun McpSectionCard(
    title: String,
    headerTrailing: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f), RoundedCornerShape(18.dp))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                headerTrailing?.invoke()
            }
            content()
        }
    }
}

@Composable
private fun McpToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    tag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedTrackColor = MintGreen,
                checkedThumbColor = MaterialTheme.colorScheme.onPrimary
            ),
            modifier = Modifier.testTag(tag)
        )
    }
}

@Composable
private fun McpActivityRow(entry: McpActivityEntry) {
    val (icon, tint) = when (entry.status) {
        McpActivityStatus.OK -> when (entry.toolName) {
            "extract_tables" -> Icons.Default.TableChart to MaterialTheme.colorScheme.primary
            else -> Icons.Default.Info to MaterialTheme.colorScheme.primary
        }
        McpActivityStatus.WAITING_APPROVAL -> Icons.Default.HourglassTop to WarningAmber
        McpActivityStatus.DENIED, McpActivityStatus.BLOCKED -> Icons.Default.Block to ShieldRed
        McpActivityStatus.ERROR -> Icons.Default.ErrorOutline to ShieldRed
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = entry.status.label,
            tint = tint,
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = "${McpBridgeLogic.formatTimestamp(entry.timestampMs)} · ${entry.toolName} · ${entry.host}",
            style = MaterialTheme.typography.bodySmall.copy(
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp
            ),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = entry.status.label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = tint
        )
    }
}
