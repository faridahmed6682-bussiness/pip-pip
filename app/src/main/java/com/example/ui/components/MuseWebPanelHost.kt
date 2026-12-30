package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.mcp.McpBridgeLogic
import com.example.mcp.McpConnectionStatus
import com.example.ui.theme.SafeGreen
import com.example.ui.theme.ShieldRed
import com.example.ui.theme.WarningAmber
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoView

/**
 * Isolated embedded Muse Web login/chat panel hosted inside the Pip Pip Agent Panel.
 *
 * Uses a dedicated GeckoSession inside the existing GeckoRuntime (never added to `uiState.tabs`),
 * so MCP browser tools always target the user's main Pip Pip tabs behind the panel and never
 * touch Muse's own login or chat DOM.
 */
@Composable
fun MuseWebPanelHost(
    session: GeckoSession?,
    museWebUrl: String,
    mcpStatus: McpConnectionStatus,
    onEnsureSession: () -> Unit,
    onSleepSession: () -> Unit,
    onUpdateMuseUrl: (String) -> Unit,
    onOpenMcpBridge: () -> Unit,
    onOpenDispatchDialog: () -> Unit,
    onEnterSystemPip: (() -> Unit)? = null,
    renderRecoveryKey: Int = 0,
    modifier: Modifier = Modifier
) {
    var showUrlDialog by remember { mutableStateOf(false) }
    var canGoBack by remember(session) { mutableStateOf(false) }
    var isLoading by remember(session) { mutableStateOf(false) }
    var progress by remember(session) { mutableIntStateOf(0) }
    var currentHost by remember(session, museWebUrl) {
        mutableStateOf(McpBridgeLogic.extractHostLabel(museWebUrl))
    }

    // Lazily attach navigation & progress delegates when session is created.
    DisposableEffect(session) {
        if (session != null) {
            runCatching { session.setActive(true) }
            session.navigationDelegate = object : GeckoSession.NavigationDelegate {
                override fun onLocationChange(
                    s: GeckoSession,
                    url: String?,
                    perms: MutableList<GeckoSession.PermissionDelegate.ContentPermission>,
                    hasUserGesture: Boolean
                ) {
                    if (!url.isNullOrBlank()) {
                        currentHost = McpBridgeLogic.extractHostLabel(url)
                    }
                }

                override fun onCanGoBack(s: GeckoSession, back: Boolean) {
                    canGoBack = back
                }

                override fun onLoadRequest(
                    s: GeckoSession,
                    request: GeckoSession.NavigationDelegate.LoadRequest
                ): GeckoResult<AllowOrDeny> {
                    val uri = request.uri.trim()
                    val allowed = uri.startsWith("https://", ignoreCase = true) ||
                        uri.startsWith("http://", ignoreCase = true) ||
                        uri == "about:blank"
                    return GeckoResult.fromValue(if (allowed) AllowOrDeny.ALLOW else AllowOrDeny.DENY)
                }

                override fun onNewSession(
                    s: GeckoSession,
                    uri: String
                ): GeckoResult<GeckoSession>? {
                    // Keep Meta / Facebook / Instagram OAuth popups smoothly inside this panel.
                    val safe = uri.trim()
                    if (safe.startsWith("https://", ignoreCase = true) ||
                        safe.startsWith("http://", ignoreCase = true)
                    ) {
                        s.loadUri(safe)
                    }
                    return null
                }
            }
            session.progressDelegate = object : GeckoSession.ProgressDelegate {
                override fun onPageStart(s: GeckoSession, url: String) {
                    isLoading = true
                    progress = 10
                }

                override fun onProgressChange(s: GeckoSession, p: Int) {
                    progress = p.coerceIn(0, 100)
                    if (p >= 100) isLoading = false
                }

                override fun onPageStop(s: GeckoSession, success: Boolean) {
                    isLoading = false
                    progress = 100
                }
            }
        }
        onDispose {
            // Keep session alive for instant resume; sleep button / ViewModel.onCleared() destroys it.
            runCatching { session?.setActive(false) }
        }
    }

    LaunchedEffect(Unit) {
        if (session == null) {
            onEnsureSession()
        }
    }

    val statusColor = when (mcpStatus) {
        McpConnectionStatus.ONLINE -> SafeGreen
        McpConnectionStatus.CONNECTING -> MaterialTheme.colorScheme.primary
        McpConnectionStatus.PAUSED -> WarningAmber
        McpConnectionStatus.ERROR -> ShieldRed
        McpConnectionStatus.OFFLINE -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
    ) {
        // Compact Muse toolbar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = statusColor.copy(alpha = 0.14f),
                border = BorderStroke(0.6.dp, statusColor.copy(alpha = 0.5f)),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clickable(onClick = onOpenMcpBridge)
                    .testTag("muse_panel_bridge_status")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(statusColor)
                    )
                    Text(
                        text = if (mcpStatus == McpConnectionStatus.ONLINE) "MCP Live" else "MCP ${mcpStatus.label}",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = statusColor,
                        maxLines = 1
                    )
                }
            }

            Spacer(modifier = Modifier.width(6.dp))

            Text(
                text = currentHost,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )

            IconButton(
                onClick = { session?.goBack() },
                enabled = session != null && canGoBack,
                modifier = Modifier.testTag("muse_panel_back_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back in Muse",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
            IconButton(
                onClick = {
                    if (session == null) onEnsureSession() else session.reload()
                },
                modifier = Modifier.testTag("muse_panel_reload_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = "Reload Muse",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
            IconButton(
                onClick = { showUrlDialog = true },
                modifier = Modifier.testTag("muse_panel_url_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Edit,
                    contentDescription = "Change Muse URL",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(17.dp)
                )
            }
            IconButton(
                onClick = onOpenDispatchDialog,
                modifier = Modifier.testTag("muse_panel_share_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Share,
                    contentDescription = "Queue or share prompt to Muse",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(17.dp)
                )
            }
            if (onEnterSystemPip != null) {
                IconButton(
                    onClick = onEnterSystemPip,
                    modifier = Modifier.testTag("muse_panel_system_pip_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.PictureInPictureAlt,
                        contentDescription = "Enter system Picture-in-Picture",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }
            if (session != null) {
                IconButton(
                    onClick = onSleepSession,
                    modifier = Modifier.testTag("muse_panel_sleep_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.PowerSettingsNew,
                        contentDescription = "Sleep Muse tab to free RAM",
                        tint = WarningAmber,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        if (isLoading && progress in 1..99) {
            LinearProgressIndicator(
                progress = { progress / 100f },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
            )
        }

        if (session == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(20.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Muse Live is sleeping (RAM saved)",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = "Sign in to your official Muse account here to control the browser tab above via your Render MCP bridge.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    Button(
                        onClick = onEnsureSession,
                        modifier = Modifier.testTag("muse_panel_wake_button")
                    ) {
                        Text("Open Muse Live")
                    }
                }
            }
        } else {
            val viewHolder = remember { arrayOfNulls<GeckoView>(1) }
            val lastRecoveryKey = remember(session) { intArrayOf(renderRecoveryKey) }
            DisposableEffect(session) {
                onDispose {
                    runCatching { viewHolder[0]?.releaseSession() }
                    viewHolder[0] = null
                }
            }
            AndroidView(
                factory = { ctx ->
                    GeckoView(ctx).also { gv ->
                        viewHolder[0] = gv
                        // TextureView avoids black SurfaceView frames during PiP resize & sheet layering.
                        runCatching { gv.setViewBackend(GeckoView.BACKEND_TEXTURE_VIEW) }
                        if (gv.session !== session) {
                            runCatching {
                                gv.releaseSession()
                                session.setActive(true)
                                gv.setSession(session)
                            }
                        }
                    }
                },
                update = { gv ->
                    viewHolder[0] = gv
                    val needsRecover = lastRecoveryKey[0] != renderRecoveryKey
                    if (gv.session !== session || needsRecover) {
                        lastRecoveryKey[0] = renderRecoveryKey
                        runCatching {
                            gv.releaseSession()
                            session.setActive(true)
                            gv.setSession(session)
                            gv.requestLayout()
                            gv.invalidate()
                        }
                    }
                },
                onRelease = { gv ->
                    runCatching { gv.releaseSession() }
                    if (viewHolder[0] === gv) viewHolder[0] = null
                },
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("muse_panel_geckoview")
            )
        }
    }

    if (showUrlDialog) {
        var draftUrl by remember(museWebUrl) { mutableStateOf(museWebUrl) }
        AlertDialog(
            onDismissRequest = { showUrlDialog = false },
            title = { Text("Muse Web Portal URL") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Use your official Muse web login URL (HTTPS only). Cookies persist locally inside Pip Pip.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = draftUrl,
                        onValueChange = { draftUrl = it },
                        label = { Text("URL") },
                        placeholder = { Text("https://muse.ai") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("muse_url_input")
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { draftUrl = "https://muse.ai" }) {
                            Text("muse.ai")
                        }
                        TextButton(onClick = { draftUrl = "https://www.meta.ai" }) {
                            Text("meta.ai")
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val normalized = McpBridgeLogic.normalizeMuseWebUrl(draftUrl)
                        onUpdateMuseUrl(normalized)
                        session?.loadUri(normalized)
                        showUrlDialog = false
                    },
                    modifier = Modifier.testTag("muse_url_save_button")
                ) {
                    Text("Save & Load")
                }
            },
            dismissButton = {
                TextButton(onClick = { showUrlDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}
