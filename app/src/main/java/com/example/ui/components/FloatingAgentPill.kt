package com.example.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.filled.Close
import com.example.agent.AgentSafetyGuard
import com.example.agent.BgAgentTabProgress
import com.example.mcp.McpConnectionStatus
import com.example.ui.theme.MintGreen
import com.example.ui.theme.SafeGreen
import com.example.ui.theme.ShieldRed
import com.example.ui.theme.WarningAmber
import kotlin.math.roundToInt

/**
 * Draggable in-app PiP Floating Agent Mini Pill.
 * Leaves >92% of the webpage unobstructed while keeping status, Expand, Hand Back, and Stop
 * one tap away anywhere on the screen.
 */
@Composable
fun FloatingAgentPill(
    isRunning: Boolean,
    currentStep: Int,
    captchaHandover: Boolean,
    handoverReadyToResume: Boolean,
    bgAgentTabs: List<BgAgentTabProgress>,
    museLiveActive: Boolean = false,
    mcpStatus: McpConnectionStatus = McpConnectionStatus.OFFLINE,
    onExpand: () -> Unit,
    onHandBack: () -> Unit,
    onStop: () -> Unit,
    onDismiss: () -> Unit = onStop,
    modifier: Modifier = Modifier
) {
    val pulseTransition = rememberInfiniteTransition(label = "pip_pill_pulse")
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 0.42f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(720), RepeatMode.Reverse),
        label = "pip_pill_alpha"
    )

    val isAgentActive = isRunning || captchaHandover || bgAgentTabs.isNotEmpty()
    val statusColor = when {
        captchaHandover && handoverReadyToResume -> SafeGreen
        captchaHandover -> WarningAmber
        isRunning -> SafeGreen
        mcpStatus == McpConnectionStatus.ONLINE -> MintGreen
        mcpStatus == McpConnectionStatus.PAUSED -> WarningAmber
        museLiveActive -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.primary
    }

    val statusLabel = when {
        captchaHandover && handoverReadyToResume -> "কাজ শেষ • Hand Back"
        captchaHandover -> "আপনার পালা"
        bgAgentTabs.isNotEmpty() -> {
            val done = bgAgentTabs.count { it.status == BgAgentTabProgress.Status.DONE }
            "Tabs $done/${bgAgentTabs.size}"
        }
        isRunning -> "Agent $currentStep/${AgentSafetyGuard.MAX_AGENT_STEPS}"
        mcpStatus == McpConnectionStatus.ONLINE -> "Muse • Live"
        mcpStatus == McpConnectionStatus.PAUSED -> "Muse • Paused"
        else -> "Muse Live"
    }

    BoxWithConstraints(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.BottomEnd
    ) {
        val density = LocalDensity.current
        val maxDragLeftPx = with(density) { (maxWidth - 220.dp).coerceAtLeast(48.dp).toPx() }
        val maxDragUpPx = with(density) { (maxHeight - 110.dp).coerceAtLeast(80.dp).toPx() }
        var offsetX by remember { mutableFloatStateOf(0f) }
        var offsetY by remember { mutableFloatStateOf(0f) }

        val borderBrush = Brush.horizontalGradient(
            listOf(
                statusColor.copy(alpha = 0.85f),
                MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
            )
        )

        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
            tonalElevation = 10.dp,
            shadowElevation = 14.dp,
            border = BorderStroke(1.2.dp, borderBrush),
            modifier = Modifier
                .padding(end = 12.dp, bottom = 14.dp)
                .offset { IntOffset(offsetX.roundToInt(), offsetY.roundToInt()) }
                .pointerInput(maxDragLeftPx, maxDragUpPx) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        offsetX = (offsetX + dragAmount.x).coerceIn(-maxDragLeftPx, 0f)
                        offsetY = (offsetY + dragAmount.y).coerceIn(-maxDragUpPx, 0f)
                    }
                }
                .testTag("floating_agent_pill")
        ) {
            Row(
                modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                // Tap status chip/emblem to expand full Agent panel
                Row(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(20.dp))
                        .clickable(onClick = onExpand)
                        .padding(horizontal = 6.dp, vertical = 6.dp)
                        .testTag("pip_pill_expand_button"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(statusColor.copy(alpha = if (isRunning || captchaHandover) pulseAlpha else 1f))
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Icon(
                        imageVector = when {
                            captchaHandover && handoverReadyToResume -> Icons.Default.CheckCircle
                            captchaHandover -> Icons.Default.PanTool
                            else -> Icons.Default.AutoAwesome
                        },
                        contentDescription = "Expand Pip Pip Agent",
                        tint = statusColor,
                        modifier = Modifier
                            .size(16.dp)
                            .alpha(if (isRunning) pulseAlpha else 1f)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = statusLabel,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(
                        imageVector = Icons.Default.OpenInFull,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(13.dp)
                    )
                }

                if (captchaHandover) {
                    Button(
                        onClick = onHandBack,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = statusColor,
                            contentColor = Color.Black
                        ),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("pip_pill_handback_button")
                    ) {
                        Text(
                            text = "Hand Back",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            maxLines = 1
                        )
                    }
                }

                if (isAgentActive) {
                    IconButton(
                        onClick = onStop,
                        modifier = Modifier.testTag("pip_pill_stop_button")
                    ) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(ShieldRed.copy(alpha = 0.92f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Stop,
                                contentDescription = "Stop Agent",
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                } else {
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("pip_pill_dismiss_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Hide Muse mini pill",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}
