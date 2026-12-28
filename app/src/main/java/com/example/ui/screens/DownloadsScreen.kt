package com.example.ui.screens

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.DownloadRecord
import com.example.data.DownloadStatus
import com.example.data.MascotAnimationMode
import com.example.ui.components.MascotMood
import com.example.ui.components.PipPipMascot
import com.example.ui.theme.SafeGreen
import java.text.DateFormat
import java.util.Date

@Composable
fun DownloadsScreen(
    downloads: List<DownloadRecord>,
    mascotAnimationMode: MascotAnimationMode,
    isDarkMode: Boolean,
    isIncognito: Boolean,
    onDelete: (String) -> Unit,
    onClearAll: () -> Unit,
    onNotice: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val hasCompleted = downloads.any { it.status == DownloadStatus.COMPLETED }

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
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Download,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Downloads", style = MaterialTheme.typography.headlineSmall)
                    }
                    OutlinedButton(
                        onClick = onClearAll,
                        enabled = downloads.isNotEmpty(),
                        modifier = Modifier.testTag("downloads_clear_button")
                    ) {
                        Icon(Icons.Default.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Clear")
                    }
                }
            }

            if (downloads.isEmpty()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            PipPipMascot(
                                size = 112.dp,
                                mood = MascotMood.HOLDING_NOTEBOOK,
                                animationMode = mascotAnimationMode,
                                isDarkMode = isDarkMode,
                                isIncognito = isIncognito,
                                contentDescriptionText = "Cat holding notebook for empty downloads"
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text("No downloads yet", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Files you download appear here with status updates.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                if (hasCompleted) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                PipPipMascot(
                                    size = 54.dp,
                                    mood = MascotMood.WAVE_THUMBS_UP,
                                    animationMode = mascotAnimationMode,
                                    isDarkMode = isDarkMode,
                                    isIncognito = isIncognito
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = "Nice! Your completed downloads are ready to open.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }

                items(downloads, key = { it.id }) { item ->
                    val timeLabel = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                        .format(Date(item.timestamp))
                    val statusColor = when (item.status) {
                        DownloadStatus.COMPLETED -> SafeGreen
                        DownloadStatus.FAILED -> MaterialTheme.colorScheme.error
                        DownloadStatus.QUEUED -> MaterialTheme.colorScheme.primary
                    }
                    val statusIcon = when (item.status) {
                        DownloadStatus.COMPLETED -> Icons.Default.CheckCircle
                        DownloadStatus.FAILED -> Icons.Default.ErrorOutline
                        DownloadStatus.QUEUED -> Icons.Default.Schedule
                    }

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = item.status == DownloadStatus.COMPLETED) {
                                openDownloadedFile(context, item, onNotice)
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = statusIcon,
                                contentDescription = item.status.label,
                                tint = statusColor,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.fileName,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${item.status.label} • $timeLabel",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = statusColor
                                )
                                Text(
                                    text = item.url,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(
                                onClick = { onDelete(item.id) },
                                modifier = Modifier.testTag("download_delete_${item.id}")
                            ) {
                                Icon(Icons.Default.Delete, contentDescription = "Remove download entry", modifier = Modifier.size(20.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun openDownloadedFile(
    context: Context,
    record: DownloadRecord,
    onNotice: (String) -> Unit
) {
    if (record.downloadManagerId <= 0L) {
        onNotice("File saved in Downloads folder.")
        return
    }
    runCatching {
        val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val uri = dm.getUriForDownloadedFile(record.downloadManagerId)
        if (uri == null) {
            onNotice("File could not be found in Downloads.")
            return
        }
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, record.mimeType.ifBlank { "*/*" })
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }.onFailure {
        onNotice("No app available to open ${record.fileName}.")
    }
}
