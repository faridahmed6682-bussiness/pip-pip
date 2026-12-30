package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.BrowserTab
import com.example.data.InternalUrls
import com.example.ui.theme.AmethystGlow
import com.example.ui.theme.ElectricIndigo
import com.example.ui.theme.MintGreen

/**
 * Elevated glassmorphic overflow menu overlay (#191F30 in dark mode) with an iridescent
 * 1dp border, dimmed scrim (underlying content blurred in MainActivity on API 31+),
 * compact quick-action row, status badges, and More Tools submenu.
 */
@Composable
fun OverflowMenuOverlay(
    visible: Boolean,
    tab: BrowserTab,
    isBookmarked: Boolean,
    agentRunning: Boolean,
    activeExtensionsCount: Int,
    isDarkMode: Boolean,
    onDismiss: () -> Unit,
    onHome: () -> Unit,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onReload: () -> Unit,
    onToggleBookmark: () -> Unit,
    onOpenAgent: () -> Unit,
    onNewTab: () -> Unit,
    onNewIncognitoTab: () -> Unit,
    onOpenBookmarks: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenReaderMode: () -> Unit,
    onOpenExtensions: () -> Unit,
    onOpenFlags: () -> Unit,
    onOpenTaskManager: () -> Unit,
    onOpenDevTools: () -> Unit,
    onOpenSettings: () -> Unit,
    onToggleDesktopSite: () -> Unit,
    onOpenFindInPage: () -> Unit,
    onSharePage: () -> Unit,
    onOpenInChromeTab: () -> Unit,
    onEnterPip: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var showMoreTools by remember(visible) { mutableStateOf(false) }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier.fillMaxSize()
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    if (isDarkMode) Color(0xAA07090F) else Color(0x660E1424)
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                )
        ) {
            AnimatedVisibility(
                visible = visible,
                enter = slideInVertically { it / 2 } + fadeIn(),
                exit = slideOutVertically { it / 2 } + fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 12.dp, vertical = 14.dp)
            ) {
                val panelShape = RoundedCornerShape(26.dp)
                val panelBg = if (isDarkMode) Color(0xF5191F30) else MaterialTheme.colorScheme.surface
                val borderBrush = if (isDarkMode) {
                    Brush.linearGradient(
                        listOf(
                            ElectricIndigo.copy(alpha = 0.52f),
                            Color(0xFF28324B),
                            AmethystGlow.copy(alpha = 0.48f)
                        )
                    )
                } else {
                    Brush.linearGradient(
                        listOf(
                            ElectricIndigo.copy(alpha = 0.30f),
                            MaterialTheme.colorScheme.outlineVariant,
                            AmethystGlow.copy(alpha = 0.30f)
                        )
                    )
                }

                Surface(
                    shape = panelShape,
                    color = panelBg,
                    tonalElevation = 10.dp,
                    shadowElevation = 16.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 460.dp)
                        .border(1.dp, borderBrush, panelShape)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {}
                        )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        // Subtle drag handle indicator
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterHorizontally)
                                .padding(bottom = 8.dp)
                                .width(36.dp)
                                .height(4.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.32f))
                        )

                        if (showMoreTools) {
                            MenuActionRow(
                                icon = Icons.AutoMirrored.Filled.ArrowBack,
                                iconTint = MaterialTheme.colorScheme.onSurface,
                                iconBg = MaterialTheme.colorScheme.surfaceContainerHigh,
                                title = "Back to menu",
                                onClick = { showMoreTools = false }
                            )
                            MenuDivider()
                            MenuActionRow(
                                icon = Icons.Default.Memory,
                                iconTint = MintGreen,
                                iconBg = MintGreen.copy(alpha = 0.14f),
                                title = "Task manager",
                                subtitle = "Live tab & extension memory",
                                testTag = "menu_task_manager",
                                onClick = { onDismiss(); onOpenTaskManager() }
                            )
                            MenuActionRow(
                                icon = Icons.Default.Code,
                                iconTint = ElectricIndigo,
                                iconBg = ElectricIndigo.copy(alpha = 0.14f),
                                title = "Developer tools",
                                subtitle = "DOM, Console & Network inspector",
                                testTag = "menu_devtools",
                                onClick = { onDismiss(); onOpenDevTools() }
                            )
                            MenuActionRow(
                                icon = Icons.Default.Flag,
                                iconTint = AmethystGlow,
                                iconBg = AmethystGlow.copy(alpha = 0.14f),
                                title = "Experiments (flags)",
                                subtitle = "Feature overrides & lab toggles",
                                testTag = "menu_flags",
                                onClick = { onDismiss(); onOpenFlags() }
                            )
                        } else {
                            // Top row: Compact quick-action icon pills
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 8.dp),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                QuickTopIcon(
                                    icon = Icons.Default.Home,
                                    description = stringResource(R.string.cd_home),
                                    enabled = true,
                                    onClick = { onDismiss(); onHome() }
                                )
                                QuickTopIcon(
                                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                                    description = stringResource(R.string.cd_back),
                                    enabled = tab.canGoBack || tab.url != InternalUrls.NEW_TAB,
                                    onClick = { onDismiss(); onBack() }
                                )
                                QuickTopIcon(
                                    icon = Icons.AutoMirrored.Filled.ArrowForward,
                                    description = stringResource(R.string.cd_forward),
                                    enabled = tab.canGoForward,
                                    onClick = { onDismiss(); onForward() }
                                )
                                QuickTopIcon(
                                    icon = if (isBookmarked) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                                    description = stringResource(R.string.cd_bookmark),
                                    enabled = !InternalUrls.isInternal(tab.url),
                                    tintOverride = if (isBookmarked) ElectricIndigo else null,
                                    onClick = { onDismiss(); onToggleBookmark() }
                                )
                                QuickTopIcon(
                                    icon = Icons.Default.Refresh,
                                    description = stringResource(R.string.cd_reload),
                                    enabled = !InternalUrls.isInternal(tab.url),
                                    onClick = { onDismiss(); onReload() }
                                )
                            }

                            MenuDivider()

                            MenuActionRow(
                                icon = Icons.Default.AutoAwesome,
                                iconTint = AmethystGlow,
                                iconBg = Brush.linearGradient(
                                    listOf(ElectricIndigo.copy(alpha = 0.25f), AmethystGlow.copy(alpha = 0.25f))
                                ),
                                title = "Pip Pip Agent",
                                badgeText = if (agentRunning) "Active" else "Ready",
                                badgeColor = if (agentRunning) MintGreen else ElectricIndigo,
                                testTag = "menu_agent",
                                onClick = { onDismiss(); onOpenAgent() }
                            )
                            MenuActionRow(
                                icon = Icons.Default.Add,
                                iconTint = Color(0xFF7CE7F2),
                                iconBg = Color(0xFF7CE7F2).copy(alpha = 0.14f),
                                title = "New tab",
                                testTag = "menu_new_tab",
                                onClick = { onDismiss(); onNewTab() }
                            )
                            MenuActionRow(
                                icon = Icons.Default.VisibilityOff,
                                iconTint = AmethystGlow,
                                iconBg = AmethystGlow.copy(alpha = 0.14f),
                                title = "New Incognito tab",
                                testTag = "menu_new_incognito_tab",
                                onClick = { onDismiss(); onNewIncognitoTab() }
                            )
                            MenuActionRow(
                                icon = Icons.Default.Bookmark,
                                iconTint = ElectricIndigo,
                                iconBg = ElectricIndigo.copy(alpha = 0.14f),
                                title = "Bookmarks",
                                onClick = { onDismiss(); onOpenBookmarks() }
                            )
                            MenuActionRow(
                                icon = Icons.Default.History,
                                iconTint = Color(0xFF9AC5FF),
                                iconBg = Color(0xFF9AC5FF).copy(alpha = 0.14f),
                                title = "History",
                                onClick = { onDismiss(); onOpenHistory() }
                            )
                            MenuActionRow(
                                icon = Icons.Default.Download,
                                iconTint = MintGreen,
                                iconBg = MintGreen.copy(alpha = 0.14f),
                                title = "Downloads",
                                testTag = "menu_downloads",
                                onClick = { onDismiss(); onOpenDownloads() }
                            )
                            MenuActionRow(
                                icon = Icons.AutoMirrored.Filled.MenuBook,
                                iconTint = Color(0xFFFFB5C9),
                                iconBg = Color(0xFFFFB5C9).copy(alpha = 0.14f),
                                title = "Reader Mode",
                                enabled = !InternalUrls.isInternal(tab.url),
                                testTag = "menu_reader_mode",
                                onClick = { onDismiss(); onOpenReaderMode() }
                            )
                            MenuActionRow(
                                icon = Icons.Default.Extension,
                                iconTint = ElectricIndigo,
                                iconBg = ElectricIndigo.copy(alpha = 0.16f),
                                title = "Extensions",
                                badgeText = "$activeExtensionsCount active",
                                badgeColor = ElectricIndigo,
                                testTag = "menu_extensions",
                                onClick = { onDismiss(); onOpenExtensions() }
                            )

                            MenuDivider()

                            MenuActionRow(
                                icon = Icons.Default.Share,
                                iconTint = MaterialTheme.colorScheme.onSurfaceVariant,
                                iconBg = MaterialTheme.colorScheme.surfaceContainerHigh,
                                title = "Share",
                                enabled = !InternalUrls.isInternal(tab.url),
                                onClick = { onDismiss(); onSharePage() }
                            )
                            MenuActionRow(
                                icon = Icons.AutoMirrored.Filled.OpenInNew,
                                iconTint = MaterialTheme.colorScheme.onSurfaceVariant,
                                iconBg = MaterialTheme.colorScheme.surfaceContainerHigh,
                                title = "Open in Chrome tab",
                                enabled = !InternalUrls.isInternal(tab.url),
                                testTag = "menu_open_in_chrome_tab",
                                onClick = { onDismiss(); onOpenInChromeTab() }
                            )
                            MenuActionRow(
                                icon = Icons.Default.Search,
                                iconTint = MaterialTheme.colorScheme.onSurfaceVariant,
                                iconBg = MaterialTheme.colorScheme.surfaceContainerHigh,
                                title = "Find in page",
                                enabled = !InternalUrls.isInternal(tab.url),
                                onClick = { onDismiss(); onOpenFindInPage() }
                            )

                            // Desktop site sleek toggle row
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { onToggleDesktopSite() }
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.DesktopWindows,
                                        contentDescription = null,
                                        tint = if (tab.isDesktopSite) ElectricIndigo else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = "Desktop site",
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f)
                                )
                                Switch(
                                    checked = tab.isDesktopSite,
                                    onCheckedChange = { onToggleDesktopSite() },
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = Color.White,
                                        checkedTrackColor = ElectricIndigo
                                    )
                                )
                            }

                            if (onEnterPip != null) {
                                MenuActionRow(
                                    icon = Icons.Default.PictureInPictureAlt,
                                    iconTint = MintGreen,
                                    iconBg = MintGreen.copy(alpha = 0.14f),
                                    title = "Picture-in-Picture",
                                    subtitle = "Float Pip Pip over other apps",
                                    testTag = "menu_pip_mode",
                                    onClick = { onDismiss(); onEnterPip() }
                                )
                            }

                            MenuActionRow(
                                icon = Icons.Default.Code,
                                iconTint = ElectricIndigo,
                                iconBg = ElectricIndigo.copy(alpha = 0.14f),
                                title = "More tools",
                                trailingChevron = true,
                                testTag = "menu_more_tools",
                                onClick = { showMoreTools = true }
                            )

                            MenuDivider()

                            MenuActionRow(
                                icon = Icons.Default.Settings,
                                iconTint = Color(0xFFD0D6E8),
                                iconBg = MaterialTheme.colorScheme.surfaceContainerHigh,
                                title = "Settings",
                                testTag = "menu_settings",
                                onClick = { onDismiss(); onOpenSettings() }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickTopIcon(
    icon: ImageVector,
    description: String,
    enabled: Boolean,
    tintOverride: Color? = null,
    onClick: () -> Unit
) {
    IconButton(
        onClick = onClick,
        enabled = enabled
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(
                    MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = if (enabled) 0.9f else 0.4f)
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = description,
                tint = when {
                    !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                    tintOverride != null -> tintOverride
                    else -> MaterialTheme.colorScheme.onSurface
                },
                modifier = Modifier.size(19.dp)
            )
        }
    }
}

