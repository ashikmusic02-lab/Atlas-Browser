package com.example.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.browser.DownloadPrompt
import com.example.browser.UrlClassifier
import com.example.browser.WebPermissionPrompt

@Composable
fun DownloadConfirmationDialog(
    prompt: DownloadPrompt,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.Download, contentDescription = null) },
        title = { Text("Download File?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = prompt.suggestedFileName,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                )
                Text(
                    text = "Size: ${UrlClassifier.formatBytes(prompt.contentLength)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "From: ${UrlClassifier.extractHost(prompt.url)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                modifier = Modifier.testTag("confirm_download_button")
            ) {
                Text("Download")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("cancel_download_button")
            ) {
                Text("Cancel")
            }
        }
    )
}

@Composable
fun WebPermissionDialog(
    prompt: WebPermissionPrompt,
    onAllow: () -> Unit,
    onDeny: () -> Unit
) {
    val permissionLabel = when (prompt) {
        is WebPermissionPrompt.Geolocation -> "your device location"
        is WebPermissionPrompt.MediaCapture -> when {
            prompt.needsCamera && prompt.needsMicrophone -> "your camera and microphone"
            prompt.needsCamera -> "your camera"
            else -> "your microphone"
        }
    }

    AlertDialog(
        onDismissRequest = onDeny,
        icon = {
            when (prompt) {
                is WebPermissionPrompt.Geolocation -> {
                    Icon(Icons.Default.LocationOn, contentDescription = null)
                }
                is WebPermissionPrompt.MediaCapture -> {
                    when {
                        prompt.needsCamera && prompt.needsMicrophone -> {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.Videocam, contentDescription = null)
                                Icon(Icons.Default.Mic, contentDescription = null)
                            }
                        }
                        prompt.needsCamera -> {
                            Icon(Icons.Default.Videocam, contentDescription = null)
                        }
                        else -> {
                            Icon(Icons.Default.Mic, contentDescription = null)
                        }
                    }
                }
            }
        },
        title = { Text("Site Permission Request") },
        text = {
            Text(
                text = "${UrlClassifier.extractHost(prompt.origin).ifBlank { prompt.origin }} wants to access $permissionLabel.",
                style = MaterialTheme.typography.bodyMedium
            )
        },
        confirmButton = {
            Button(
                onClick = onAllow,
                modifier = Modifier.testTag("allow_site_permission_button")
            ) {
                Text("Allow")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDeny,
                modifier = Modifier.testTag("deny_site_permission_button")
            ) {
                Text("Block")
            }
        }
    )
}

@Composable
fun AddShortcutDialog(
    onAdd: (title: String, url: String) -> Unit,
    onDismiss: () -> Unit
) {
    var title by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Quick Shortcut") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Name") },
                    placeholder = { Text("e.g. Wikipedia") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("shortcut_title_input")
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("Website URL") },
                    placeholder = { Text("e.g. wikipedia.org") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("shortcut_url_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (url.isNotBlank()) {
                        onAdd(title.trim(), url.trim())
                    }
                },
                enabled = url.isNotBlank(),
                modifier = Modifier.testTag("save_shortcut_button")
            ) {
                Text("Add")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun AddBookmarkDialog(
    initialTitle: String = "",
    initialUrl: String = "",
    onAdd: (title: String, url: String, folder: String) -> Unit,
    onDismiss: () -> Unit
) {
    var title by remember { mutableStateOf(initialTitle) }
    var url by remember { mutableStateOf(initialUrl) }
    var folder by remember { mutableStateOf("General") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Bookmark") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Title") },
                    placeholder = { Text("Page title") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("bookmark_title_input")
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("URL") },
                    placeholder = { Text("https://example.com") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("bookmark_url_input")
                )
                OutlinedTextField(
                    value = folder,
                    onValueChange = { folder = it },
                    label = { Text("Folder") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (url.isNotBlank()) {
                        onAdd(title.trim(), url.trim(), folder.trim())
                    }
                },
                enabled = url.isNotBlank(),
                modifier = Modifier.testTag("save_bookmark_button")
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun ClearBrowsingDataDialog(
    onClear: (history: Boolean, cookies: Boolean, cache: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var clearHistory by remember { mutableStateOf(true) }
    var clearCookies by remember { mutableStateOf(true) }
    var clearCache by remember { mutableStateOf(true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Clear Browsing Data") },
        text = {
            Column {
                ClearOptionRow("Browsing history", clearHistory) { clearHistory = it }
                ClearOptionRow("Cookies and site data", clearCookies) { clearCookies = it }
                ClearOptionRow("Cached images and files", clearCache) { clearCache = it }
            }
        },
        confirmButton = {
            Button(
                onClick = { onClear(clearHistory, clearCookies, clearCache) },
                enabled = clearHistory || clearCookies || clearCache,
                modifier = Modifier.testTag("confirm_clear_data_button")
            ) {
                Text("Clear Data")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun ClearOptionRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = checked, onCheckedChange = onCheckedChange)
        Spacer(modifier = Modifier.height(4.dp))
        Text(text = label, style = MaterialTheme.typography.bodyMedium)
    }
}
