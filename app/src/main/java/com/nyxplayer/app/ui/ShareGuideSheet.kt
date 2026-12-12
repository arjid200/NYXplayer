package com.nyxplayer.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nyxplayer.app.BuildConfig
import com.nyxplayer.app.share.ApkSharer
import com.nyxplayer.app.ui.theme.NyxColors
import com.nyxplayer.app.ui.theme.NyxTextStyles

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShareGuideSheet(
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var copied by remember { mutableStateOf(false) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = NyxColors.SurfaceContainer,
        contentColor = NyxColors.TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = NyxColors.TertiaryContainer,
                    border = BorderStroke(1.dp, NyxColors.Mint.copy(alpha = 0.4f)),
                    modifier = Modifier.size(44.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Android,
                            contentDescription = null,
                            tint = NyxColors.Mint,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
                Column {
                    Text(
                        text = "Share NyxPlayer",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = NyxColors.TextPrimary
                    )
                    Text(
                        text = "Universal APK • v${BuildConfig.VERSION_NAME} (all ABIs)",
                        style = NyxTextStyles.TabularMono.copy(
                            fontSize = MaterialTheme.typography.bodySmall.fontSize,
                            color = NyxColors.AzureBright
                        )
                    )
                }
            }

            // Primary Share Universal APK button
            Button(
                onClick = {
                    ApkSharer.shareInstalledApk(context)
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = NyxColors.CobaltPrimary,
                    contentColor = Color.White
                ),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, NyxColors.CobaltBright.copy(alpha = 0.45f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Share,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Share Universal APK", fontWeight = FontWeight.SemiBold)
            }

            // 3-Step Friend Quick-Start Guide
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = NyxColors.SurfaceDim),
                border = BorderStroke(1.dp, NyxColors.OutlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Friend Quick-Start Guide",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = NyxColors.TextPrimary
                    )

                    GuideStepRow(
                        stepNumber = "1",
                        title = "Get API ID & API Hash",
                        description = "Visit my.telegram.org (API development tools) to generate your own personal keys."
                    )
                    GuideStepRow(
                        stepNumber = "2",
                        title = "Create a Private Bot",
                        description = "Message @BotFather (/newbot) on Telegram and tap Start in your new bot's chat."
                    )
                    GuideStepRow(
                        stepNumber = "3",
                        title = "Paste Keys & Lock with @userinfobot",
                        description = "Enter your keys on NyxPlayer's Setup screen and paste your numeric ID from @userinfobot (or tap Detect) so only your account can send files."
                    )
                }
            }

            // Copy Guide Text button
            OutlinedButton(
                onClick = {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    val clip = ClipData.newPlainText(
                        "NyxPlayer Setup Guide",
                        ApkSharer.buildFriendQuickStartGuide()
                    )
                    clipboard.setPrimaryClip(clip)
                    copied = true
                    Toast.makeText(
                        context,
                        "Setup guide copied to clipboard",
                        Toast.LENGTH_SHORT
                    ).show()
                },
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(
                    1.dp,
                    if (copied) NyxColors.Mint.copy(alpha = 0.6f) else NyxColors.OutlineVariant
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
            ) {
                Icon(
                    imageVector = if (copied) Icons.Default.Check else Icons.Default.ContentCopy,
                    contentDescription = null,
                    tint = if (copied) NyxColors.Mint else NyxColors.AzureBright,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (copied) "Guide Copied!" else "Copy Guide Text",
                    color = if (copied) NyxColors.Mint else NyxColors.TextPrimary,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

@Composable
private fun GuideStepRow(
    stepNumber: String,
    title: String,
    description: String
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(NyxColors.PrimaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = stepNumber,
                style = NyxTextStyles.TabularMono.copy(
                    fontSize = MaterialTheme.typography.labelSmall.fontSize,
                    fontWeight = FontWeight.Bold,
                    color = NyxColors.AzureBright
                )
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = NyxColors.TextPrimary
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = NyxColors.TextSecondary
            )
        }
    }
}
