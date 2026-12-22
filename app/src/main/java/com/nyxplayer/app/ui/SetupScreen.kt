package com.nyxplayer.app.ui

import android.app.Activity
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nyxplayer.app.R
import com.nyxplayer.app.data.AuthMode
import com.nyxplayer.app.data.UserCredentials
import com.nyxplayer.app.tdlib.AuthPromptState
import com.nyxplayer.app.tdlib.ConnectionState
import com.nyxplayer.app.ui.theme.AppleTvColors
import com.nyxplayer.app.ui.theme.NyxTextStyles
import com.nyxplayer.app.ui.theme.frostedGlass
import com.nyxplayer.app.util.DeviceProfile
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.first

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SetupScreen(
    initialCredentials: UserCredentials?,
    connectionState: ConnectionState,
    canNavigateBack: Boolean,
    onBack: () -> Unit,
    onSaveAndConnect: (UserCredentials) -> Unit,
    onClearCredentials: () -> Unit,
    modifier: Modifier = Modifier,
    detectedSenderIds: SharedFlow<Long>? = null,
    authPromptState: AuthPromptState = AuthPromptState.None,
    onSubmitAuthCode: (String) -> Unit = {},
    onSubmitAuthPassword: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    DisposableEffect(context) {
        val window = (context as? Activity)?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    var apiIdText by rememberSaveable(initialCredentials) {
        mutableStateOf(initialCredentials?.apiId?.toString().orEmpty())
    }
    var apiHashText by rememberSaveable(initialCredentials) {
        mutableStateOf(initialCredentials?.apiHash.orEmpty())
    }
    var authMode by rememberSaveable(initialCredentials) {
        mutableStateOf(initialCredentials?.authMode ?: AuthMode.BOT)
    }
    var botTokenText by rememberSaveable(initialCredentials) {
        mutableStateOf(initialCredentials?.botToken.orEmpty())
    }
    var phoneNumberText by rememberSaveable(initialCredentials) {
        mutableStateOf(initialCredentials?.phoneNumber.orEmpty())
    }
    var otpCodeText by rememberSaveable { mutableStateOf("") }
    var twoFaPasswordText by rememberSaveable { mutableStateOf("") }
    var showTwoFaPassword by rememberSaveable { mutableStateOf(false) }
    var allowedUserIdText by rememberSaveable(initialCredentials) {
        val primary = initialCredentials?.allowedUserId?.takeIf { it > 0L }?.toString()
        val secondary = initialCredentials?.secondaryAllowedUserIds
            ?.filter { it > 0L }
            ?.joinToString(", ")
            .orEmpty()
        mutableStateOf(listOfNotNull(primary, secondary.takeIf { it.isNotBlank() }).joinToString(", "))
    }

    var lockEnabled by rememberSaveable(initialCredentials) {
        mutableStateOf((initialCredentials?.allowedUserId ?: 0L) > 0L)
    }
    var showApiHash by rememberSaveable { mutableStateOf(false) }
    var showBotToken by rememberSaveable { mutableStateOf(false) }
    var validationError by rememberSaveable { mutableStateOf<String?>(null) }
    var guideExpanded by rememberSaveable { mutableStateOf(initialCredentials == null) }
    var showShareGuide by rememberSaveable { mutableStateOf(false) }
    var isWaitingForAutoDetect by rememberSaveable { mutableStateOf(false) }
    var autoDetectedMessage by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(isWaitingForAutoDetect, detectedSenderIds) {
        if (isWaitingForAutoDetect && detectedSenderIds != null) {
            val capturedId = detectedSenderIds.first { it > 0L }
            val existingIds = allowedUserIdText.split(',')
                .mapNotNull { it.trim().toLongOrNull() }
                .filter { it > 0L }
            val merged = (listOf(capturedId) + existingIds.filter { it != capturedId })
                .distinct()
                .joinToString(", ")
            allowedUserIdText = merged
            lockEnabled = true
            isWaitingForAutoDetect = false
            autoDetectedMessage = "Locked to ID: $capturedId"
        }
    }

    val isConnecting = connectionState is ConnectionState.Connecting
    val parsedIds = remember(allowedUserIdText, lockEnabled) {
        if (!lockEnabled) emptyList()
        else allowedUserIdText.split(',').mapNotNull { it.trim().toLongOrNull() }.filter { it > 0L }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(AppleTvColors.Background)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // Top Bar: Back pill + Share button
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (canNavigateBack) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .frostedGlass(CircleShape)
                                .clickable(onClick = onBack),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Back",
                                tint = AppleTvColors.TextPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    Text(
                        text = "Bot & Account",
                        fontSize = 30.sp,
                        fontWeight = FontWeight.Bold,
                        color = AppleTvColors.TextPrimary
                    )
                }

                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .frostedGlass(CircleShape)
                        .clickable { showShareGuide = true },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Share,
                        contentDescription = "Share App",
                        tint = AppleTvColors.TextPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            if (DeviceProfile.isTelevision(context)) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0xFF1A1D26),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "TV Tip: You can type into any focused field from your PC using: adb shell input text \"VALUE\" (or bake keys into secrets.properties at build time).",
                        color = AppleTvColors.TextSecondary,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    )
                }
            }

            if (initialCredentials == null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(AppleTvColors.CardSurface),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_launcher_foreground),
                            contentDescription = "NyxPlayer",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    Text(
                        text = "Connect Your Private Telegram Bot",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = AppleTvColors.TextPrimary,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = "Keys stay encrypted in Android Keystore. No phone login required.",
                        fontSize = 13.sp,
                        color = AppleTvColors.TextSecondary,
                        textAlign = TextAlign.Center
                    )
                }
            }

            // Section 1: TELEGRAM BOT & SECURITY
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "TELEGRAM BOT & SECURITY",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AppleTvColors.TextSecondary,
                    letterSpacing = 0.6.sp,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = AppleTvColors.CardSurface,
                    border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.10f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        AppleTvInputRow(
                            label = "API ID",
                            value = apiIdText,
                            onValueChange = {
                                apiIdText = it.filter { ch -> ch.isDigit() }
                                validationError = null
                            },
                            placeholder = "12345678",
                            keyboardType = KeyboardType.Number
                        )
                        AppleTvHairline()

                        AppleTvInputRow(
                            label = "API Hash",
                            value = apiHashText,
                            onValueChange = {
                                apiHashText = it.trim()
                                validationError = null
                            },
                            placeholder = "32-char hex string",
                            isSecret = true,
                            revealed = showApiHash,
                            onToggleReveal = { showApiHash = !showApiHash }
                        )
                        AppleTvHairline()

                        // Login Mode Toggle (Bot Token vs Phone Number)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Login Mode",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium,
                                color = AppleTvColors.TextPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            AuthMode.entries.forEach { mode ->
                                val selected = authMode == mode
                                Surface(
                                    onClick = {
                                        authMode = mode
                                        validationError = null
                                    },
                                    shape = RoundedCornerShape(50),
                                    color = if (selected) AppleTvColors.TextPrimary else AppleTvColors.SecondarySurface,
                                    modifier = Modifier.bounceClick(targetScale = 0.95f)
                                ) {
                                    Text(
                                        text = if (mode == AuthMode.BOT) "Bot Token" else "Phone",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (selected) AppleTvColors.Background else AppleTvColors.TextSecondary,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                        AppleTvHairline()

                        if (authMode == AuthMode.BOT) {
                            AppleTvInputRow(
                                label = "Bot Token",
                                value = botTokenText,
                                onValueChange = {
                                    botTokenText = it.trim()
                                    validationError = null
                                },
                                placeholder = "123456:ABC-DEF...",
                                isSecret = true,
                                revealed = showBotToken,
                                onToggleReveal = { showBotToken = !showBotToken }
                            )
                        } else {
                            AppleTvInputRow(
                                label = "Phone Number",
                                value = phoneNumberText,
                                onValueChange = {
                                    phoneNumberText = it.filter { ch -> ch.isDigit() || ch == '+' }
                                    validationError = null
                                },
                                placeholder = "+919876543210",
                                keyboardType = KeyboardType.Phone
                            )
                        }
                        AppleTvHairline()

                        // User ID Security Lock Switch Row
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = "User ID Lock",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = AppleTvColors.TextPrimary
                                )
                                if (parsedIds.isNotEmpty()) {
                                    Surface(
                                        shape = CircleShape,
                                        color = AppleTvColors.Emerald.copy(alpha = 0.18f)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Lock,
                                                contentDescription = null,
                                                tint = AppleTvColors.Emerald,
                                                modifier = Modifier.size(11.dp)
                                            )
                                            Text(
                                                text = "Locked",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = AppleTvColors.Emerald
                                            )
                                        }
                                    }
                                }
                            }
                            Switch(
                                checked = lockEnabled,
                                onCheckedChange = { enabled ->
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    lockEnabled = enabled
                                },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color.White,
                                    checkedTrackColor = AppleTvColors.Emerald,
                                    uncheckedThumbColor = Color.White,
                                    uncheckedTrackColor = Color(0xFF39393D),
                                    uncheckedBorderColor = Color.Transparent
                                )
                            )
                        }

                        if (lockEnabled) {
                            AppleTvHairline()
                            AppleTvInputRow(
                                label = "Allowed IDs",
                                value = allowedUserIdText,
                                onValueChange = {
                                    allowedUserIdText = it.filter { ch -> ch.isDigit() || ch == ',' || ch == ' ' }
                                    autoDetectedMessage = null
                                },
                                placeholder = "e.g. 987654321",
                                keyboardType = KeyboardType.Number,
                                trailingAction = if (connectionState is ConnectionState.Connected) {
                                    {
                                        Surface(
                                            onClick = {
                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                autoDetectedMessage = null
                                                isWaitingForAutoDetect = !isWaitingForAutoDetect
                                            },
                                            shape = CircleShape,
                                            color = Color.White.copy(alpha = 0.12f)
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Sensors,
                                                    contentDescription = null,
                                                    tint = AppleTvColors.CyanAccent,
                                                    modifier = Modifier.size(14.dp)
                                                )
                                                Text(
                                                    text = if (isWaitingForAutoDetect) "Listening..." else "Auto-Detect",
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = AppleTvColors.TextPrimary
                                                )
                                            }
                                        }
                                    }
                                } else null
                            )
                        }
                    }
                }

                if (autoDetectedMessage != null) {
                    Text(
                        text = autoDetectedMessage!!,
                        fontSize = 12.sp,
                        color = AppleTvColors.Emerald,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }
            }

            // Status / Error Banner
            val errorMsg = validationError ?: (connectionState as? ConnectionState.Error)?.message
            if (errorMsg != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = AppleTvColors.ErrorRed.copy(alpha = 0.14f),
                    border = BorderStroke(0.5.dp, AppleTvColors.ErrorRed.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = errorMsg,
                        fontSize = 13.sp,
                        color = AppleTvColors.ErrorRed,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    )
                }
            } else if (connectionState is ConnectionState.Connected) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(horizontal = 4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = AppleTvColors.Emerald,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Telegram Bot Connected",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = AppleTvColors.Emerald
                    )
                }
            }

            // Crisp White Pill Save & Reconnect Button
            Button(
                onClick = {
                    val apiId = apiIdText.trim().toIntOrNull()
                    val apiHash = apiHashText.trim()
                    val botToken = botTokenText.trim()
                    val phoneNumber = phoneNumberText.trim()
                    if (apiId == null || apiId <= 0) {
                        validationError = "Enter a valid numeric API ID."
                        return@Button
                    }
                    if (apiHash.length < 16) {
                        validationError = "Enter a valid API Hash."
                        return@Button
                    }
                    if (authMode == AuthMode.BOT && !botToken.contains(":")) {
                        validationError = "Enter a valid Bot Token from @BotFather."
                        return@Button
                    }
                    if (authMode == AuthMode.PHONE && phoneNumber.length < 7) {
                        validationError = "Enter your phone number in international format (e.g. +91...)."
                        return@Button
                    }
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    val primaryId = parsedIds.firstOrNull() ?: 0L
                    val secondaryIds = parsedIds.drop(1).toSet()
                    onSaveAndConnect(
                        UserCredentials(
                            apiId = apiId,
                            apiHash = apiHash,
                            botToken = if (authMode == AuthMode.BOT) botToken else "",
                            allowedUserId = primaryId,
                            secondaryAllowedUserIds = secondaryIds,
                            authMode = authMode,
                            phoneNumber = if (authMode == AuthMode.PHONE) phoneNumber else ""
                        )
                    )
                },
                enabled = !isConnecting,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = AppleTvColors.TextPrimary,
                    contentColor = AppleTvColors.Background
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
            ) {
                if (isConnecting) {
                    CircularProgressIndicator(
                        color = AppleTvColors.Background,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Text("Connecting...", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                } else {
                    Text("Save & Reconnect", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }
            }

            if (authPromptState is AuthPromptState.WaitCode) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = AppleTvColors.CardSurface,
                    border = BorderStroke(0.5.dp, AppleTvColors.CyanAccent.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Enter Telegram Login Code",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = AppleTvColors.TextPrimary
                        )
                        AppleTvInputRow(
                            label = "OTP Code",
                            value = otpCodeText,
                            onValueChange = { otpCodeText = it.filter { ch -> ch.isDigit() } },
                            placeholder = "12345",
                            keyboardType = KeyboardType.Number
                        )
                        Button(
                            onClick = {
                                if (otpCodeText.isNotBlank()) {
                                    onSubmitAuthCode(otpCodeText)
                                    otpCodeText = ""
                                }
                            },
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AppleTvColors.TextPrimary,
                                contentColor = AppleTvColors.Background
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Verify Code", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            if (authPromptState is AuthPromptState.WaitPassword) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = AppleTvColors.CardSurface,
                    border = BorderStroke(0.5.dp, AppleTvColors.CyanAccent.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Two-Step Verification Password",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = AppleTvColors.TextPrimary
                        )
                        if (authPromptState.passwordHint.isNotBlank()) {
                            Text(
                                text = "Hint: ${authPromptState.passwordHint}",
                                fontSize = 12.sp,
                                color = AppleTvColors.TextSecondary
                            )
                        }
                        AppleTvInputRow(
                            label = "2FA Password",
                            value = twoFaPasswordText,
                            onValueChange = { twoFaPasswordText = it },
                            placeholder = "Cloud password",
                            isSecret = true,
                            revealed = showTwoFaPassword,
                            onToggleReveal = { showTwoFaPassword = !showTwoFaPassword }
                        )
                        Button(
                            onClick = {
                                if (twoFaPasswordText.isNotEmpty()) {
                                    onSubmitAuthPassword(twoFaPasswordText)
                                    twoFaPasswordText = ""
                                }
                            },
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AppleTvColors.TextPrimary,
                                contentColor = AppleTvColors.Background
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Unlock Account", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // Expandable 3-Step Setup Guide
            Surface(
                onClick = { guideExpanded = !guideExpanded },
                shape = RoundedCornerShape(16.dp),
                color = AppleTvColors.CardSurface,
                border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.10f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.HelpOutline,
                                contentDescription = null,
                                tint = AppleTvColors.TextPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Quick-Start Setup Guide",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = AppleTvColors.TextPrimary
                            )
                        }
                        Icon(
                            imageVector = if (guideExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = null,
                            tint = AppleTvColors.TextSecondary
                        )
                    }
                    AnimatedVisibility(visible = guideExpanded) {
                        Column(
                            modifier = Modifier.padding(top = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "1. Visit my.telegram.org -> API development tools to copy your API ID & API Hash.",
                                fontSize = 13.sp,
                                color = AppleTvColors.TextSecondary
                            )
                            Text(
                                text = "2. Message @BotFather with /newbot to get your Bot Token, then tap Start in your new bot's chat.",
                                fontSize = 13.sp,
                                color = AppleTvColors.TextSecondary
                            )
                            Text(
                                text = "3. Get your numeric User ID from @userinfobot (or tap Auto-Detect) to lock your bot.",
                                fontSize = 13.sp,
                                color = AppleTvColors.TextSecondary
                            )
                        }
                    }
                }
            }

            if (initialCredentials != null) {
                Surface(
                    onClick = onClearCredentials,
                    shape = RoundedCornerShape(16.dp),
                    color = AppleTvColors.CardSurface,
                    border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.10f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = null,
                            tint = AppleTvColors.ErrorRed,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Clear Saved Credentials",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = AppleTvColors.ErrorRed
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
        }
    }

    if (showShareGuide) {
        ShareGuideSheet(onDismiss = { showShareGuide = false })
    }
}

@Composable
internal fun AppleTvInputRow(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    keyboardType: KeyboardType = KeyboardType.Text,
    isSecret: Boolean = false,
    revealed: Boolean = true,
    onToggleReveal: (() -> Unit)? = null,
    trailingAction: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            color = AppleTvColors.TextPrimary,
            modifier = Modifier.width(104.dp)
        )
        Box(modifier = Modifier.weight(1f)) {
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    fontSize = 14.sp,
                    color = AppleTvColors.TextSecondary.copy(alpha = 0.65f)
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = NyxTextStyles.TabularMono.copy(
                    fontSize = 14.sp,
                    color = AppleTvColors.TextPrimary
                ),
                cursorBrush = SolidColor(AppleTvColors.TextPrimary),
                keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
                visualTransformation = if (isSecret && !revealed) {
                    PasswordVisualTransformation()
                } else {
                    VisualTransformation.None
                },
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (trailingAction != null) {
            Spacer(Modifier.width(8.dp))
            trailingAction()
        }
        if (isSecret && onToggleReveal != null) {
            IconButton(
                onClick = onToggleReveal,
                modifier = Modifier.size(28.dp)
            ) {
                Icon(
                    imageVector = if (revealed) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                    contentDescription = if (revealed) "Hide" else "Show",
                    tint = AppleTvColors.TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
internal fun AppleTvHairline() {
    HorizontalDivider(
        thickness = 0.5.dp,
        color = Color.White.copy(alpha = 0.10f),
        modifier = Modifier.padding(start = 16.dp)
    )
}
