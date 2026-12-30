package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Update
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.BrowserExtension
import com.example.data.BrowserSettings
import com.example.data.ExtensionStoreUrls
import com.example.data.InternalUrls
import com.example.ui.components.ShieldBadgeIcon

@Composable
fun ExtensionsScreen(
    extensions: List<BrowserExtension>,
    settings: BrowserSettings,
    selectedExtensionId: String?,
    onSelectExtension: (String?) -> Unit,
    onToggleDeveloperMode: (Boolean) -> Unit,
    onToggleEnabled: (String) -> Unit,
    onToggleAllowInIncognito: (String) -> Unit,
    onTogglePin: (String) -> Unit,
    onRemove: (String) -> Unit,
    onInstallFromUri: (Uri) -> Unit,
    onSetEnhancedDarkMode: (Boolean) -> Unit,
    onSetExternalDownloadManager: (Boolean) -> Unit,
    onNavigate: (String) -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val selected = extensions.firstOrNull { it.id == selectedExtensionId }
    if (selected != null) {
        ExtensionDetailsView(
            extension = selected,
            settings = settings,
            onBack = { onSelectExtension(null) },
            onToggleEnabled = { onToggleEnabled(selected.id) },
            onToggleAllowInIncognito = { onToggleAllowInIncognito(selected.id) },
            onTogglePin = { onTogglePin(selected.id) },
            onRemove = { onRemove(selected.id) },
            onSetEnhancedDarkMode = onSetEnhancedDarkMode,
            onSetExternalDownloadManager = onSetExternalDownloadManager,
            onNavigate = onNavigate,
            modifier = modifier
        )
        return
    }

    var searchQuery by remember { mutableStateOf("") }
    val filtered = remember(extensions, searchQuery) {
        if (searchQuery.isBlank()) extensions
        else extensions.filter {
            it.name.contains(searchQuery, ignoreCase = true) ||
                it.description.contains(searchQuery, ignoreCase = true) ||
                it.id.contains(searchQuery, ignoreCase = true)
        }
    }

    val packagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) onInstallFromUri(uri)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 800.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header row matching screenshots 1 & 2
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Extension,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(28.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = stringResource(R.string.extensions_title),
                            style = MaterialTheme.typography.headlineSmall
                        )
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = stringResource(R.string.extensions_developer_mode),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Switch(
                            checked = settings.developerMode,
                            onCheckedChange = onToggleDeveloperMode,
                            modifier = Modifier.testTag("extensions_dev_mode_switch")
                        )
                    }
                }
            }

            // Search bar
            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text(stringResource(R.string.extensions_search_hint)) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("extensions_search_input")
                )
            }

            // Developer mode toolbar (Load unpacked / Update) matching screenshots 1, 2, 3
            if (settings.developerMode) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                packagePicker.launch(
                                    arrayOf(
                                        "application/json",
                                        "application/zip",
                                        "application/x-chrome-extension",
                                        "*/*"
                                    )
                                )
                            },
                            modifier = Modifier.testTag("extensions_load_unpacked_button")
                        ) {
                            Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.extensions_load_unpacked))
                        }
                        OutlinedButton(
                            onClick = { onShowMessage("All installed extensions are up to date") },
                            modifier = Modifier.testTag("extensions_update_button")
                        ) {
                            Icon(Icons.Default.Update, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.extensions_update))
                        }
                    }
                }
            }

            item {
                Text(
                    text = "All Extensions (${filtered.size})",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }

            if (filtered.isEmpty()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = stringResource(R.string.extensions_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(24.dp)
                        )
                    }
                }
            } else {
                items(filtered, key = { it.id }) { ext ->
                    ExtensionCard(
                        extension = ext,
                        showDevInfo = settings.developerMode,
                        onDetails = { onSelectExtension(ext.id) },
                        onRemove = { onRemove(ext.id) },
                        onToggleEnabled = { onToggleEnabled(ext.id) },
                        onInspect = { onNavigate(InternalUrls.DEVTOOLS) }
                    )
                }
            }

            // Supported extension stores matching README.md
            item {
                Spacer(modifier = Modifier.height(4.dp))
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Discover more extensions",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = "Browse compatible MV2/MV3 stores, or enable Developer mode to import a local manifest.json, .zip, or .crx package.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            StoreLinkChip("Chrome Store") { onNavigate(ExtensionStoreUrls.CHROME_WEB_STORE) }
                            StoreLinkChip("Opera") { onNavigate(ExtensionStoreUrls.OPERA_ADDONS) }
                            StoreLinkChip("Edge") { onNavigate(ExtensionStoreUrls.EDGE_ADDONS) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StoreLinkChip(label: String, onClick: () -> Unit) {
    AssistChip(
        onClick = onClick,
        label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = { Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp)) }
    )
}

