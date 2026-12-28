package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.BrowserTab
import com.example.data.InternalUrls
import com.example.ui.theme.ChromeBlueContainer
import com.example.ui.theme.SafeGreen
import com.example.ui.theme.ShieldRed

/**
 * Lemur-style two-row browser chrome:
 *  - Row 1: Deep dark tab strip with switcher chevron, scrollable rounded-top active tab, close buttons, and pinned "+" button.
 *  - Row 2: Wide rounded pill address bar with sliders icon, Agent panel trigger, Extensions icon, divider, Profile/Incognito chip, and overflow menu.
 */
@Composable
fun BrowserToolbar(
    tabs: List<BrowserTab>,
    tab: BrowserTab,
    isBookmarked: Boolean,
    blockerActive: Boolean,
    agentRunning: Boolean,
    showMenu: Boolean,
    showWideControls: Boolean,
    onSelectTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    onHome: () -> Unit,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onReloadOrStop: () -> Unit,
    onSubmitUrl: (String) -> Unit,
    onToggleBookmark: () -> Unit,
    onOpenShieldPopup: () -> Unit,
    onToggleAgentPanel: () -> Unit,
    onOpenExtensions: () -> Unit,
    onOpenTabSwitcher: () -> Unit,
    onSetMenuExpanded: (Boolean) -> Unit,
    onNewTab: () -> Unit,
    onNewIncognitoTab: () -> Unit,
    onOpenBookmarks: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenFlags: () -> Unit,
    onOpenTaskManager: () -> Unit,
    onOpenDevTools: () -> Unit,
    onOpenSettings: () -> Unit,
    onToggleDesktopSite: () -> Unit,
    onOpenFindInPage: () -> Unit,
    onSharePage: () -> Unit,
    onOpenInChromeTab: () -> Unit,
    modifier: Modifier = Modifier
) {
    var omniboxText by remember { mutableStateOf(displayUrl(tab.url)) }
    var isFocused by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    val tabListState = rememberLazyListState()

    LaunchedEffect(tab.url, isFocused) {
        omniboxText = if (isFocused) displayFullUrl(tab.url) else displayUrl(tab.url)
    }

    LaunchedEffect(tab.id, tabs.size) {
        val idx = tabs.indexOfFirst { it.id == tab.id }
        if (idx >= 0) {
            tabListState.animateScrollToItem(idx)
        }
    }

    val stripBg = MaterialTheme.colorScheme.background
    val toolbarBg = MaterialTheme.colorScheme.surface
    val activeTabBg = MaterialTheme.colorScheme.surfaceContainerHigh
    val pillBg = MaterialTheme.colorScheme.surfaceContainerHigh
    val dividerColor = MaterialTheme.colorScheme.outlineVariant

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(stripBg)
    ) {
        // --- ROW 1: Lemur-style top tab strip ---
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            // Left circular chevron -> opens full tab switcher grid
            IconButton(
                onClick = onOpenTabSwitcher,
                modifier = Modifier
                    .align(Alignment.CenterVertically)
                    .testTag("toolbar_tabs_button")
            ) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowDown,
                        contentDescription = stringResource(R.string.cd_tabs),
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // Scrollable horizontal tab strip
            LazyRow(
                state = tabListState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                verticalAlignment = Alignment.Bottom,
                contentPadding = PaddingValues(end = 4.dp)
            ) {
                items(tabs, key = { it.id }) { item ->
                    val isActive = item.id == tab.id
                    LemurTabChip(
                        tab = item,
                        isActive = isActive,
                        activeBg = toolbarBg,
                        dividerColor = dividerColor,
                        onSelect = { onSelectTab(item.id) },
                        onClose = { onCloseTab(item.id) }
                    )
                }
            }

            // Right pinned "+" New Tab button
            IconButton(
                onClick = onNewTab,
                modifier = Modifier
                    .align(Alignment.CenterVertically)
                    .testTag("tabstrip_new_tab_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = stringResource(R.string.cd_new_tab),
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(23.dp)
                )
            }
        }

        // --- ROW 2: Lemur-style rounded address bar toolbar ---
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = toolbarBg,
            tonalElevation = 1.dp
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 8.dp, end = 2.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (showWideControls) {
                        IconButton(onClick = onBack, enabled = tab.canGoBack || tab.url != InternalUrls.NEW_TAB) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cd_back), modifier = Modifier.size(20.dp))
                        }
                        IconButton(onClick = onForward, enabled = tab.canGoForward) {
                            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = stringResource(R.string.cd_forward), modifier = Modifier.size(20.dp))
                        }
                        IconButton(onClick = onReloadOrStop) {
                            Icon(
                                imageVector = if (tab.isLoading) Icons.Default.Close else Icons.Default.Refresh,
                                contentDescription = stringResource(if (tab.isLoading) R.string.cd_stop else R.string.cd_reload),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    // Wide rounded pill address bar matching screenshot
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp),
                        shape = RoundedCornerShape(22.dp),
                        color = pillBg
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 2.dp, end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Left tune / sliders icon opens site info & content blocker popup
                            IconButton(
                                onClick = onOpenShieldPopup,
                                modifier = Modifier.testTag("toolbar_shield_button")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (tab.isIncognito) Icons.Default.VisibilityOff else Icons.Default.Tune,
                                        contentDescription = stringResource(R.string.cd_site_info),
                                        tint = when {
                                            tab.isIncognito -> MaterialTheme.colorScheme.primary
                                            tab.blockedCount > 0 && blockerActive -> SafeGreen
                                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.size(19.dp)
                                    )
                                    if (tab.blockedCount > 0 && blockerActive) {
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .size(7.dp)
                                                .clip(CircleShape)
                                                .background(ShieldRed)
                                        )
                                    }
                                }
                            }

                            Box(
                                modifier = Modifier.weight(1f),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                if (omniboxText.isEmpty()) {
                                    Text(
                                        text = stringResource(R.string.omnibox_hint),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                BasicTextField(
                                    value = omniboxText,
                                    onValueChange = { omniboxText = it },
                                    singleLine = true,
                                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                                        color = MaterialTheme.colorScheme.onSurface
                                    ),
                                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                    keyboardOptions = KeyboardOptions(
                                        keyboardType = KeyboardType.Uri,
                                        imeAction = ImeAction.Go
                                    ),
                                    keyboardActions = KeyboardActions(
                                        onGo = {
                                            onSubmitUrl(omniboxText)
                                            focusManager.clearFocus()
                                        }
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("omnibox_input")
                                        .onFocusChanged { focusState ->
                                            isFocused = focusState.isFocused
                                            omniboxText = if (focusState.isFocused) {
                                                displayFullUrl(tab.url)
                                            } else {
                                                displayUrl(tab.url)
                                            }
                                        }
                                )
                            }

                            if (isFocused && omniboxText.isNotEmpty()) {
                                IconButton(
                                    onClick = { omniboxText = "" },
                                    modifier = Modifier.testTag("omnibox_clear_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = stringResource(R.string.cd_clear),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            } else if (!InternalUrls.isInternal(tab.url)) {
                                IconButton(
                                    onClick = onToggleBookmark,
                                    modifier = Modifier.testTag("omnibox_bookmark_button")
                                ) {
                                    Icon(
                                        imageVector = if (isBookmarked) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                                        contentDescription = stringResource(R.string.cd_bookmark),
                                        tint = if (isBookmarked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Built-in MV3 Pip Pip Agent panel button
                    IconButton(
                        onClick = onToggleAgentPanel,
                        modifier = Modifier.testTag("toolbar_agent_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.AutoAwesome,
                                contentDescription = stringResource(R.string.cd_agent_panel),
                                tint = if (agentRunning) SafeGreen else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                    }

                    // Extensions icon right in toolbar matching Lemur screenshot
                    IconButton(
                        onClick = onOpenExtensions,
                        modifier = Modifier.testTag("toolbar_extensions_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Extension,
                            contentDescription = stringResource(R.string.extensions_title),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(21.dp)
                        )
                    }

                    // Vertical separator matching Lemur screenshot
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .height(20.dp)
                            .background(dividerColor)
                    )

                    // Circular profile / incognito chip matching the "F" badge in Lemur screenshot
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(if (tab.isIncognito) MaterialTheme.colorScheme.primary else ChromeBlueContainer)
                            .clickable {
                                if (tab.isIncognito) onNewTab() else onNewIncognitoTab()
                            }
                            .testTag("toolbar_profile_chip"),
                        contentAlignment = Alignment.Center
                    ) {
                        if (tab.isIncognito) {
                            Icon(
                                imageVector = Icons.Default.VisibilityOff,
                                contentDescription = stringResource(R.string.cd_profile),
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(15.dp)
                            )
                        } else {
                            Text(
                                text = "P",
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    // Overflow menu
                    Box {
                        IconButton(
                            onClick = { onSetMenuExpanded(!showMenu) },
                            modifier = Modifier.testTag("toolbar_menu_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.MoreVert,
                                contentDescription = stringResource(R.string.cd_more_options),
                                modifier = Modifier.size(21.dp)
                            )
                        }

                        BrowserOverflowMenu(
                            expanded = showMenu,
                            tab = tab,
                            onDismiss = { onSetMenuExpanded(false) },
                            onHome = { onSetMenuExpanded(false); onHome() },
                            onBack = { onSetMenuExpanded(false); onBack() },
                            onForward = { onSetMenuExpanded(false); onForward() },
                            onReload = { onSetMenuExpanded(false); onReloadOrStop() },
                            onToggleBookmark = { onSetMenuExpanded(false); onToggleBookmark() },
                            onOpenAgent = { onSetMenuExpanded(false); onToggleAgentPanel() },
                            onNewTab = onNewTab,
                            onNewIncognitoTab = onNewIncognitoTab,
                            onOpenBookmarks = onOpenBookmarks,
                            onOpenHistory = onOpenHistory,
                            onOpenExtensions = onOpenExtensions,
                            onOpenFlags = onOpenFlags,
                            onOpenTaskManager = onOpenTaskManager,
                            onOpenDevTools = onOpenDevTools,
                            onOpenSettings = onOpenSettings,
                            onToggleDesktopSite = onToggleDesktopSite,
                            onOpenFindInPage = onOpenFindInPage,
                            onSharePage = { onSetMenuExpanded(false); onSharePage() },
                            onOpenInChromeTab = { onSetMenuExpanded(false); onOpenInChromeTab() }
                        )
                    }
                }

                if (tab.isLoading) {
                    LinearProgressIndicator(
                        progress = { (tab.progress / 100f).coerceIn(0.08f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.dp),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = activeTabBg
                    )
                }
            }
        }
    }
}

@Composable
private fun LemurTabChip(
    tab: BrowserTab,
    isActive: Boolean,
    activeBg: Color,
    dividerColor: Color,
    onSelect: () -> Unit,
    onClose: () -> Unit
) {
    val shape = RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp)
    Row(
        modifier = Modifier
            .widthIn(min = 112.dp, max = 164.dp)
            .height(if (isActive) 40.dp else 36.dp)
            .clip(shape)
            .background(if (isActive) activeBg else Color.Transparent)
            .clickable(onClick = onSelect)
            .padding(start = 10.dp)
            .testTag("top_tab_${tab.id}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (tab.isIncognito) Icons.Default.VisibilityOff else Icons.Default.Language,
            contentDescription = null,
            tint = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(14.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = tab.title.ifBlank { "New tab" },
            style = MaterialTheme.typography.labelLarge.copy(
                fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
                fontSize = 12.sp
            ),
            color = if (isActive) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        IconButton(
            onClick = onClose,
            modifier = Modifier.testTag("top_tab_close_${tab.id}")
        ) {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = stringResource(R.string.cd_close_tab),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(15.dp)
            )
        }
        if (!isActive) {
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(18.dp)
                    .background(dividerColor)
            )
        }
    }
}

@Composable
private fun BrowserOverflowMenu(
    expanded: Boolean,
    tab: BrowserTab,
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
    onOpenExtensions: () -> Unit,
    onOpenFlags: () -> Unit,
    onOpenTaskManager: () -> Unit,
    onOpenDevTools: () -> Unit,
    onOpenSettings: () -> Unit,
    onToggleDesktopSite: () -> Unit,
    onOpenFindInPage: () -> Unit,
    onSharePage: () -> Unit,
    onOpenInChromeTab: () -> Unit
) {
    var showMoreToolsSubmenu by remember(expanded) { mutableStateOf(false) }

    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainer
    ) {
        if (showMoreToolsSubmenu) {
            DropdownMenuItem(
                text = { Text("More tools", style = MaterialTheme.typography.titleSmall) },
                leadingIcon = { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null) },
                onClick = { showMoreToolsSubmenu = false }
            )
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text("Task manager") },
                leadingIcon = { Icon(Icons.Default.Memory, contentDescription = null) },
                onClick = onOpenTaskManager,
                modifier = Modifier.testTag("menu_task_manager")
            )
            DropdownMenuItem(
                text = { Text("Developer tools") },
                leadingIcon = { Icon(Icons.Default.Code, contentDescription = null) },
                onClick = onOpenDevTools,
                modifier = Modifier.testTag("menu_devtools")
            )
            DropdownMenuItem(
                text = { Text("Experiments (flags)") },
                leadingIcon = { Icon(Icons.Default.Flag, contentDescription = null) },
                onClick = onOpenFlags,
                modifier = Modifier.testTag("menu_flags")
            )
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                IconButton(onClick = onHome) {
                    Icon(Icons.Default.Home, contentDescription = stringResource(R.string.cd_home), modifier = Modifier.size(20.dp))
                }
                IconButton(onClick = onBack, enabled = tab.canGoBack || tab.url != InternalUrls.NEW_TAB) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cd_back), modifier = Modifier.size(20.dp))
                }
                IconButton(onClick = onForward, enabled = tab.canGoForward) {
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = stringResource(R.string.cd_forward), modifier = Modifier.size(20.dp))
                }
                IconButton(onClick = onToggleBookmark, enabled = !InternalUrls.isInternal(tab.url)) {
                    Icon(Icons.Default.BookmarkBorder, contentDescription = stringResource(R.string.cd_bookmark), modifier = Modifier.size(20.dp))
                }
                IconButton(onClick = onReload, enabled = !InternalUrls.isInternal(tab.url)) {
                    Icon(Icons.Default.Refresh, contentDescription = stringResource(R.string.cd_reload), modifier = Modifier.size(20.dp))
                }
            }
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text("Pip Pip Agent") },
                leadingIcon = { Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                onClick = onOpenAgent,
                modifier = Modifier.testTag("menu_agent")
            )
            DropdownMenuItem(
                text = { Text("New tab") },
                leadingIcon = { Icon(Icons.Default.Add, contentDescription = null) },
                onClick = onNewTab,
                modifier = Modifier.testTag("menu_new_tab")
            )
            DropdownMenuItem(
                text = { Text("New Incognito tab") },
                leadingIcon = { Icon(Icons.Default.VisibilityOff, contentDescription = null) },
                onClick = onNewIncognitoTab,
                modifier = Modifier.testTag("menu_new_incognito_tab")
            )
            DropdownMenuItem(
                text = { Text("Bookmarks") },
                leadingIcon = { Icon(Icons.Default.Bookmark, contentDescription = null) },
                onClick = onOpenBookmarks
            )
            DropdownMenuItem(
                text = { Text("History") },
                leadingIcon = { Icon(Icons.Default.History, contentDescription = null) },
                onClick = onOpenHistory
            )
            DropdownMenuItem(
                text = { Text("Extensions") },
                leadingIcon = { Icon(Icons.Default.Extension, contentDescription = null) },
                onClick = onOpenExtensions,
                modifier = Modifier.testTag("menu_extensions")
            )
            DropdownMenuItem(
                text = { Text("Share") },
                leadingIcon = { Icon(Icons.Default.Share, contentDescription = null) },
                enabled = !InternalUrls.isInternal(tab.url),
                onClick = onSharePage
            )
            DropdownMenuItem(
                text = { Text("Open in Chrome tab") },
                leadingIcon = { Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null) },
                enabled = !InternalUrls.isInternal(tab.url),
                onClick = onOpenInChromeTab,
                modifier = Modifier.testTag("menu_open_in_chrome_tab")
            )
            DropdownMenuItem(
                text = { Text("Find in page") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                enabled = !InternalUrls.isInternal(tab.url),
                onClick = onOpenFindInPage
            )
            DropdownMenuItem(
                text = { Text("Desktop site") },
                leadingIcon = { Icon(Icons.Default.DesktopWindows, contentDescription = null) },
                trailingIcon = { Checkbox(checked = tab.isDesktopSite, onCheckedChange = null) },
                onClick = onToggleDesktopSite
            )
            DropdownMenuItem(
                text = { Text("More tools") },
                leadingIcon = { Icon(Icons.Default.Code, contentDescription = null) },
                trailingIcon = { Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(16.dp)) },
                onClick = { showMoreToolsSubmenu = true },
                modifier = Modifier.testTag("menu_more_tools")
            )
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text("Settings") },
                leadingIcon = { Icon(Icons.Default.Settings, contentDescription = null) },
                onClick = onOpenSettings,
                modifier = Modifier.testTag("menu_settings")
            )
        }
    }
}

@Composable
fun FindInPageBar(
    visible: Boolean,
    query: String,
    matchLabel: String,
    onQueryChange: (String) -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit
) {
    AnimatedVisibility(visible = visible) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.surfaceContainer,
            tonalElevation = 4.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        color = MaterialTheme.colorScheme.onSurface
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                )
                if (matchLabel.isNotEmpty()) {
                    Text(
                        text = matchLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp)
                    )
                }
                IconButton(onClick = onPrev) {
                    Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Previous match")
                }
                IconButton(onClick = onNext) {
                    Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Next match")
                }
                IconButton(onClick = onClose) {
                    Icon(Icons.Default.Close, contentDescription = stringResource(R.string.cd_clear))
                }
            }
        }
    }
}

private fun displayFullUrl(url: String): String {
    return if (url == InternalUrls.NEW_TAB) "" else url
}

private fun displayUrl(url: String): String {
    if (url == InternalUrls.NEW_TAB) return ""
    if (InternalUrls.isInternal(url)) return url
    return runCatching {
        val host = java.net.URI(url).host.orEmpty()
        host.removePrefix("www.").ifBlank { url }
    }.getOrDefault(url)
}
