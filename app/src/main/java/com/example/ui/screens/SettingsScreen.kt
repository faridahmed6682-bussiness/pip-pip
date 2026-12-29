package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.BrowserSettings
import com.example.data.DohMode
import com.example.data.DohProvider
import com.example.data.InternalUrls
import com.example.data.MascotAnimationMode
import com.example.data.SearchEngine
import com.example.data.ThemeMode
import com.example.data.WebRtcPolicy
import com.example.ui.components.PipPipLogo

@Composable
fun SettingsScreen(
    settings: BrowserSettings,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetSearchEngine: (SearchEngine) -> Unit,
    onSetWebRtcPolicy: (WebRtcPolicy) -> Unit,
    onSetDohMode: (DohMode) -> Unit = {},
    onSetDohUri: (String) -> Unit = {},
    onSetEnhancedDarkMode: (Boolean) -> Unit,
    onSetBottomToolbar: (Boolean) -> Unit,
    onSetExternalDownloadManager: (Boolean) -> Unit,
    onSetBlockThirdPartyCookies: (Boolean) -> Unit,
    onSetDoNotTrack: (Boolean) -> Unit,
    onSetHttpsOnly: (Boolean) -> Unit,
    onSetJavaScriptEnabled: (Boolean) -> Unit,
    onSetJavaScriptOptimizer: (Boolean) -> Unit,
    onSetPinExtensionsButton: (Boolean) -> Unit,
    onClearAllBrowsingData: () -> Unit,
    onNavigate: (String) -> Unit,
    onSetMascotAnimationMode: (MascotAnimationMode) -> Unit = {},
    onSetBlockPopups: (Boolean) -> Unit = {},
    onSetAutoResumeAfterHandover: (Boolean) -> Unit = {},
    onAddAgentBlockedDomain: (String) -> Unit = {},
    onRemoveAgentBlockedDomain: (String) -> Unit = {},
    aiKeyCount: Int = 0,
    aiRoutingLabel: String = "Auto (By Task)",
    autofillFieldCount: Int = 0,
    mcpStatusLabel: String = "Offline",
    modifier: Modifier = Modifier
) {
    var showWebRtcDialog by remember { mutableStateOf(false) }
    var showDohDialog by remember { mutableStateOf(false) }
    var showSearchDialog by remember { mutableStateOf(false) }
    var showThemeDialog by remember { mutableStateOf(false) }
    var showMascotDialog by remember { mutableStateOf(false) }
    var showClearConfirm by remember { mutableStateOf(false) }
    var showAgentBlocklistDialog by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Settings, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.settings_title), style = MaterialTheme.typography.headlineSmall)
                }
            }

            // AI Agent & BYOK Providers
            item {
                SettingsSection(title = "AI agent & fallback") {
                    ClickableSettingRow(
                        title = "AI Providers & API Keys",
                        subtitle = "$aiKeyCount/3 keys saved • $aiRoutingLabel — Gemini 3.5 Flash Lite, Hydrogen, Helium, Groq & OpenRouter free fallback.",
                        onClick = { onNavigate(InternalUrls.AI_PROVIDERS) },
                        tag = "settings_ai_providers"
                    )
                    HorizontalDivider()
                    ClickableSettingRow(
                        title = "Autofill Profile Vault",
                        subtitle = if (autofillFieldCount > 0) {
                            "$autofillFieldCount non-sensitive fields encrypted on-device for registration & job forms."
                        } else {
                            "Save name, email, phone & bio (AES-GCM encrypted; never passwords/cards)."
                        },
                        onClick = { onNavigate(InternalUrls.AUTOFILL) },
                        tag = "settings_autofill_profile"
                    )
                    HorizontalDivider()
                    ToggleSettingRow(
                        title = "Auto-resume after handover",
                        subtitle = "Automatically hand back control to the agent once login/CAPTCHA completion is detected.",
                        checked = settings.autoResumeAfterHandover,
                        onCheckedChange = onSetAutoResumeAfterHandover
                    )
                    HorizontalDivider()
                    ClickableSettingRow(
                        title = "Never Run Agent Here",
                        subtitle = if (settings.agentBlockedDomains.isEmpty()) {
                            "Block banking or private domains where the agent must never run."
                        } else {
                            "${settings.agentBlockedDomains.size} domain(s) blocked: ${settings.agentBlockedDomains.take(3).joinToString(", ")}"
                        },
                        onClick = { showAgentBlocklistDialog = true },
                        tag = "settings_agent_blocklist"
                    )
                    HorizontalDivider()
                    ClickableSettingRow(
                        title = "Remote MCP Bridge Control",
                        subtitle = "Status: $mcpStatusLabel — Pair a FastMCP or mcp-kotlin-sdk server over wss:// with approvals & local vault masking.",
                        onClick = { onNavigate(InternalUrls.MCP_BRIDGE) },
                        tag = "settings_mcp_bridge"
                    )
                }
            }

            // Privacy & Security (incl. WebRTC IP Policy from README.md)
            item {
                SettingsSection(title = "Privacy and security") {
                    ClickableSettingRow(
                        title = "WebRTC IP policy",
                        subtitle = "${settings.webRtcPolicy.label} — ${settings.webRtcPolicy.description}",
                        onClick = { showWebRtcDialog = true },
                        tag = "settings_webrtc_policy"
                    )
                    HorizontalDivider()
                    ClickableSettingRow(
                        title = "DNS-over-HTTPS (DoH)",
                        subtitle = "${settings.dohMode.label} — ${DohProvider.entries.firstOrNull { it.uri == settings.dohUri }?.label ?: "Custom"}",
                        onClick = { showDohDialog = true },
                        tag = "settings_doh_policy"
                    )
                    HorizontalDivider()
                    ClickableSettingRow(
                        title = "DNS-over-HTTPS (DoH)",
                        subtitle = "${settings.dohMode.label} — ${DohProvider.entries.firstOrNull { it.uri == settings.dohUri }?.label ?: "Custom"}",
                        onClick = { showDohDialog = true },
                        tag = "settings_doh_policy"
                    )
                    HorizontalDivider()
                    ToggleSettingRow(
                        title = "Block third-party cookies",
                        subtitle = "Isolate cross-site cookies with Total Cookie Protection.",
                        checked = settings.blockThirdPartyCookies,
                        onCheckedChange = onSetBlockThirdPartyCookies
                    )
                    HorizontalDivider()
                    ToggleSettingRow(
                        title = "Send Do Not Track",
                        subtitle = "Advertises DNT preference to websites.",
                        checked = settings.doNotTrack,
                        onCheckedChange = onSetDoNotTrack
                    )
                    HorizontalDivider()
                    ToggleSettingRow(
                        title = "HTTPS-Only mode",
                        subtitle = "Enforces encrypted HTTPS connections across GeckoView and typed domains.",
                        checked = settings.httpsOnly,
                        onCheckedChange = onSetHttpsOnly
                    )
                    HorizontalDivider()
                    ToggleSettingRow(
                        title = "Block pop-ups",
                        subtitle = "Prevents sites from automatically opening unwanted popup tabs.",
                        checked = settings.blockPopups,
                        onCheckedChange = onSetBlockPopups
                    )
                    HorizontalDivider()
                    ToggleSettingRow(
                        title = "JavaScript",
                        subtitle = "Allow websites to execute JavaScript.",
                        checked = settings.javaScriptEnabled,
                        onCheckedChange = onSetJavaScriptEnabled
                    )
                    HorizontalDivider()
                    ToggleSettingRow(
                        title = "JavaScript optimizer",
                        subtitle = "Controls high-speed JS optimization preference.",
                        checked = settings.javaScriptOptimizer,
                        onCheckedChange = onSetJavaScriptOptimizer
                    )
                    HorizontalDivider()
                    Spacer(modifier = Modifier.height(6.dp))
                    OutlinedButton(
                        onClick = { showClearConfirm = true },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier.fillMaxWidth().testTag("settings_clear_data_button")
                    ) {
                        Icon(Icons.Default.DeleteForever, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Clear browsing data")
                    }
                }
            }

            // Search engine
            item {
                SettingsSection(title = "Search engine") {
                    ClickableSettingRow(
                        title = "Default search engine",
                        subtitle = settings.searchEngine.label,
                        onClick = { showSearchDialog = true },
                        tag = "settings_search_engine"
                    )
                }
            }

            // Appearance
            item {
                SettingsSection(title = "Appearance") {
                    ClickableSettingRow(
                        title = "Theme",
                        subtitle = settings.themeMode.label,
                        onClick = { showThemeDialog = true },
                        tag = "settings_theme_mode"
                    )
                    HorizontalDivider()
                    ToggleSettingRow(
                        title = "Enhanced dark mode for websites",
                        subtitle = "Apply smart dark CSS styling to bright sites.",
                        checked = settings.enhancedDarkMode,
                        onCheckedChange = onSetEnhancedDarkMode
                    )
                    HorizontalDivider()
                    ToggleSettingRow(
                        title = "Bottom address bar",
                        subtitle = "Position the omnibox and controls at the bottom.",
                        checked = settings.bottomToolbar,
                        onCheckedChange = onSetBottomToolbar
                    )
                    HorizontalDivider()
                    ToggleSettingRow(
                        title = "Pin extensions button",
                        subtitle = "Show the extensions icon on tablet/wide toolbars.",
                        checked = settings.pinExtensionsButton,
                        onCheckedChange = onSetPinExtensionsButton
                    )
                    HorizontalDivider()
                    ClickableSettingRow(
                        title = "Mascot Animation",
                        subtitle = "${settings.mascotAnimationMode.label} — ${settings.mascotAnimationMode.description}",
                        onClick = { showMascotDialog = true },
                        tag = "settings_mascot_animation"
                    )
                }
            }

            // Downloads & Advanced
            item {
                SettingsSection(title = "Downloads & advanced") {
                    ClickableSettingRow(
                        title = "Downloads",
                        subtitle = "View completed and active downloads (chrome://downloads).",
                        onClick = { onNavigate(InternalUrls.DOWNLOADS) },
                        tag = "settings_downloads"
                    )
                    HorizontalDivider()
                    ToggleSettingRow(
                        title = "External download manager",
                        subtitle = "Hand off downloads to external Android download apps.",
                        checked = settings.externalDownloadManager,
                        onCheckedChange = onSetExternalDownloadManager
                    )
                    HorizontalDivider()
                    ClickableSettingRow(
                        title = "Chrome URLs & debug pages",
                        subtitle = "View chrome://chrome-urls, flags, Task manager & DevTools.",
                        onClick = { onNavigate(InternalUrls.CHROME_URLS) },
                        tag = "settings_chrome_urls"
                    )
                }
            }

            // About
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        PipPipLogo(size = 44.dp)
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text("Pip Pip v1.0.0", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Licensed under GPL-2.0. Built on open-source Chromium & Vanadium foundations with credit to Titanium Browser contributors. Your AI keys stay encrypted on-device with Android Keystore.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }

    if (showWebRtcDialog) {
        AlertDialog(
            onDismissRequest = { showWebRtcDialog = false },
            icon = { Icon(Icons.Default.Security, contentDescription = null) },
            title = { Text("WebRTC IP policy") },
            text = {
                Column {
                    WebRtcPolicy.entries.forEach { policy ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onSetWebRtcPolicy(policy)
                                    showWebRtcDialog = false
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = settings.webRtcPolicy == policy,
                                onClick = {
                                    onSetWebRtcPolicy(policy)
                                    showWebRtcDialog = false
                                }
                            )
                            Column(modifier = Modifier.padding(start = 6.dp)) {
                                Text(policy.label, style = MaterialTheme.typography.titleSmall)
                                Text(policy.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showWebRtcDialog = false }) { Text("Close") }
            }
        )
    }

    if (showDohDialog) {
        var customDohInput by remember(settings.dohUri) { mutableStateOf(settings.dohUri) }
        AlertDialog(
            onDismissRequest = { showDohDialog = false },
            icon = { Icon(Icons.Default.Security, contentDescription = null) },
            title = { Text("DNS-over-HTTPS (DoH)") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    DohMode.entries.forEach { mode ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSetDohMode(mode) }
                                .padding(vertical = 4.dp)
                                .testTag("settings_doh_mode_${mode.name.lowercase()}"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = settings.dohMode == mode,
                                onClick = { onSetDohMode(mode) }
                            )
                            Column(modifier = Modifier.padding(start = 6.dp)) {
                                Text(mode.label, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    mode.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    if (settings.dohMode != DohMode.OFF) {
                        HorizontalDivider()
                        Text("Resolver preset", style = MaterialTheme.typography.labelLarge)
                        DohProvider.entries.forEach { provider ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        customDohInput = provider.uri
                                        onSetDohUri(provider.uri)
                                    }
                                    .padding(vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = settings.dohUri == provider.uri,
                                    onClick = {
                                        customDohInput = provider.uri
                                        onSetDohUri(provider.uri)
                                    }
                                )
                                Text(provider.label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 6.dp))
                            }
                        }
                        OutlinedTextField(
                            value = customDohInput,
                            onValueChange = { customDohInput = it },
                            label = { Text("Custom DoH HTTPS URL") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("settings_doh_uri_input")
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (settings.dohMode != DohMode.OFF && customDohInput.trim() != settings.dohUri) {
                            onSetDohUri(customDohInput)
                        }
                        showDohDialog = false
                    }
                ) { Text("Done") }
            }
        )
    }

    if (showDohDialog) {
        var customDohInput by remember(settings.dohUri) { mutableStateOf(settings.dohUri) }
        AlertDialog(
            onDismissRequest = { showDohDialog = false },
            icon = { Icon(Icons.Default.Security, contentDescription = null) },
            title = { Text("DNS-over-HTTPS (DoH)") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    DohMode.entries.forEach { mode ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSetDohMode(mode) }
                                .padding(vertical = 4.dp)
                                .testTag("settings_doh_mode_${mode.name.lowercase()}"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = settings.dohMode == mode,
                                onClick = { onSetDohMode(mode) }
                            )
                            Column(modifier = Modifier.padding(start = 6.dp)) {
                                Text(mode.label, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    mode.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    if (settings.dohMode != DohMode.OFF) {
                        HorizontalDivider()
                        Text("Resolver preset", style = MaterialTheme.typography.labelLarge)
                        DohProvider.entries.forEach { provider ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        customDohInput = provider.uri
                                        onSetDohUri(provider.uri)
                                    }
                                    .padding(vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = settings.dohUri == provider.uri,
                                    onClick = {
                                        customDohInput = provider.uri
                                        onSetDohUri(provider.uri)
                                    }
                                )
                                Text(provider.label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 6.dp))
                            }
                        }
                        OutlinedTextField(
                            value = customDohInput,
                            onValueChange = { customDohInput = it },
                            label = { Text("Custom DoH HTTPS URL") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("settings_doh_uri_input")
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (settings.dohMode != DohMode.OFF && customDohInput.trim() != settings.dohUri) {
                            onSetDohUri(customDohInput)
                        }
                        showDohDialog = false
                    }
                ) { Text("Done") }
            }
        )
    }

    if (showSearchDialog) {
        AlertDialog(
            onDismissRequest = { showSearchDialog = false },
            title = { Text("Search engine") },
            text = {
                Column {
                    SearchEngine.entries.forEach { engine ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clickable {
                                    onSetSearchEngine(engine)
                                    showSearchDialog = false
                                }
                                .padding(vertical = 4.dp)
                                .testTag("settings_search_engine_${engine.name.lowercase()}"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = settings.searchEngine == engine,
                                onClick = {
                                    onSetSearchEngine(engine)
                                    showSearchDialog = false
                                }
                            )
                            Column(modifier = Modifier.padding(start = 8.dp)) {
                                Text(engine.label, style = MaterialTheme.typography.bodyLarge)
                                if (engine == SearchEngine.GOOGLE) {
                                    Text(
                                        "Default",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSearchDialog = false }) { Text("Close") }
            }
        )
    }

    if (showThemeDialog) {
        AlertDialog(
            onDismissRequest = { showThemeDialog = false },
            title = { Text("Theme") },
            text = {
                Column {
                    ThemeMode.entries.forEach { mode ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onSetThemeMode(mode)
                                    showThemeDialog = false
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = settings.themeMode == mode,
                                onClick = {
                                    onSetThemeMode(mode)
                                    showThemeDialog = false
                                }
                            )
                            Text(mode.label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 8.dp))
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showThemeDialog = false }) { Text("Close") }
            }
        )
    }

    if (showMascotDialog) {
        AlertDialog(
            onDismissRequest = { showMascotDialog = false },
            title = { Text("Mascot Animation") },
            text = {
                Column {
                    MascotAnimationMode.entries.forEach { mode ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clickable {
                                    onSetMascotAnimationMode(mode)
                                    showMascotDialog = false
                                }
                                .padding(vertical = 6.dp)
                                .testTag("settings_mascot_${mode.name.lowercase()}"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = settings.mascotAnimationMode == mode,
                                onClick = {
                                    onSetMascotAnimationMode(mode)
                                    showMascotDialog = false
                                }
                            )
                            Column(modifier = Modifier.padding(start = 6.dp)) {
                                Text(mode.label, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    mode.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showMascotDialog = false }) { Text("Close") }
            }
        )
    }

    if (showAgentBlocklistDialog) {
        AgentBlocklistDialog(
            blockedDomains = settings.agentBlockedDomains,
            onAdd = onAddAgentBlockedDomain,
            onRemove = onRemoveAgentBlockedDomain,
            onDismiss = { showAgentBlocklistDialog = false }
        )
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text("Clear browsing data?") },
            text = { Text("This deletes browsing history, cookies, cached files, form data, and site storage.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearConfirm = false
                        onClearAllBrowsingData()
                    }
                ) { Text("Clear", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun SettingsSection(
    title: String,
    content: @Composable () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary
            )
            content()
        }
    }
}

@Composable
private fun ClickableSettingRow(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    tag: String
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp)
            .testTag(tag)
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ToggleSettingRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
internal fun AgentBlocklistDialog(
    blockedDomains: Set<String>,
    onAdd: (String) -> Unit,
    onRemove: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var domainInput by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.Security, contentDescription = null) },
        title = { Text("Never Run Agent Here") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "The agent refuses to start, act, or navigate on any domain listed below (subdomains included).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedTextField(
                        value = domainInput,
                        onValueChange = { domainInput = it },
                        label = { Text("Domain (e.g. bank.com)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("blocklist_domain_input")
                    )
                    Button(
                        onClick = {
                            onAdd(domainInput)
                            domainInput = ""
                        },
                        enabled = domainInput.contains('.'),
                        modifier = Modifier.testTag("blocklist_add_button")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "Add blocked domain", modifier = Modifier.size(18.dp))
                    }
                }
                if (blockedDomains.isEmpty()) {
                    Text(
                        "No domains blocked yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 180.dp)) {
                        items(blockedDomains.sorted().size) { idx ->
                            val host = blockedDomains.sorted()[idx]
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(host, style = MaterialTheme.typography.bodyMedium)
                                IconButton(
                                    onClick = { onRemove(host) },
                                    modifier = Modifier.testTag("blocklist_remove_$host")
                                ) {
                                    Icon(
                                        Icons.Default.Close,
                                        contentDescription = "Remove $host",
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done") }
        }
    )
}
