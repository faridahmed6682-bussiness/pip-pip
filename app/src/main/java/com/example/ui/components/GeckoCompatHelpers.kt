package com.example.ui.components

import android.app.DatePickerDialog
import android.app.DownloadManager
import android.app.TimePickerDialog
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.URLUtil
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.engine.BrowserCompatPolicy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.WebResponse
import java.io.InputStream
import java.util.Calendar
import java.util.Locale

data class PendingMediaPermission(
    val host: String,
    val video: GeckoSession.PermissionDelegate.MediaSource?,
    val audio: GeckoSession.PermissionDelegate.MediaSource?,
    val callback: GeckoSession.PermissionDelegate.MediaCallback
) {
    val label: String
        get() = when {
            video != null && audio != null -> "camera and microphone"
            video != null -> "camera"
            audio != null -> "microphone"
            else -> "media device"
        }
}

data class PendingAuthPrompt(
    val title: String,
    val message: String,
    val passwordOnly: Boolean,
    val initialUser: String,
    val result: GeckoResult<GeckoSession.PromptDelegate.PromptResponse>,
    val prompt: GeckoSession.PromptDelegate.AuthPrompt
)

data class PendingDateTimePrompt(
    val type: Int,
    val title: String,
    val defaultValue: String,
    val result: GeckoResult<GeckoSession.PromptDelegate.PromptResponse>,
    val prompt: GeckoSession.PromptDelegate.DateTimePrompt
)

@Composable
fun GeckoMediaPermissionDialog(
    pending: PendingMediaPermission,
    onAllow: () -> Unit,
    onDeny: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDeny,
        title = { Text("Camera / Mic request") },
        text = { Text("${pending.host} wants to use your ${pending.label}.") },
        confirmButton = {
            TextButton(onClick = onAllow) { Text("Allow") }
        },
        dismissButton = {
            TextButton(onClick = onDeny) { Text("Deny") }
        }
    )
}

