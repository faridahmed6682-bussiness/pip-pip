package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mcp.McpActivityStatus
import com.example.mcp.McpBridgeUiState
import com.example.mcp.McpConnectionStatus
import com.example.ui.theme.MintGreen
import com.example.ui.theme.ShieldRed
import com.example.ui.theme.WarningAmber

/**
 * Compact live Remote MCP Bridge overlay anchored at the bottom of the browser viewport
 * whenever a remote server is paired/active or waiting on a write-action approval.
 */
@Composable
fun McpLiveOverlay(
    bridgeState: McpBridgeUiState,
    onTogglePause: () -> Unit,
    onTakeControl: () -> Unit,
    onApprove: () -> Unit,
    onDeny: () -> Unit,
    onOpenSettings: () -> Unit,
    onEnterPip: (() -> Unit)? = null,
    onMinimize: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val visible = bridgeState.isActive && bridgeState.showLiveOverlay
    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically { it } + fadeIn(),
        exit = slideOutVertically { it } + fadeOut(),
        modifier = modifier
    ) {
        val dotColor = when (bridgeState.status) {
            McpConnectionStatus.ONLINE -> MintGreen
            McpConnectionStatus.PAUSED -> WarningAmber
            McpConnectionStatus.CONNECTING -> MaterialTheme.colorScheme.primary
            McpConnectionStatus.ERROR -> ShieldRed
            McpConnectionStatus.OFFLINE -> MaterialTheme.colorScheme.onSurfaceVariant
        }
        val statusText = when (bridgeState.status) {
            McpConnectionStatus.ONLINE -> "Connected"
            McpConnectionStatus.PAUSED -> "Paused"
            McpConnectionStatus.CONNECTING -> "Connecting…"
            McpConnectionStatus.ERROR -> "Error"
            McpConnectionStatus.OFFLINE -> "Offline"
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
                tonalElevation = 8.dp,
                shadowElevation = 10.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        width = 1.dp,
                        color = if (bridgeState.pendingApproval != null) {
                            WarningAmber.copy(alpha = 0.65f)
                        } else {
                            MaterialTheme.colorScheme.outlineVariant
                        },
                        shape = RoundedCornerShape(22.dp)
                    )
                    .testTag("mcp_live_overlay")
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Drag handle visual cue
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .width(34.dp)
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(MaterialTheme.colorScheme.outlineVariant)
                    )

                    // Header row: title + status dot on the left, PiP + close icons on the right
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Column(
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = "Pip Pip · Remote Bridge",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(dotColor)
                                )
                                Text(
                                    text = statusText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = dotColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        if (onEnterPip != null) {
                            IconButton(
                                onClick = onEnterPip,
                                modifier = Modifier.testTag("mcp_overlay_pip_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PictureInPictureAlt,
                                    contentDescription = "Enter system Picture-in-Picture",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        IconButton(
                            onClick = onMinimize,
                            modifier = Modifier.testTag("mcp_overlay_minimize_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Minimize remote bridge overlay",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    // Action row: Pause/Resume and Take Control with full readable width
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onTogglePause,
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("mcp_overlay_pause_button")
                        ) {
                            Text(
                                text = if (bridgeState.status == McpConnectionStatus.PAUSED) "Resume" else "Pause",
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1
                            )
                        }

                        Button(
                            onClick = onTakeControl,
                            shape = RoundedCornerShape(999.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("mcp_overlay_take_control_button")
                        ) {
                            Text(
                                text = "Take Control",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                maxLines = 1
                            )
                        }
                    }

                    // Vault protection chip
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier.border(
                                1.dp,
                                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                                RoundedCornerShape(999.dp)
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Lock,
                                    contentDescription = null,
                                    tint = if (bridgeState.config.vaultMaskingEnabled) MintGreen else WarningAmber,
                                    modifier = Modifier.size(12.dp)
                                )
                                Text(
                                    text = if (bridgeState.config.vaultMaskingEnabled) {
                                        "Vault Protected · Local Session"
                                    } else {
                                        "Vault Masking Off"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        androidx.compose.material3.TextButton(
                            onClick = onOpenSettings,
                            modifier = Modifier.testTag("mcp_overlay_settings_button")
                        ) {
                            Text(
                                text = "Controls",
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }

                    // Inline Write Action Confirmation Card
                    val approval = bridgeState.pendingApproval
                    if (approval != null) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(
                                    1.dp,
                                    WarningAmber.copy(alpha = 0.5f),
                                    RoundedCornerShape(16.dp)
                                )
                                .testTag("mcp_approval_card")
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Confirm Write Action",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = approval.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = onDeny,
                                        shape = RoundedCornerShape(999.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("mcp_approval_deny_button")
                                    ) {
                                        Text("Deny")
                                    }
                                    Button(
                                        onClick = onApprove,
                                        shape = RoundedCornerShape(999.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = MintGreen,
                                            contentColor = Color(0xFF062016)
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("mcp_approval_approve_button")
                                    ) {
                                        Text("Approve", fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }
                    }

                    // Last 2 mono log lines
                    val recent = bridgeState.activityLog.take(2)
                    if (recent.isNotEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.background.copy(alpha = 0.7f))
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            recent.forEach { entry ->
                                val prefix = when (entry.status) {
                                    McpActivityStatus.OK -> "✓"
                                    McpActivityStatus.WAITING_APPROVAL -> "●"
                                    McpActivityStatus.DENIED, McpActivityStatus.BLOCKED -> "✕"
                                    McpActivityStatus.ERROR -> "!"
                                }
                                Text(
                                    text = "$prefix ${entry.toolName} (${entry.summary.ifBlank { entry.status.label }})",
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.sp
                                    ),
                                    color = when (entry.status) {
                                        McpActivityStatus.OK -> MaterialTheme.colorScheme.onSurfaceVariant
                                        McpActivityStatus.WAITING_APPROVAL -> WarningAmber
                                        McpActivityStatus.DENIED, McpActivityStatus.BLOCKED, McpActivityStatus.ERROR -> ShieldRed
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
