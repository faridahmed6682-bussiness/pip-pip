package com.example.ui.components

import android.app.Activity
import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.os.Build
import android.util.Rational
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.BrowserTab
import com.example.data.InternalUrls
import com.example.mcp.McpBridgeLogic
import com.example.mcp.McpBridgeUiState
import com.example.mcp.McpConnectionStatus
import com.example.ui.theme.MintGreen
import com.example.ui.theme.WarningAmber

object SystemPipSupport {
    const val ACTION_PIP_CONTROL = "com.farid.pippip.ACTION_PIP_CONTROL"
    const val EXTRA_PIP_COMMAND = "pip_command"
    const val CMD_TOGGLE_PAUSE = 1
    const val CMD_STOP = 2
    const val CMD_APPROVE = 3
    const val CMD_RELOAD = 4

    fun isPipSupported(context: Context): Boolean {
        return context.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
    }

    fun buildParams(
        context: Context,
        mcpState: McpBridgeUiState,
        activeTab: BrowserTab,
        autoEnter: Boolean,
        isMuseLive: Boolean = false,
        maxActions: Int = 3
    ): PictureInPictureParams {
        val actions = mutableListOf<RemoteAction>()
        val pendingApproval = mcpState.pendingApproval
        val limit = maxActions.coerceAtLeast(1)

        if (pendingApproval != null) {
            actions += createAction(
                context = context,
                requestCode = 101,
                command = CMD_APPROVE,
                iconRes = R.drawable.ic_pip_approve,
                title = "Approve",
                contentDescription = "Approve pending MCP action"
            )
            if (limit >= 3) {
                actions += createAction(
                    context = context,
                    requestCode = 105,
                    command = CMD_RELOAD,
                    iconRes = R.drawable.ic_pip_reload,
                    title = "Reload",
                    contentDescription = "Reload page in PiP"
                )
            }
            if (actions.size < limit) {
                actions += createAction(
                    context = context,
                    requestCode = 102,
                    command = CMD_STOP,
                    iconRes = R.drawable.ic_pip_stop,
                    title = "Stop",
                    contentDescription = "Stop MCP bridge"
                )
            }
        } else if (mcpState.status == McpConnectionStatus.ONLINE || mcpState.status == McpConnectionStatus.PAUSED) {
            val isPaused = mcpState.status == McpConnectionStatus.PAUSED
            actions += createAction(
                context = context,
                requestCode = 103,
                command = CMD_TOGGLE_PAUSE,
                iconRes = if (isPaused) R.drawable.ic_pip_resume else R.drawable.ic_pip_pause,
                title = if (isPaused) "Resume" else "Pause",
                contentDescription = if (isPaused) "Resume MCP bridge" else "Pause MCP bridge"
            )
            if (actions.size < limit) {
                actions += createAction(
                    context = context,
                    requestCode = 105,
                    command = CMD_RELOAD,
                    iconRes = R.drawable.ic_pip_reload,
                    title = "Reload",
                    contentDescription = "Reload page in PiP"
                )
            }
            if (actions.size < limit) {
                actions += createAction(
                    context = context,
                    requestCode = 104,
                    command = CMD_STOP,
                    iconRes = R.drawable.ic_pip_stop,
                    title = "Stop",
                    contentDescription = "Disconnect MCP bridge"
                )
            }
        } else {
            actions += createAction(
                context = context,
                requestCode = 105,
                command = CMD_RELOAD,
                iconRes = R.drawable.ic_pip_reload,
                title = "Reload",
                contentDescription = "Reload page in PiP"
            )
        }

        val builder = PictureInPictureParams.Builder()
            .setAspectRatio(Rational(16, 9))
            .setActions(actions.take(limit))

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            // Text-heavy web content resizes more cleanly without seamless resize distortion.
            builder.setSeamlessResizeEnabled(false)
            builder.setAutoEnterEnabled(autoEnter)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            builder.setTitle("Pip Pip")
            val subtitle = when {
                pendingApproval != null -> "Approval: ${pendingApproval.toolName}"
                isMuseLive && mcpState.status == McpConnectionStatus.ONLINE -> "Muse · MCP Live"
                isMuseLive -> "Muse Live"
                mcpState.status == McpConnectionStatus.ONLINE -> "MCP Live"
                mcpState.status == McpConnectionStatus.PAUSED -> "MCP Paused"
                !InternalUrls.isInternal(activeTab.url) -> McpBridgeLogic.extractHostLabel(activeTab.url)
                else -> "Live Browser"
            }
            builder.setSubtitle(subtitle)
        }

        return builder.build()
    }

    fun tryEnterPip(
        activity: Activity,
        mcpState: McpBridgeUiState,
        activeTab: BrowserTab,
        autoEnter: Boolean,
        isMuseLive: Boolean = false,
        maxActions: Int = activity.maxNumPictureInPictureActions
    ): Boolean {
        if (!isPipSupported(activity)) return false
        return runCatching {
            val params = buildParams(
                context = activity,
                mcpState = mcpState,
                activeTab = activeTab,
                autoEnter = autoEnter,
                isMuseLive = isMuseLive,
                maxActions = maxActions
            )
            activity.enterPictureInPictureMode(params)
        }.getOrDefault(false)
    }

    private fun createAction(
        context: Context,
        requestCode: Int,
        command: Int,
        iconRes: Int,
        title: String,
        contentDescription: String
    ): RemoteAction {
        val intent = Intent(ACTION_PIP_CONTROL).apply {
            setPackage(context.packageName)
            putExtra(EXTRA_PIP_COMMAND, command)
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return RemoteAction(
            Icon.createWithResource(context, iconRes),
            title,
            contentDescription,
            pendingIntent
        )
    }
}

/**
 * Minimal overlay rendered inside the Android System PiP window so the user can monitor
 * live page changes, MCP status, or pending write approvals while using external apps.
 */
@Composable
fun SystemPipStatusOverlay(
    tab: BrowserTab,
    mcpState: McpBridgeUiState,
    modifier: Modifier = Modifier
) {
    val pending = mcpState.pendingApproval
    val dotColor = when {
        pending != null -> WarningAmber
        mcpState.status == McpConnectionStatus.ONLINE -> MintGreen
        mcpState.status == McpConnectionStatus.PAUSED -> WarningAmber
        else -> MaterialTheme.colorScheme.primary
    }
    val statusText = when {
        pending != null -> "Approve: ${pending.toolName}"
        mcpState.status == McpConnectionStatus.ONLINE -> "MCP Live"
        mcpState.status == McpConnectionStatus.PAUSED -> "MCP Paused"
        else -> ""
    }
    val hostLabel = when {
        tab.url == InternalUrls.NEW_TAB -> "Pip Pip"
        InternalUrls.isInternal(tab.url) -> tab.title.ifBlank { "Pip Pip" }
        else -> McpBridgeLogic.extractHostLabel(tab.url)
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = Color(0xCC0D111A),
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(dotColor)
                    )
                    Text(
                        text = if (statusText.isNotEmpty()) "$statusText · $hostLabel" else hostLabel,
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (tab.isLoading) {
                LinearProgressIndicator(
                    progress = { (tab.progress / 100f).coerceIn(0.08f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp),
                    color = dotColor,
                    trackColor = Color(0x55000000)
                )
            }
        }
    }
}
