package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.TextDecrease
import androidx.compose.material.icons.filled.TextIncrease
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.agent.ReadablePageContent
import com.example.data.MascotAnimationMode

private enum class ReaderPaper(val label: String, val bg: Color, val fg: Color, val subtle: Color, val isDark: Boolean) {
    DARK("Dark", Color(0xFF141522), Color(0xFFECEEF6), Color(0xFF9EA5BF), true),
    SEPIA("Sepia", Color(0xFFF5ECE0), Color(0xFF3E3125), Color(0xFF7B6754), false),
    LIGHT("Light", Color(0xFFFAFAFC), Color(0xFF1F2330), Color(0xFF666E82), false)
}

@Composable
fun ReaderModeSheet(
    content: ReadablePageContent?,
    isLoading: Boolean,
    isDarkTheme: Boolean,
    mascotAnimationMode: MascotAnimationMode,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onClose)

    var fontSizeSp by remember { mutableFloatStateOf(17f) }
    var paper by remember(isDarkTheme) {
        mutableStateOf(if (isDarkTheme) ReaderPaper.DARK else ReaderPaper.LIGHT)
    }

    Surface(
        color = paper.bg,
        contentColor = paper.fg,
        modifier = modifier.fillMaxSize()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Reader top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PipPipMascot(
                    size = 42.dp,
                    mood = MascotMood.IDLE,
                    animationMode = mascotAnimationMode,
                    isDarkMode = paper.isDark,
                    contentDescriptionText = "Reader mode companion"
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Reader Mode",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = paper.fg
                    )
                    content?.url?.let { url ->
                        Text(
                            text = url,
                            style = MaterialTheme.typography.labelSmall,
                            color = paper.subtle,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                IconButton(
                    onClick = { fontSizeSp = (fontSizeSp - 2f).coerceAtLeast(13f) },
                    modifier = Modifier.testTag("reader_font_decrease")
                ) {
                    Icon(Icons.Default.TextDecrease, contentDescription = "Decrease font size", tint = paper.fg)
                }
                IconButton(
                    onClick = { fontSizeSp = (fontSizeSp + 2f).coerceAtMost(26f) },
                    modifier = Modifier.testTag("reader_font_increase")
                ) {
                    Icon(Icons.Default.TextIncrease, contentDescription = "Increase font size", tint = paper.fg)
                }
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.testTag("reader_close_button")
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Close Reader Mode", tint = paper.fg)
                }
            }

            // Paper selector strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ReaderPaper.entries.forEach { option ->
                    FilterChip(
                        selected = paper == option,
                        onClick = { paper = option },
                        label = { Text(option.label) },
                        modifier = Modifier.testTag("reader_paper_${option.name.lowercase()}")
                    )
                }
            }

            HorizontalDivider(color = paper.subtle.copy(alpha = 0.22f))

            when {
                isLoading -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                            Text("Extracting clean article text…", color = paper.subtle)
                        }
                    }
                }
                content == null || content.text.isBlank() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            PipPipMascot(
                                size = 104.dp,
                                mood = MascotMood.SCRATCHING_HEAD,
                                animationMode = mascotAnimationMode,
                                isDarkMode = paper.isDark
                            )
                            Text("Could not simplify this page", style = MaterialTheme.typography.titleMedium, color = paper.fg)
                            Text(
                                "Try opening an article or blog post first.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = paper.subtle
                            )
                        }
                    }
                }
                else -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState()),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 700.dp)
                                .padding(horizontal = 22.dp, vertical = 20.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            if (content.title.isNotBlank()) {
                                Text(
                                    text = content.title,
                                    style = MaterialTheme.typography.headlineSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        lineHeight = (fontSizeSp + 12f).sp
                                    ),
                                    color = paper.fg
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = paper.subtle.copy(alpha = 0.14f)
                            ) {
                                Text(
                                    text = "${content.chars} chars • Clean reading view",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = paper.subtle,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = content.text,
                                fontSize = fontSizeSp.sp,
                                lineHeight = (fontSizeSp * 1.62f).sp,
                                color = paper.fg
                            )
                            Spacer(modifier = Modifier.height(36.dp))
                        }
                    }
                }
            }
        }
    }
}