@Composable
private fun ExtensionCard(
    extension: BrowserExtension,
    showDevInfo: Boolean,
    onDetails: () -> Unit,
    onRemove: () -> Unit,
    onToggleEnabled: () -> Unit,
    onInspect: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("extension_card_${extension.id}"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top
            ) {
                if (extension.id == "cjpalhdlnbpafiamejdnhcphjbkeiagm") {
                    ShieldBadgeIcon(
                        size = 40.dp,
                        active = extension.enabled,
                        label = "uO",
                        tint = Color(extension.accentHex)
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(extension.accentHex)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Extension,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = extension.name,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = extension.version,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = extension.description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "MV${extension.manifestVersion} • ID: ${extension.id}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (showDevInfo) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "Inspect views: ",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = extension.inspectTarget,
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.clickable { onInspect() }
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = onDetails,
                        modifier = Modifier.testTag("ext_details_${extension.id}")
                    ) {
                        Text("Details")
                    }
                    if (!extension.isBuiltIn) {
                        OutlinedButton(
                            onClick = onRemove,
                            modifier = Modifier.testTag("ext_remove_${extension.id}")
                        ) {
                            Text("Remove")
                        }
                    }
                }
                Switch(
                    checked = extension.enabled,
                    onCheckedChange = { onToggleEnabled() },
                    modifier = Modifier.testTag("ext_toggle_${extension.id}")
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExtensionDetailsView(
    extension: BrowserExtension,
    settings: BrowserSettings,
    onBack: () -> Unit,
    onToggleEnabled: () -> Unit,
    onToggleAllowInIncognito: () -> Unit,
    onTogglePin: () -> Unit,
    onRemove: () -> Unit,
    onSetEnhancedDarkMode: (Boolean) -> Unit,
    onSetExternalDownloadManager: (Boolean) -> Unit,
    onNavigate: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val isCompanionExt = extension.id == com.example.data.DefaultData.COMPANION_EXT_ID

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
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("ext_details_back")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to Extensions")
                    }
                    Text(
                        text = extension.name,
                        style = MaterialTheme.typography.headlineSmall,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(checked = extension.enabled, onCheckedChange = { onToggleEnabled() })
                }
            }

            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Description", style = MaterialTheme.typography.titleSmall)
                        Text(extension.description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                        DetailMetaRow("Version", extension.version)
                        DetailMetaRow("Manifest", "V${extension.manifestVersion}")
                        DetailMetaRow("Site access", extension.siteAccess)
                        DetailMetaRow("ID", extension.id)
                    }
                }
            }

            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        SwitchSettingRow(
                            title = "Allow in Incognito",
                            subtitle = "Pip Pip cannot prevent extensions from recording your browsing history in Incognito mode.",
                            checked = extension.allowInIncognito,
                            onCheckedChange = { onToggleAllowInIncognito() },
                            tag = "ext_incognito_switch"
                        )
                        HorizontalDivider()
                        SwitchSettingRow(
                            title = "Pin to toolbar",
                            subtitle = "Keep this extension icon visible beside the address bar.",
                            checked = extension.pinnedToToolbar,
                            onCheckedChange = { onTogglePin() },
                            tag = "ext_pin_switch"
                        )
                    }
                }
            }

            if (isCompanionExt) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("Pip Pip Companion Options", style = MaterialTheme.typography.titleMedium)
                            SwitchSettingRow(
                                title = "Enhanced dark mode",
                                subtitle = "Inject smart dark CSS styles onto bright web pages.",
                                checked = settings.enhancedDarkMode,
                                onCheckedChange = onSetEnhancedDarkMode,
                                tag = "titanium_dark_mode_switch"
                            )
                            HorizontalDivider()
                            SwitchSettingRow(
                                title = "External download manager",
                                subtitle = "Route file downloads to external Android download apps when available.",
                                checked = settings.externalDownloadManager,
                                onCheckedChange = onSetExternalDownloadManager,
                                tag = "titanium_ext_dl_switch"
                            )
                        }
                    }
                }
            }

            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Permissions", style = MaterialTheme.typography.titleSmall)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            extension.permissions.forEach { perm ->
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                                ) {
                                    Text(
                                        text = perm,
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = { onNavigate(InternalUrls.DEVTOOLS) }) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Inspect view")
                    }
                    if (!extension.isBuiltIn) {
                        OutlinedButton(onClick = onRemove) {
                            Text("Remove extension", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailMetaRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            value,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SwitchSettingRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    tag: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Spacer(modifier = Modifier.height(2.dp))
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(tag)
        )
    }
}
