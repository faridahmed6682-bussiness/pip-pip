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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.BrowserTab
import com.example.data.InternalUrls
import com.example.mcp.McpBridgeLogic
import com.example.mcp.McpConnectionStatus
import com.example.ui.theme.MintGreen
import com.example.ui.theme.SafeGreen
import com.example.ui.theme.WarningAmber
import kotlin.math.roundToInt

/**
 * In-app "Reverse PiP" floating mini browser card shown when Pip Pip Agent or Muse Live
 * is in Fullscreen mode. Displays the live main browser host, title, loading progress,
 * and MCP connection state, and switches straight back to the browser in one tap.
 */
@Composable
fun FloatingBrowserPipCard(
    tab: BrowserTab,
    mcpStatus: McpConnectionStatus,
    onSwitchToBrowser: () -> Unit,
    modifier: Modifier = Modifier
) {
    val pulseTransition = rememberInfiniteTransition(label = "browser_pip_pulse")
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(720), RepeatMode.Reverse),
        label = "browser_pip_alpha"
    )

    val hostLabel = remember(tab.url) {
        when {
            tab.url == InternalUrls.NEW_TAB -> "New tab"
            InternalUrls.isInternal(tab.url) -> tab.title.ifBlank { "Pip Pip" }
            else -> McpBridgeLogic.extractHostLabel(tab.url)
        }
    }
    val statusColor = when {
        tab.isLoading -> MaterialTheme.colorScheme.primary
        mcpStatus == McpConnectionStatus.ONLINE -> MintGreen
        mcpStatus == McpConnectionStatus.PAUSED -> WarningAmber
        else -> MaterialTheme.colorScheme.primary
    }

    BoxWithConstraints(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopEnd
    ) {
        val density = LocalDensity.current
        val maxDragLeftPx = with(density) { (maxWidth - 208.dp).coerceAtLeast(48.dp).toPx() }
        val maxDragDownPx = with(density) { (maxHeight - 160.dp).coerceAtLeast(80.dp).toPx() }
        var offsetX by remember { mutableFloatStateOf(0f) }
        var offsetY by remember { mutableFloatStateOf(0f) }

        val borderBrush = Brush.horizontalGradient(
            listOf(
                statusColor.copy(alpha = 0.85f),
                MaterialTheme.colorScheme.outlineVariant
            )
        )

        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
            tonalElevation = 10.dp,
            shadowElevation = 14.dp,
            border = BorderStroke(1.1.dp, borderBrush),
            modifier = Modifier
                .padding(top = 98.dp, end = 12.dp)
                .widthIn(min = 160.dp, max = 216.dp)
                .offset { IntOffset(offsetX.roundToInt(), offsetY.roundToInt()) }
                .pointerInput(maxDragLeftPx, maxDragDownPx) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        offsetX = (offsetX + dragAmount.x).coerceIn(-maxDragLeftPx, 0f)
                        offsetY = (offsetY + dragAmount.y).coerceIn(0f, maxDragDownPx)
                    }
                }
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(18.dp))
                .clickable(onClick = onSwitchToBrowser)
                .testTag("floating_browser_pip_card")
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(statusColor.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Language,
                            contentDescription = "Switch back to browser",
                            tint = statusColor,
                            modifier = Modifier.size(16.dp)
                        )
                        if (tab.isLoading || mcpStatus == McpConnectionStatus.ONLINE) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(
                                        (if (tab.isLoading) SafeGreen else MintGreen)
                                            .copy(alpha = pulseAlpha)
                                    )
                            )
                        }
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = hostLabel,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (mcpStatus == McpConnectionStatus.ONLINE || mcpStatus == McpConnectionStatus.PAUSED) {
                                Text(
                                    text = "MCP",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 9.sp
                                    ),
                                    color = if (mcpStatus == McpConnectionStatus.ONLINE) MintGreen else WarningAmber
                                )
                            }
                        }
                        Text(
                            text = if (tab.isLoading) "Loading ${tab.progress}%" else tab.title.ifBlank { "Tap to view browser" },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Icon(
                        imageVector = Icons.Default.OpenInFull,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp)
                    )
                }

                if (tab.isLoading) {
                    LinearProgressIndicator(
                        progress = { (tab.progress / 100f).coerceIn(0.08f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.dp),
                        color = statusColor,
                        trackColor = MaterialTheme.colorScheme.surfaceContainer
                    )
                }
            }
        }
    }
}
