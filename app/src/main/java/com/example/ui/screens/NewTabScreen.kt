package com.example.ui.screens

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.BookmarkItem
import com.example.data.DefaultData
import com.example.data.FilteringMode
import com.example.data.InternalUrls
import com.example.data.MascotAnimationMode
import com.example.data.OfflineQueueItem
import com.example.data.SearchEngine
import com.example.ui.components.DuckDuckGoGlyph
import com.example.ui.components.MascotMood
import com.example.ui.components.PipPipMascot
import com.example.ui.components.QuickAccessIconTile
import com.example.ui.theme.AmethystGlow
import com.example.ui.theme.ElectricIndigo
import com.example.ui.theme.MintGreen

@Composable
fun NewTabScreen(
    isIncognito: Boolean,
    searchEngine: SearchEngine,
    filteringMode: FilteringMode,
    totalBlocked: Long,
    activeExtensionsCount: Int,
    bookmarks: List<BookmarkItem>,
    onNavigate: (String) -> Unit,
    mascotAnimationMode: MascotAnimationMode = MascotAnimationMode.ON,
    isDarkMode: Boolean = true,
    isOffline: Boolean = false,
    offlineQueue: List<OfflineQueueItem> = emptyList(),
    agentRunning: Boolean = false,
    onOpenShieldPopup: () -> Unit = {},
    onToggleAgentPanel: () -> Unit = {},
    onSaveForLater: (String) -> Unit = {},
    onOpenQueued: (String) -> Unit = {},
    onRemoveQueued: (String) -> Unit = {},
    onNotice: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var searchText by remember { mutableStateOf("") }
    var searchFocused by remember { mutableStateOf(false) }

    val voiceSearchLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            if (spoken.isNotBlank()) {
                searchText = spoken
                if (isOffline) onSaveForLater(spoken) else onNavigate(spoken)
            }
        }
    }

    val targetLookX = if (searchFocused) {
        ((searchText.length.coerceAtMost(24) / 24f) * 1.4f - 0.7f)
    } else {
        0f
    }
    val lookX by animateFloatAsState(
        targetValue = targetLookX,
        animationSpec = spring(stiffness = 220f),
        label = "mascot_look_x"
    )
    val lookY by animateFloatAsState(
        targetValue = if (searchFocused) 0.55f else 0f,
        animationSpec = spring(stiffness = 220f),
        label = "mascot_look_y"
    )
    val mascotMood = when {
        isIncognito -> MascotMood.INCOGNITO
        isOffline -> MascotMood.SEARCHING_SIGNAL
        searchFocused -> MascotMood.FOCUSED
        else -> MascotMood.IDLE
    }

    val glassBg = if (isDarkMode) Color(0xCC141824) else MaterialTheme.colorScheme.surface
    val glassBorder = if (isDarkMode) Color(0xFF242B3D) else MaterialTheme.colorScheme.outlineVariant

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                if (isDarkMode) {
                    Brush.verticalGradient(
                        listOf(
                            Color(0xFF0E101E),
                            MaterialTheme.colorScheme.background,
                            MaterialTheme.colorScheme.background
                        )
                    )
                } else {
                    Brush.verticalGradient(
                        listOf(
                            MaterialTheme.colorScheme.background,
                            MaterialTheme.colorScheme.surface,
                            MaterialTheme.colorScheme.background
                        )
                    )
                }
            ),
        contentAlignment = Alignment.TopCenter
    ) {
        // Soft ambient violet halo behind mascot matching the showcase
        if (isDarkMode) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(280.dp)
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                (if (isIncognito) AmethystGlow else ElectricIndigo).copy(alpha = 0.20f),
                                AmethystGlow.copy(alpha = 0.08f),
                                Color.Transparent
                            ),
                            center = Offset(540f, 220f),
                            radius = 640f
                        )
                    )
            )
        }

        Column(modifier = Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .widthIn(max = 680.dp),
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Brand & Mascot Section
                item {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        PipPipMascot(
                            size = 112.dp,
                            mood = mascotMood,
                            animationMode = mascotAnimationMode,
                            isDarkMode = isDarkMode,
                            isIncognito = isIncognito,
                            lookOffset = Offset(lookX, lookY),
                            contentDescriptionText = if (isIncognito) {
                                "Incognito cat companion wearing stealth sunglasses"
                            } else {
                                "Pip Pip white cat companion wearing pastel goggles"
                            },
                            modifier = Modifier.testTag("ntp_mascot")
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = if (isIncognito) stringResource(R.string.incognito_banner_title) else "Pip Pip",
                            style = MaterialTheme.typography.headlineMedium.copy(
                                fontWeight = FontWeight.Bold,
                                letterSpacing = (-0.5).sp
                            ),
                            color = MaterialTheme.colorScheme.onBackground,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = when {
                                isIncognito -> "Stealth off-the-record session"
                                isOffline -> "Offline companion active — queue links for later"
                                else -> "Private dark browser with built-in MV3 agent"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }

                if (isIncognito) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .background(glassBg)
                                .border(1.dp, AmethystGlow.copy(alpha = 0.35f), RoundedCornerShape(18.dp))
                                .padding(14.dp)
                        ) {
                            Row(verticalAlignment = Alignment.Top) {
                                Icon(
                                    imageVector = Icons.Default.VisibilityOff,
                                    contentDescription = null,
                                    tint = AmethystGlow,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = stringResource(R.string.incognito_banner_body),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                if (isOffline) {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.WifiOff,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = "No internet right now. Searches you enter will be saved and auto-loaded when connected.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                        }
                    }
                }

                // Premium Glassmorphic Search Bar
                item {
                    val searchBorder = if (searchFocused) {
                        Brush.horizontalGradient(listOf(ElectricIndigo, AmethystGlow))
                    } else if (isDarkMode) {
                        Brush.horizontalGradient(
                            listOf(
                                ElectricIndigo.copy(alpha = 0.38f),
                                Color(0xFF2B3450),
                                AmethystGlow.copy(alpha = 0.35f)
                            )
                        )
                    } else {
                        Brush.horizontalGradient(listOf(glassBorder, glassBorder))
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .clip(RoundedCornerShape(27.dp))
                            .background(if (isDarkMode) Color(0xD9171D2E) else MaterialTheme.colorScheme.surface)
                            .border(1.dp, searchBorder, RoundedCornerShape(27.dp))
                            .padding(start = 18.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(21.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Box(modifier = Modifier.weight(1f)) {
                            if (searchText.isEmpty()) {
                                Text(
                                    text = if (isOffline) {
                                        "Save search for later…"
                                    } else {
                                        "Search with ${searchEngine.label} or type URL"
                                    },
                                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            BasicTextField(
                                value = searchText,
                                onValueChange = { searchText = it },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(
                                    fontSize = 15.sp,
                                    color = MaterialTheme.colorScheme.onSurface
                                ),
                                cursorBrush = SolidColor(ElectricIndigo),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(
                                    onSearch = {
                                        if (searchText.isNotBlank()) {
                                            if (isOffline) {
                                                onSaveForLater(searchText)
                                                searchText = ""
                                            } else {
                                                onNavigate(searchText)
                                            }
                                        }
                                    }
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .onFocusChanged { searchFocused = it.isFocused }
                                    .testTag("ntp_search_input")
                            )
                        }
                        if (isOffline && searchText.isNotBlank()) {
                            IconButton(
                                onClick = {
                                    onSaveForLater(searchText)
                                    searchText = ""
                                },
                                modifier = Modifier.testTag("ntp_save_offline_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.BookmarkAdd,
                                    contentDescription = "Save for later",
                                    tint = ElectricIndigo,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        IconButton(
                            onClick = {
                                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                    putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak search query or URL")
                                }
                                runCatching {
                                    voiceSearchLauncher.launch(intent)
                                }.onFailure {
                                    onNotice("Voice search is unavailable on this device.")
                                }
                            },
                            modifier = Modifier.testTag("ntp_voice_search_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Mic,
                                contentDescription = stringResource(R.string.cd_voice_input),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        IconButton(
                            onClick = {
                                val lensIntent = Intent(Intent.ACTION_VIEW).apply {
                                    setPackage("com.google.ar.lens")
                                }
                                runCatching {
                                    context.startActivity(lensIntent)
                                }.onFailure {
                                    onNotice("QR / Lens scanner app not installed.")
                                }
                            },
                            modifier = Modifier.testTag("ntp_qr_lens_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.QrCodeScanner,
                                contentDescription = "Scan QR or visual search",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                }

                // Interactive Glassmorphic Stats Dashboard Card
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(glassBg)
                            .border(1.dp, glassBorder, RoundedCornerShape(20.dp))
                            .padding(vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        DashboardStatColumn(
                            icon = {
                                Icon(
                                    imageVector = Icons.Default.Shield,
                                    contentDescription = null,
                                    tint = MintGreen,
                                    modifier = Modifier.size(22.dp)
                                )
                            },
                            title = "$totalBlocked Blocked total",
                            subtitle = "Trackers & Ads",
                            onClick = onOpenShieldPopup,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("ntp_stat_blocked")
                        )
                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .height(46.dp)
                                .background(glassBorder)
                        )
                        DashboardStatColumn(
                            icon = {
                                Icon(
                                    imageVector = Icons.Default.Public,
                                    contentDescription = null,
                                    tint = ElectricIndigo,
                                    modifier = Modifier.size(22.dp)
                                )
                            },
                            title = "${filteringMode.label} Filtering",
                            subtitle = if (filteringMode == FilteringMode.OFF) "Shield Paused" else "Shield Active",
                            onClick = onOpenShieldPopup,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("ntp_stat_filtering")
                        )
                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .height(46.dp)
                                .background(glassBorder)
                        )
                        DashboardStatColumn(
                            icon = {
                                Icon(
                                    imageVector = Icons.Default.Extension,
                                    contentDescription = null,
                                    tint = Color(0xFFD0D6E8),
                                    modifier = Modifier.size(22.dp)
                                )
                            },
                            title = "$activeExtensionsCount Extensions",
                            subtitle = "Tap to manage",
                            onClick = { onNavigate(InternalUrls.EXTENSIONS) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("ntp_stat_extensions")
                        )
                    }
                }

                if (offlineQueue.isNotEmpty()) {
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .background(glassBg)
                                .border(1.dp, glassBorder, RoundedCornerShape(18.dp))
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Schedule, contentDescription = null, tint = ElectricIndigo, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Saved for later (${offlineQueue.size})", style = MaterialTheme.typography.titleSmall)
                            }
                            offlineQueue.take(3).forEach { qItem ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                        .clickable { onOpenQueued(qItem.id) }
                                        .padding(start = 12.dp, end = 2.dp, top = 4.dp, bottom = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = qItem.title,
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(onClick = { onRemoveQueued(qItem.id) }) {
                                        Icon(Icons.Default.Delete, contentDescription = "Remove saved item", modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                }

                // Quick Access Grid (2 rows x 4 rounded-square glassmorphic gradient tiles)
                item {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "Quick access",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        DefaultData.defaultShortcuts.chunked(4).forEach { rowItems ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                rowItems.forEach { item ->
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(16.dp))
                                            .clickable { onNavigate(item.url) }
                                            .padding(vertical = 6.dp)
                                            .testTag("ntp_shortcut_${item.title.lowercase().replace(" ", "_")}"),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        QuickAccessIconTile(
                                            url = item.url,
                                            badge = item.badge,
                                            isDarkMode = isDarkMode
                                        )
                                        Spacer(modifier = Modifier.height(7.dp))
                                        Text(
                                            text = item.title,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Bookmarks glassmorphic section
                if (bookmarks.isNotEmpty() && !isIncognito) {
                    item {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Bookmarks",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            bookmarks.take(4).forEach { bm ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(glassBg)
                                        .border(1.dp, glassBorder, RoundedCornerShape(16.dp))
                                        .clickable { onNavigate(bm.url) }
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (bm.url.contains("duckduckgo", ignoreCase = true)) {
                                        DuckDuckGoGlyph(size = 28.dp)
                                    } else {
                                        Box(
                                            modifier = Modifier
                                                .size(28.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(ElectricIndigo.copy(alpha = 0.16f)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Public,
                                                contentDescription = null,
                                                tint = ElectricIndigo,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = bm.title,
                                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = bm.url,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.Default.Star,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Bottom Glassmorphic Agent Status Banner (matches showcase)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp)
                    .padding(horizontal = 12.dp, vertical = 6.dp)
                    .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 12.dp, bottomEnd = 12.dp))
                    .background(if (isDarkMode) Color(0xE6141824) else MaterialTheme.colorScheme.surfaceContainer)
                    .border(
                        1.dp,
                        if (isDarkMode) Color(0xFF283048) else MaterialTheme.colorScheme.outlineVariant,
                        RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 12.dp, bottomEnd = 12.dp)
                    )
                    .clickable(onClick = onToggleAgentPanel)
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .testTag("ntp_agent_status_banner"),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.AutoAwesome,
                        contentDescription = null,
                        tint = if (agentRunning) MintGreen else ElectricIndigo,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (agentRunning) {
                            "Pip Pip Agent is actively running your task"
                        } else {
                            "Pip Pip Agent: Ready to assist"
                        },
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun DashboardStatColumn(
    icon: @Composable () -> Unit,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        icon()
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge.copy(
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp
            ),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}
