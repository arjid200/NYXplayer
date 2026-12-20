package com.nyxplayer.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import com.nyxplayer.app.ui.theme.AppleTvColors
import androidx.compose.ui.unit.dp
import com.nyxplayer.app.storage.LocalMediaFile
import com.nyxplayer.app.tdlib.ForwardedMediaItem
import com.nyxplayer.app.ui.theme.NyxTextStyles

@Composable
fun DuplicateDownloadDialog(
    item: ForwardedMediaItem,
    onPlayExisting: () -> Unit,
    onDownloadDuplicate: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CinemaCardBg,
        titleContentColor = CinemaTextPrimary,
        textContentColor = CinemaTextMuted,
        title = {
            Text(
                text = "Already in NyxPlayer Folder",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "This file (${item.fileName}, ${formatFileSize(item.fileSize)}) is already saved in Downloads/NyxPlayer. Do you want to play the existing file or download a duplicate copy?",
                    style = MaterialTheme.typography.bodyMedium
                )
                Button(
                    onClick = onPlayExisting,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CinemaViolet,
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Play Existing", fontWeight = FontWeight.SemiBold)
                }
                OutlinedButton(
                    onClick = onDownloadDuplicate,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, CinemaCyan.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Download Duplicate", color = CinemaCyan)
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = CinemaTextMuted)
            }
        }
    )
}

@Composable
fun RenameFileDialog(
    currentName: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var nameInput by remember(currentName) { mutableStateOf(currentName) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CinemaCardBg,
        titleContentColor = CinemaTextPrimary,
        textContentColor = CinemaTextMuted,
        title = {
            Text(text = "Rename File", fontWeight = FontWeight.Bold)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "File extension will be preserved automatically if omitted.",
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedTextField(
                    value = nameInput,
                    onValueChange = { nameInput = it },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = CinemaObsidian,
                        unfocusedContainerColor = CinemaObsidian,
                        focusedBorderColor = CinemaCyan,
                        unfocusedBorderColor = CinemaHairline,
                        focusedTextColor = CinemaTextPrimary,
                        unfocusedTextColor = CinemaTextPrimary
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(nameInput.trim()) },
                enabled = nameInput.isNotBlank(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = CinemaViolet,
                    contentColor = Color.White
                )
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = CinemaTextMuted)
            }
        }
    )
}

@Composable
fun DeleteFileDialog(
    fileName: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CinemaCardBg,
        titleContentColor = CinemaTextPrimary,
        textContentColor = CinemaTextMuted,
        title = {
            Text(text = "Delete File?", fontWeight = FontWeight.Bold)
        },
        text = {
            Text(
                text = "Delete \"$fileName\" from device storage (Downloads/NyxPlayer)?",
                style = MaterialTheme.typography.bodyMedium
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = CinemaErrorRed,
                    contentColor = Color.White
                )
            ) {
                Text("Delete")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = CinemaTextMuted)
            }
        }
    )
}

@Composable
fun StorageSummaryHeader(
    localFiles: List<LocalMediaFile>,
    onRescan: () -> Unit,
    modifier: Modifier = Modifier
) {
    val totalBytes = remember(localFiles) { localFiles.sumOf { it.sizeBytes } }
    val count = localFiles.size
    val fileWord = if (count == 1) "file" else "files"

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = CinemaCardBg,
        border = BorderStroke(1.dp, CinemaHairline)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Default.Folder,
                    contentDescription = null,
                    tint = CinemaEmerald,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = "Library: ${formatFileSize(totalBytes)} across $count $fileWord",
                    style = NyxTextStyles.TabularMono.copy(
                        fontSize = MaterialTheme.typography.labelMedium.fontSize,
                        color = CinemaTextPrimary
                    )
                )
            }

            Surface(
                onClick = onRescan,
                shape = RoundedCornerShape(50),
                color = CinemaObsidian,
                border = BorderStroke(1.dp, CinemaHairline)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Rescan Folder",
                        tint = CinemaCyan,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = "Rescan",
                        style = MaterialTheme.typography.labelSmall,
                        color = CinemaCyan
                    )
                }
            }
        }
    }
}

@Composable
fun CancelDownloadConfirmDialog(
    fileName: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppleTvColors.CardSurface,
        titleContentColor = AppleTvColors.TextPrimary,
        textContentColor = AppleTvColors.TextSecondary,
        shape = RoundedCornerShape(18.dp),
        title = {
            Text(
                text = "Cancel Download?",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Text(
                text = "This will stop the download and remove partial data for $fileName."
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    text = "Cancel Download",
                    fontWeight = FontWeight.SemiBold,
                    color = AppleTvColors.ErrorRed
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = "Keep",
                    fontWeight = FontWeight.Medium,
                    color = AppleTvColors.TextPrimary
                )
            }
        }
    )
}
