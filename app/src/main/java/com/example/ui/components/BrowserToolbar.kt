package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.BrowserTab
import com.example.data.InternalUrls
import com.example.ui.theme.SafeGreen
import com.example.ui.theme.ShieldRed

@Composable
fun BrowserToolbar(
    tab: BrowserTab,
    tabCount: Int,
    isBookmarked: Boolean,
    blockerActive: Boolean,
    pinExtensionsButton: Boolean,
    showMenu: Boolean,
    showWideControls: Boolean,
    onHome: () -> Unit,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onReloadOrStop: () -> Unit,
    onSubmitUrl: (String) -> Unit,
    onToggleBookmark: () -> Unit,
    onOpenShieldPopup: () -> Unit,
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
    modifier: Modifier = Modifier
) {
    var omniboxText by remember { mutableStateOf(displayUrl(tab.url)) }
    var isFocused by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current

    LaunchedEffect(tab.url, isFocused) {
        if (!isFocused) {
            omniboxText = displayUrl(tab.url)
        }
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 2.dp
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onHome,
                    modifier = Modifier.testTag("toolbar_home_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Home,
                        contentDescription = stringResource(R.string.cd_home),
                        modifier = Modifier.size(21.dp)
                    )
                }

                if (showWideControls) {
                    IconButton(
                        onClick = onBack,
                        enabled = tab.canGoBack || tab.url != InternalUrls.NEW_TAB,
                        modifier = Modifier.testTag("toolbar_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    IconButton(
                        onClick = onForward,
                        enabled = tab.canGoForward,
                        modifier = Modifier.testTag("toolbar_forward_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = stringResource(R.string.cd_forward),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    IconButton(
                        onClick = onReloadOrStop,
                        modifier = Modifier.testTag("toolbar_reload_button")
                    ) {
                        Icon(
                            imageVector = if (tab.isLoading) Icons.Default.Close else Icons.Default.Refresh,
                            contentDescription = stringResource(if (tab.isLoading) R.string.cd_stop else R.string.cd_reload),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                // Pill Omnibox
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp),
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 12.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val isHttps = tab.url.startsWith("https://")
                        val isInternal = InternalUrls.isInternal(tab.url)
                        Icon(
                            imageVector = when {
                                tab.isIncognito -> Icons.Default.VisibilityOff
                                isHttps -> Icons.Default.Lock
                                isInternal -> Icons.Default.Info
                                else -> Icons.Default.Search
                            },
                            contentDescription = stringResource(R.string.cd_site_info),
                            tint = when {
                                tab.isIncognito -> MaterialTheme.colorScheme.primary
                                isHttps -> SafeGreen
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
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
                                        if (focusState.isFocused && tab.url == InternalUrls.NEW_TAB) {
                                            omniboxText = ""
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

                // Shield extension action button with live blocked count badge
                IconButton(
                    onClick = onOpenShieldPopup,
                    modifier = Modifier.testTag("toolbar_shield_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        ShieldBadgeIcon(size = 22.dp, active = blockerActive)
                        if (tab.blockedCount > 0 && blockerActive) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .clip(CircleShape)
                                    .background(ShieldRed)
                                    .padding(horizontal = 3.dp)
                            ) {
                                Text(
                                    text = if (tab.blockedCount > 99) "99+" else tab.blockedCount.toString(),
                                    color = MaterialTheme.colorScheme.onError,
                                    fontSize = 8.sp,
                                    lineHeight = 10.sp
                                )
                            }
                        }
                    }
                }

                if (pinExtensionsButton && showWideControls) {
                    IconButton(
                        onClick = onOpenExtensions,
                        modifier = Modifier.testTag("toolbar_extensions_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Extension,
                            contentDescription = stringResource(R.string.extensions_title),
                            modifier = Modifier.size(21.dp)
                        )
                    }
                }

                IconButton(
                    onClick = onOpenTabSwitcher,
                    modifier = Modifier.testTag("toolbar_tabs_button")
                ) {
                    TabCountBadge(count = tabCount)
                }

                // Overflow menu with More Tools submenu (Task manager, Developer tools)
                Box {
                    IconButton(
                        onClick = { onSetMenuExpanded(!showMenu) },
                        modifier = Modifier.testTag("toolbar_menu_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = stringResource(R.string.cd_more_options),
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    BrowserOverflowMenu(
                        expanded = showMenu,
                        tab = tab,
                        onDismiss = { onSetMenuExpanded(false) },
                        onBack = { onSetMenuExpanded(false); onBack() },
                        onForward = { onSetMenuExpanded(false); onForward() },
                        onReload = { onSetMenuExpanded(false); onReloadOrStop() },
                        onToggleBookmark = { onSetMenuExpanded(false); onToggleBookmark() },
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
                        onSharePage = { onSetMenuExpanded(false); onSharePage() }
                    )
                }
            }

            if (tab.isLoading) {
                LinearProgressIndicator(
                    progress = { (tab.progress / 100f).coerceIn(0.08f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.5.dp),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
                )
            }
        }
    }
}

@Composable
private fun BrowserOverflowMenu(
    expanded: Boolean,
    tab: BrowserTab,
    onDismiss: () -> Unit,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onReload: () -> Unit,
    onToggleBookmark: () -> Unit,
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
    onSharePage: () -> Unit
) {
    var showMoreToolsSubmenu by remember(expanded) { mutableStateOf(false) }

    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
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
            // Quick nav icon strip like mobile Chromium
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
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
                text = { Text("Find in page") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                enabled = !InternalUrls.isInternal(tab.url),
                onClick = onOpenFindInPage
            )
            DropdownMenuItem(
                text = { Text("Desktop site") },
                leadingIcon = { Icon(Icons.Default.DesktopWindows, contentDescription = null) },
                trailingIcon = {
                    Checkbox(
                        checked = tab.isDesktopSite,
                        onCheckedChange = null
                    )
                },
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
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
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
                        .background(MaterialTheme.colorScheme.surface)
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

private fun displayUrl(url: String): String {
    return if (url == InternalUrls.NEW_TAB) "" else url
}