@Composable
private fun MenuDivider() {
    HorizontalDivider(
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
        modifier = Modifier.padding(vertical = 4.dp)
    )
}

@Composable
private fun MenuActionRow(
    icon: ImageVector,
    iconTint: Color,
    iconBg: Color,
    title: String,
    subtitle: String? = null,
    badgeText: String? = null,
    badgeColor: Color = ElectricIndigo,
    enabled: Boolean = true,
    trailingChevron: Boolean = false,
    testTag: String? = null,
    onClick: () -> Unit
) {
    MenuActionRow(
        icon = icon,
        iconTint = iconTint,
        iconBg = Brush.linearGradient(listOf(iconBg, iconBg)),
        title = title,
        subtitle = subtitle,
        badgeText = badgeText,
        badgeColor = badgeColor,
        enabled = enabled,
        trailingChevron = trailingChevron,
        testTag = testTag,
        onClick = onClick
    )
}

@Composable
private fun MenuActionRow(
    icon: ImageVector,
    iconTint: Color,
    iconBg: Brush,
    title: String,
    subtitle: String? = null,
    badgeText: String? = null,
    badgeColor: Color = ElectricIndigo,
    enabled: Boolean = true,
    trailingChevron: Boolean = false,
    testTag: String? = null,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 9.dp)
            .let { if (testTag != null) it.testTag(testTag) else it },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(iconBg),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (enabled) iconTint else iconTint.copy(alpha = 0.35f),
                modifier = Modifier.size(18.dp)
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = if (enabled) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                }
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (!badgeText.isNullOrBlank()) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = badgeColor.copy(alpha = 0.16f)
            ) {
                Text(
                    text = badgeText,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = badgeColor,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
        } else if (trailingChevron) {
            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