@Composable
fun GeckoAuthPromptDialog(
    pending: PendingAuthPrompt,
    onDismiss: () -> Unit,
    onSubmit: (user: String, pass: String) -> Unit
) {
    var username by remember(pending) { mutableStateOf(pending.initialUser) }
    var password by remember(pending) { mutableStateOf("") }
    var revealPass by remember(pending) { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(pending.title.ifBlank { "Sign in" }) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (pending.message.isNotBlank()) {
                    Text(
                        text = pending.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (!pending.passwordOnly) {
                    OutlinedTextField(
                        value = username,
                        onValueChange = { username = it },
                        label = { Text("Username") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Password") },
                    singleLine = true,
                    visualTransformation = if (revealPass) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        IconButton(onClick = { revealPass = !revealPass }) {
                            Icon(
                                imageVector = if (revealPass) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = if (revealPass) "Hide password" else "Show password"
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSubmit(username, password) }) { Text("Sign in") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun GeckoDateTimePromptDialog(
    pending: PendingDateTimePrompt,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    val context = LocalContext.current
    var value by remember(pending) { mutableStateOf(pending.defaultValue) }

    val hint = when (pending.type) {
        GeckoSession.PromptDelegate.DateTimePrompt.Type.DATE -> "YYYY-MM-DD"
        GeckoSession.PromptDelegate.DateTimePrompt.Type.TIME -> "HH:mm"
        GeckoSession.PromptDelegate.DateTimePrompt.Type.MONTH -> "YYYY-MM"
        GeckoSession.PromptDelegate.DateTimePrompt.Type.WEEK -> "YYYY-Www"
        else -> "YYYY-MM-DDTHH:mm"
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(pending.title.ifBlank { "Select date / time" }) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it },
                    label = { Text(hint) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (pending.type == GeckoSession.PromptDelegate.DateTimePrompt.Type.DATE ||
                        pending.type == GeckoSession.PromptDelegate.DateTimePrompt.Type.DATETIME_LOCAL
                    ) {
                        OutlinedButton(
                            onClick = {
                                val cal = Calendar.getInstance()
                                val dateParts = value.substringBefore('T').split('-')
                                val year = dateParts.getOrNull(0)?.toIntOrNull() ?: cal.get(Calendar.YEAR)
                                val month = ((dateParts.getOrNull(1)?.toIntOrNull() ?: (cal.get(Calendar.MONTH) + 1)) - 1).coerceIn(0, 11)
                                val day = (dateParts.getOrNull(2)?.toIntOrNull() ?: cal.get(Calendar.DAY_OF_MONTH)).coerceIn(1, 31)
                                DatePickerDialog(context, { _, y, m, d ->
                                    val dateStr = String.format(Locale.US, "%04d-%02d-%02d", y, m + 1, d)
                                    value = if (pending.type == GeckoSession.PromptDelegate.DateTimePrompt.Type.DATETIME_LOCAL) {
                                        val timeSuffix = value.substringAfter('T', "12:00").ifBlank { "12:00" }
                                        "${dateStr}T$timeSuffix"
                                    } else {
                                        dateStr
                                    }
                                }, year, month, day).show()
                            }
                        ) {
                            Icon(Icons.Default.CalendarMonth, contentDescription = null)
                            Text(" Pick date")
                        }
                    }
                    if (pending.type == GeckoSession.PromptDelegate.DateTimePrompt.Type.TIME ||
                        pending.type == GeckoSession.PromptDelegate.DateTimePrompt.Type.DATETIME_LOCAL
                    ) {
                        OutlinedButton(
                            onClick = {
                                val cal = Calendar.getInstance()
                                val timePart = if (value.contains('T')) value.substringAfter('T') else value
                                val hm = timePart.split(':')
                                val hour = (hm.getOrNull(0)?.toIntOrNull() ?: cal.get(Calendar.HOUR_OF_DAY)).coerceIn(0, 23)
                                val minute = (hm.getOrNull(1)?.toIntOrNull() ?: cal.get(Calendar.MINUTE)).coerceIn(0, 59)
                                TimePickerDialog(context, { _, h, m ->
                                    val timeStr = String.format(Locale.US, "%02d:%02d", h, m)
                                    value = if (pending.type == GeckoSession.PromptDelegate.DateTimePrompt.Type.DATETIME_LOCAL) {
                                        val datePrefix = value.substringBefore('T').ifBlank {
                                            String.format(
                                                Locale.US,
                                                "%04d-%02d-%02d",
                                                cal.get(Calendar.YEAR),
                                                cal.get(Calendar.MONTH) + 1,
                                                cal.get(Calendar.DAY_OF_MONTH)
                                            )
                                        }
                                        "${datePrefix}T$timeStr"
                                    } else {
                                        timeStr
                                    }
                                }, hour, minute, true).show()
                            }
                        ) {
                            Icon(Icons.Default.Schedule, contentDescription = null)
                            Text(" Pick time")
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(value.trim()) }) { Text("Set") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

/**
 * Handles downloads reliably including authenticated sessions (forwarding Cookie, User-Agent,
 * Referer, Authorization) and falling back to direct stream saving via MediaStore.Downloads
 * for blob:/data: responses or DownloadManager failures.
 */
fun enqueueSmartDownload(
    context: Context,
    scope: CoroutineScope,
    response: WebResponse,
    refererFallback: String,
    onDownloadStarted: (downloadManagerId: Long, fileName: String, url: String, mimeType: String) -> Unit,
    onNotice: (String) -> Unit
) {
    val url = response.uri
    val contentDisposition = headerIgnoreCase(response.headers, "content-disposition")
    val rawMime = headerIgnoreCase(response.headers, "content-type").ifBlank { "application/octet-stream" }
    val mimeType = rawMime.substringBefore(';').trim().ifBlank { "application/octet-stream" }
    val guessed = URLUtil.guessFileName(url, contentDisposition, mimeType)
    val fileName = BrowserCompatPolicy.sanitizeDownloadFileName(guessed)

    val isHttp = url.startsWith("http://") || url.startsWith("https://")
    if (isHttp) {
        val enqueued = runCatching {
            val req = DownloadManager.Request(Uri.parse(url)).apply {
                setMimeType(mimeType)
                setTitle(fileName)
                setDescription("Downloading via Pip Pip")
                setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)

                val referer = headerIgnoreCase(response.headers, "referer").ifBlank { refererFallback }
                if (referer.startsWith("http")) addRequestHeader("Referer", referer)

                val cookie = headerIgnoreCase(response.headers, "cookie")
                if (cookie.isNotBlank()) addRequestHeader("Cookie", cookie)

                val userAgent = headerIgnoreCase(response.headers, "user-agent")
                if (userAgent.isNotBlank()) addRequestHeader("User-Agent", userAgent)

                val auth = headerIgnoreCase(response.headers, "authorization")
                if (auth.isNotBlank()) addRequestHeader("Authorization", auth)
            }
            val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val downloadId = dm.enqueue(req)
            onDownloadStarted(downloadId, fileName, url, mimeType)
            true
        }.getOrDefault(false)

        if (enqueued) return
    }

    val bodyStream = response.body
    if (bodyStream != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        scope.launch {
            val ok = saveStreamToMediaStoreDownloads(context, bodyStream, fileName, mimeType)
            if (ok) {
                onNotice("Saved $fileName to Downloads")
            } else {
                onNotice("Download failed for $fileName")
            }
        }
        return
    }

    onNotice(
        if (url.startsWith("blob:") || url.startsWith("data:")) {
            "This download uses client-side blob storage — try Open in Chrome tab if it does not save."
        } else {
            "Download failed for $fileName"
        }
    )
}

private fun headerIgnoreCase(headers: Map<String, String>, key: String): String {
    return headers.entries.firstOrNull { it.key.equals(key, ignoreCase = true) }?.value.orEmpty()
}

private suspend fun saveStreamToMediaStoreDownloads(
    context: Context,
    stream: InputStream,
    fileName: String,
    mimeType: String
): Boolean = withContext(Dispatchers.IO) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return@withContext false
    val resolver = context.contentResolver
    val values = ContentValues().apply {
        put(MediaStore.Downloads.DISPLAY_NAME, fileName)
        put(MediaStore.Downloads.MIME_TYPE, mimeType)
        put(MediaStore.Downloads.IS_PENDING, 1)
    }
    val itemUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return@withContext false
    return@withContext runCatching {
        resolver.openOutputStream(itemUri)?.use { out ->
            stream.use { input ->
                input.copyTo(out)
            }
        } ?: error("Output stream unavailable")
        values.clear()
        values.put(MediaStore.Downloads.IS_PENDING, 0)
        resolver.update(itemUri, values, null, null)
        true
    }.getOrElse {
        runCatching { resolver.delete(itemUri, null, null) }
        false
    }
}
