package com.example.ui.components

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.data.BrowserTab
import com.example.data.FilteringMode
import com.example.engine.ContentBlocker
import com.example.ui.theme.ChromeBlueContainer
import kotlin.math.roundToInt

/**
 * Matches the extension popup card seen in repository screenshots 1, 2, and 4.
 */
@Composable
fun ShieldPopupDialog(
    tab: BrowserTab,
    blockerEnabled: Boolean,
    filteringMode: FilteringMode,
    disabledHosts: Set<String>,
    totalBlockedSinceInstall: Long,
    onToggleHost: (String) -> Unit,
    onChangeFilteringMode: (FilteringMode) -> Unit,
    onOpenDashboard: () -> Unit,
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    val host = ContentBlocker.extractHost(tab.url)
    val isSiteAllowed = host.isNotEmpty() && disabledHosts.contains(host)
    val isProtecting = blockerEnabled && filteringMode != FilteringMode.OFF && !isSiteAllowed

    val popupBg = Color(0xFFECEFF6)
    val popupText = Color(0xFF1A1C28)
    val popupSub = Color(0xFF4F556B)
    val activeBlue = Color(0xFF2F64CE)

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("shield_popup_dialog"),
            shape = RoundedCornerShape(18.dp),
            color = popupBg,
            tonalElevation = 8.dp
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = if (host.isNotEmpty()) host else "extensions.chrome-scheme",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = popupText,
                    modifier = Modifier.padding(top = 14.dp, bottom = 8.dp)
                )

                HorizontalDivider(color = Color(0xFFD5DAE8))

                Spacer(modifier = Modifier.height(14.dp))

                // Prominent power toggle inspired by screenshots 1 & 4
                Box(
                    modifier = Modifier
                        .size(86.dp)
                        .clip(CircleShape)
                        .background(if (isProtecting) activeBlue.copy(alpha = 0.12f) else Color(0xFFDCE0EC))
                        .clickable {
                            if (host.isNotEmpty()) {
                                onToggleHost(host)
                            } else {
                                onChangeFilteringMode(if (filteringMode == FilteringMode.OFF) FilteringMode.OPTIMAL else FilteringMode.OFF)
                            }
                        }
                        .testTag("shield_power_toggle"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.PowerSettingsNew,
                        contentDescription = if (isProtecting) "Disable blocker for this site" else "Enable blocker",
                        tint = if (isProtecting) activeBlue else popupSub,
                        modifier = Modifier.size(54.dp)
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = when {
                        !blockerEnabled -> "uBlock Shield disabled in this profile"
                        isSiteAllowed -> "Paused on $host"
                        filteringMode == FilteringMode.OFF -> "Filtering turned off"
                        else -> "Protection active"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = if (isProtecting) activeBlue else popupSub,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(12.dp))

                // Filtering mode slider inspired by screenshot 2
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Slider(
                        value = filteringMode.level.toFloat(),
                        onValueChange = { value ->
                            val next = FilteringMode.entries.firstOrNull { it.level == value.roundToInt() }
                                ?: FilteringMode.OPTIMAL
                            onChangeFilteringMode(next)
                        },
                        valueRange = 0f..3f,
                        steps = 2,
                        colors = SliderDefaults.colors(
                            thumbColor = activeBlue,
                            activeTrackColor = activeBlue,
                            inactiveTrackColor = Color(0xFFCFD6E6)
                        ),
                        modifier = Modifier.testTag("shield_filtering_slider")
                    )
                    Text(
                        text = "filtering mode",
                        style = MaterialTheme.typography.bodySmall,
                        color = popupSub
                    )
                    Text(
                        text = filteringMode.label.lowercase(),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = activeBlue
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
                HorizontalDivider(color = Color(0xFFD5DAE8))

                // Live telemetry rows matching screenshots 1 & 4
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFFE3E7F2))
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TelemetryRow("Blocked on this page", tab.blockedCount.toString(), popupText)
                    TelemetryRow("Domains connected", "${tab.connectedDomains.size}", popupText)
                    TelemetryRow("Blocked since install", totalBlockedSinceInstall.toString(), popupText)
                }

                HorizontalDivider(color = Color(0xFFD5DAE8))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = onOpenDashboard,
                        modifier = Modifier.testTag("shield_open_dashboard")
                    ) {
                        Icon(
                            Icons.Default.Extension,
                            contentDescription = null,
                            tint = ChromeBlueContainer,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Manage", color = ChromeBlueContainer)
                    }
                    TextButton(
                        onClick = onOpenSettings,
                        modifier = Modifier.testTag("shield_open_settings")
                    ) {
                        Icon(
                            Icons.Default.Settings,
                            contentDescription = null,
                            tint = ChromeBlueContainer,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Settings", color = ChromeBlueContainer)
                    }
                }
            }
        }
    }
}

@Composable
private fun TelemetryRow(label: String, value: String, textColor: Color) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = label, style = MaterialTheme.typography.bodyMedium, color = textColor)
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = textColor
        )
    }
}
