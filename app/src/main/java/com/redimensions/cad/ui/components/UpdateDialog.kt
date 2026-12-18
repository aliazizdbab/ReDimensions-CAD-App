package com.redimensions.cad.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.redimensions.cad.util.AppStrings
import com.redimensions.cad.util.GitHubUpdateManager
import com.redimensions.cad.util.UpdateInfo
import kotlinx.coroutines.launch

@Composable
fun UpdateAvailableDialog(
    strings: AppStrings,
    info: UpdateInfo,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var isDownloading by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var statusMessage by remember { mutableStateOf<String?>(null) }

    val sizeMb = if (info.apkSizeBytes > 0) {
        String.format("%.1f MB", info.apkSizeBytes / (1024.0 * 1024.0))
    } else ""

    AlertDialog(
        onDismissRequest = { if (!isDownloading) onDismiss() },
        icon = { Icon(Icons.Default.SystemUpdate, contentDescription = null) },
        title = { Text("${strings.updateAvailableTitle} (${info.versionTag})") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (sizeMb.isNotEmpty()) {
                    Text(
                        text = "${info.title} • $sizeMb",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                if (info.releaseNotes.isNotBlank()) {
                    Text(
                        text = info.releaseNotes,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                if (isDownloading) {
                    Text(
                        text = "${strings.downloadingUpdate} ${(progress * 100).toInt()}%",
                        style = MaterialTheme.typography.labelMedium
                    )
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                statusMessage?.let { msg ->
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !isDownloading,
                onClick = {
                    scope.launch {
                        isDownloading = true
                        statusMessage = null
                        progress = 0f
                        runCatching {
                            val apk = GitHubUpdateManager.downloadApk(
                                context = context,
                                downloadUrl = info.apkDownloadUrl,
                                onProgress = { p -> progress = p }
                            )
                            val launched = GitHubUpdateManager.installApk(context, apk)
                            if (!launched) {
                                statusMessage = strings.installPermissionHint
                            } else {
                                onDismiss()
                            }
                        }.onFailure { err ->
                            statusMessage = err.message ?: "Download failed"
                        }
                        isDownloading = false
                    }
                }
            ) {
                Text(strings.updateNow)
            }
        },
        dismissButton = {
            if (!isDownloading) {
                TextButton(onClick = onDismiss) { Text(strings.later) }
            }
        }
    )
}
