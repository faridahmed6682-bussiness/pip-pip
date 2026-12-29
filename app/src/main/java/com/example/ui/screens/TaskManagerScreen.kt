package com.example.ui.screens

import android.os.Process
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Tab
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.BrowserExtension
import com.example.data.BrowserTab
import com.example.ui.components.PipPipLogo
import com.example.ui.components.ShieldBadgeIcon

private data class TaskRow(
    val key: String,
    val title: String,
    val memoryKb: Long,
    val cpu: String,
    val network: String,
    val processId: Int,
    val kind: String,
    val terminable: Boolean,
    val accentHex: Long = 0xFF50507A
)

/**
 * Matches the Task manager table layout from repository screenshot 5.
 */
@Composable
fun TaskManagerScreen(
    tabs: List<BrowserTab>,
    extensions: List<BrowserExtension>,
    onEndProcess: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val runtime = Runtime.getRuntime()
    val usedHeapKb = ((runtime.totalMemory() - runtime.freeMemory()) / 1024L).coerceAtLeast(18_000L)
    val basePid = remember { Process.myPid() }

    val tasks = remember(tabs, extensions, usedHeapKb) {
        buildList {
            add(
                TaskRow(
                    key = "browser",
                    title = "Browser",
                    memoryKb = usedHeapKb + 148_200L,
                    cpu = "1.0",
                    network = "0",
                    processId = basePid,
                    kind = "browser",
                    terminable = false
                )
            )
            add(
                TaskRow(
                    key = "gpu",
                    title = "GPU Process",
                    memoryKb = 87_136L,
                    cpu = "0.8",
                    network = "0",
                    processId = basePid + 104,
                    kind = "system",
                    terminable = false
                )
            )
            extensions.filter { it.enabled }.forEachIndexed { idx, ext ->
                add(
                    TaskRow(
                        key = "ext:${ext.id}",
                        title = "Extension: ${ext.name}",
                        memoryKb = ext.memoryKb.toLong(),
                        cpu = "0.0",
                        network = "0",
                        processId = ext.processId + idx,
                        kind = "ext",
                        terminable = true,
                        accentHex = ext.accentHex
                    )
                )
            }
            tabs.forEach { tab ->
                add(
                    TaskRow(
                        key = "tab:${tab.id}",
                        title = if (tab.isHibernated) {
                            "Tab (Sleeping): ${tab.title.ifBlank { tab.url }}"
                        } else {
                            "Tab: ${tab.title.ifBlank { tab.url }}"
                        },
                        memoryKb = if (tab.isHibernated) 2_400L else tab.estimatedMemoryKb.toLong() + (tab.blockedCount * 120L),
                        cpu = if (tab.isHibernated) "0.0" else if (tab.isLoading) "1.4" else "0.0",
                        network = if (tab.isHibernated) "0" else tab.connectedDomains.size.toString(),
                        processId = if (tab.isHibernated) 0 else tab.processId,
                        kind = "tab",
                        terminable = true
                    )
                )
            }
        }
    }

    var selectedKey by remember { mutableStateOf<String?>(null) }
    val selectedTask = tasks.firstOrNull { it.key == selectedKey }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 860.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.Memory, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = stringResource(R.string.task_manager_title),
                    style = MaterialTheme.typography.headlineSmall
                )
            }

            // Header columns matching screenshot 5
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Task", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(2.2f))
                Text("Memory", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                Text("CPU", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(0.65f))
                Text("Net", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(0.55f))
                Text("PID", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(0.8f))
            }
            HorizontalDivider()

            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(vertical = 4.dp)
            ) {
                items(tasks, key = { it.key }) { row ->
                    val isSelected = row.key == selectedKey
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                else Color.Transparent
                            )
                            .clickable { selectedKey = if (isSelected) null else row.key }
                            .padding(horizontal = 16.dp, vertical = 14.dp)
                            .testTag("task_row_${row.key}"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(2.2f).padding(end = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            when {
                                row.kind == "browser" -> PipPipLogo(size = 20.dp)
                                row.key == "ext:cjpalhdlnbpafiamejdnhcphjbkeiagm" ->
                                    ShieldBadgeIcon(size = 20.dp, active = true, label = "uO", tint = Color(row.accentHex))
                                row.kind == "ext" -> Icon(
                                    Icons.Default.Extension,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                row.kind == "tab" -> Icon(
                                    Icons.Default.Tab,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(18.dp)
                                )
                                else -> Icon(
                                    Icons.Default.Public,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = row.title,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                                ),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = formatKb(row.memoryKb),
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = row.cpu,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.weight(0.65f)
                        )
                        Text(
                            text = row.network,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.weight(0.55f)
                        )
                        Text(
                            text = row.processId.toString(),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(0.8f)
                        )
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                }
            }

            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 4.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.End
                ) {
                    Button(
                        onClick = {
                            val target = selectedTask ?: return@Button
                            onEndProcess(target.key)
                            selectedKey = null
                        },
                        enabled = selectedTask?.terminable == true,
                        shape = RoundedCornerShape(24.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError
                        ),
                        modifier = Modifier.testTag("task_manager_end_process")
                    ) {
                        Text("End process")
                    }
                }
            }
        }
    }
}

private fun formatKb(kb: Long): String {
    val formatted = "%,d".format(kb)
    return "${formatted}K"
}
