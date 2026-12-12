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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nyxplayer.app.R
import com.nyxplayer.app.data.UserCredentials
import com.nyxplayer.app.tdlib.ConnectionState
import com.nyxplayer.app.ui.theme.NyxColors
import com.nyxplayer.app.ui.theme.NyxTextStyles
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
    detectedSenderIds: SharedFlow<Long>? = null
) {
    val context = LocalContext.current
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
    var botTokenText by rememberSaveable(initialCredentials) {
        mutableStateOf(initialCredentials?.botToken.orEmpty())
    }
    var allowedUserIdText by rememberSaveable(initialCredentials) {
        mutableStateOf(
            initialCredentials?.allowedUserId
                ?.takeIf { it != 0L }
                ?.toString()
                .orEmpty()
        )
    }
    var secondaryUserIdsText by rememberSaveable(initialCredentials) {
        mutableStateOf(
            initialCredentials?.secondaryAllowedUserIds
                ?.filter { it > 0L }
                ?.joinToString(", ")
                .orEmpty()
        )
    }
    var showBotToken by rememberSaveable { mutableStateOf(false) }
    var lockBotExpanded by rememberSaveable {
        mutableStateOf((initialCredentials?.allowedUserId ?: 0L) != 0L)
    }
    var isDetectingUserId by remember { mutableStateOf(false) }
    var showShareSheet by rememberSaveable { mutableStateOf(false) }
    var validationError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(isDetectingUserId, detectedSenderIds) {
        if (isDetectingUserId && detectedSenderIds != null) {
            val capturedId = detectedSenderIds.first { it > 0L }
            allowedUserIdText = capturedId.toString()
            isDetectingUserId = false
            lockBotExpanded = true
            validationError = null
        }
    }

    val isConnecting = connectionState is ConnectionState.Connecting

    val textFieldColors = OutlinedTextFieldDefaults.colors(
        focusedContainerColor = NyxColors.SurfaceDim,
        unfocusedContainerColor = NyxColors.SurfaceDim,
        focusedBorderColor = NyxColors.CobaltBright,
        unfocusedBorderColor = NyxColors.OutlineVariant,
        focusedTextColor = NyxColors.TextPrimary,
        unfocusedTextColor = NyxColors.TextPrimary,
        focusedLabelColor = NyxColors.CobaltSoft,
        unfocusedLabelColor = NyxColors.TextSecondary,
        cursorColor = NyxColors.Azure
    )

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = NyxColors.Surface,
        topBar = {
            if (canNavigateBack) {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = NyxColors.Surface,
                        titleContentColor = NyxColors.TextPrimary
                    ),
                    title = {
                        Text(
                            text = "Bot Credentials",
                            fontWeight = FontWeight.SemiBold
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back",
                                tint = NyxColors.TextPrimary
                            )
                        }
                    }
                )
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Minimalist Brand Header with Actual Adaptive Vector Icon
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(top = if (canNavigateBack) 4.dp else 12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = Color(0xFF0A0B0F),
                    border = BorderStroke(1.dp, NyxColors.OutlineVariant),
                    modifier = Modifier
                        .size(64.dp)
                        .shadow(16.dp, RoundedCornerShape(16.dp), ambientColor = NyxColors.Cobalt)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_launcher_foreground),
                            contentDescription = "NyxPlayer Logo",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(86.dp)
                        )
                    }
                }
                Text(
                    text = "NyxPlayer",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = NyxColors.TextPrimary
                )
                Text(
                    text = "Bring Your Own Keys • Zero Server • Private",
                    style = MaterialTheme.typography.bodySmall,
                    color = NyxColors.TextSecondary,
                    textAlign = TextAlign.Center
                )
            }

            // Credentials Form Card
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = NyxColors.SurfaceContainer),
                border = BorderStroke(1.dp, NyxColors.OutlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    OutlinedTextField(
                        value = apiIdText,
                        onValueChange = {
                            apiIdText = it.filter { ch -> ch.isDigit() }
                            validationError = null
                        },
                        label = { Text("API ID") },
                        placeholder = { Text("e.g. 24891034") },
                        textStyle = NyxTextStyles.TabularMono,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = RoundedCornerShape(12.dp),
                        colors = textFieldColors,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = apiHashText,
                        onValueChange = {
                            apiHashText = it.trim()
                            validationError = null
                        },
                        label = { Text("API Hash") },
                        placeholder = { Text("32-character hex string") },
                        textStyle = NyxTextStyles.TabularMono,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                        shape = RoundedCornerShape(12.dp),
                        colors = textFieldColors,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = botTokenText,
                        onValueChange = {
                            botTokenText = it.trim()
                            validationError = null
                        },
                        label = { Text("Bot Token") },
                        placeholder = { Text("123456789:AAH...") },
                        textStyle = NyxTextStyles.TabularMono,
                        singleLine = true,
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.Key,
                                contentDescription = null,
                                tint = NyxColors.CobaltSoft,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        visualTransformation = if (showBotToken) {
                            VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        },
                        trailingIcon = {
                            IconButton(onClick = { showBotToken = !showBotToken }) {
                                Icon(
                                    imageVector = if (showBotToken) {
                                        Icons.Default.VisibilityOff
                                    } else {
                                        Icons.Default.Visibility
                                    },
                                    contentDescription = if (showBotToken) "Hide token" else "Show token",
                                    tint = NyxColors.TextSecondary
                                )
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = textFieldColors,
                        modifier = Modifier.fillMaxWidth()
                    )

                    // Security Lock: Allowed Telegram User ID + One-Tap Auto-Detect
                    val activeLockId = allowedUserIdText.trim().toLongOrNull()?.takeIf { it > 0L }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color(0xFF14161F),
                        border = BorderStroke(
                            1.dp,
                            if (activeLockId != null) Color(0xFF10B981).copy(alpha = 0.55f) else Color(0xFF242838)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { lockBotExpanded = !lockBotExpanded }
                                    .padding(horizontal = 12.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Lock,
                                        contentDescription = null,
                                        tint = if (activeLockId != null) Color(0xFF10B981) else NyxColors.CobaltSoft,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Column {
                                        Text(
                                            text = "Allowed Telegram User ID (Security Lock)",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = NyxColors.TextPrimary
                                        )
                                        if (activeLockId != null) {
                                            Text(
                                                text = "Locked to ID: $activeLockId",
                                                style = NyxTextStyles.TabularMono.copy(
                                                    fontSize = MaterialTheme.typography.labelSmall.fontSize,
                                                    color = Color(0xFF10B981)
                                                )
                                            )
                                        }
                                    }
                                }
                                Icon(
                                    imageVector = if (lockBotExpanded) {
                                        Icons.Default.ExpandLess
                                    } else {
                                        Icons.Default.ExpandMore
                                    },
                                    contentDescription = null,
                                    tint = NyxColors.TextSecondary
                                )
                            }

                            AnimatedVisibility(visible = lockBotExpanded) {
                                Column(
                                    modifier = Modifier.padding(
                                        start = 12.dp,
                                        end = 12.dp,
                                        bottom = 12.dp
                                    ),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        OutlinedTextField(
                                            value = allowedUserIdText,
                                            onValueChange = {
                                                allowedUserIdText = it.filter { ch -> ch.isDigit() }
                                                validationError = null
                                            },
                                            label = { Text("Allowed Telegram User ID") },
                                            placeholder = { Text("Numeric User ID") },
                                            textStyle = NyxTextStyles.TabularMono,
                                            singleLine = true,
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                            shape = RoundedCornerShape(10.dp),
                                            colors = textFieldColors,
                                            modifier = Modifier.weight(1f)
                                        )
                                        OutlinedButton(
                                            onClick = {
                                                if (connectionState is ConnectionState.Connected && detectedSenderIds != null) {
                                                    isDetectingUserId = !isDetectingUserId
                                                    validationError = null
                                                } else {
                                                    validationError = "Connect your bot first, then tap Detect from Bot."
                                                }
                                            },
                                            shape = RoundedCornerShape(10.dp),
                                            border = BorderStroke(
                                                1.dp,
                                                if (isDetectingUserId) Color(0xFF00E5FF) else Color(0xFF242838)
                                            ),
                                            modifier = Modifier.height(54.dp)
                                        ) {
                                            if (isDetectingUserId) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(16.dp),
                                                    strokeWidth = 2.dp,
                                                    color = Color(0xFF00E5FF)
                                                )
                                            } else {
                                                Icon(
                                                    imageVector = Icons.Default.Sensors,
                                                    contentDescription = "Detect from Bot",
                                                    tint = Color(0xFF00E5FF),
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(
                                                text = if (isDetectingUserId) "Listening" else "Detect",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = Color(0xFF00E5FF)
                                            )
                                        }
                                    }

                                    if (isDetectingUserId) {
                                        Text(
                                            text = "Send \"hi\" or /start to your bot in Telegram now to capture your User ID automatically.",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color(0xFF00E5FF)
                                        )
                                    } else if (activeLockId != null) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.CheckCircle,
                                                contentDescription = null,
                                                tint = Color(0xFF10B981),
                                                modifier = Modifier.size(14.dp)
                                            )
                                            Text(
                                                text = "Locked to ID: $activeLockId",
                                                style = NyxTextStyles.TabularMono.copy(
                                                    fontSize = MaterialTheme.typography.labelSmall.fontSize,
                                                    color = Color(0xFF10B981)
                                                )
                                            )
                                        }
                                    }

                                    OutlinedTextField(
                                        value = secondaryUserIdsText,
                                        onValueChange = { raw ->
                                            secondaryUserIdsText = raw.filter { it.isDigit() || it == ',' || it == ' ' }
                                        },
                                        label = { Text("Secondary User IDs (Optional)") },
                                        placeholder = { Text("e.g. 123456789, 987654321") },
                                        textStyle = NyxTextStyles.TabularMono,
                                        singleLine = true,
                                        shape = RoundedCornerShape(10.dp),
                                        colors = textFieldColors,
                                        modifier = Modifier.fillMaxWidth()
                                    )

                                    Text(
                                        text = "Only files forwarded by this Telegram User ID are accepted. Get yours from @userinfobot or tap Detect.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = NyxColors.TextSecondary
                                    )
                                }
                            }
                        }
                    }

                    // Detailed Step-by-Step Setup Guide
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = NyxColors.SurfaceDim,
                        border = BorderStroke(1.dp, NyxColors.OutlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.HelpOutline,
                                    contentDescription = null,
                                    tint = NyxColors.AzureBright,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "HOW TO GET YOUR KEYS",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = NyxColors.CobaltSoft
                                )
                            }

                            SetupStepItem(
                                number = "1",
                                title = "API ID & API Hash",
                                body = "Open my.telegram.org, sign in, go to API development tools, create an app, and copy App api_id & App api_hash."
                            )
                            SetupStepItem(
                                number = "2",
                                title = "Bot Token",
                                body = "Message @BotFather on Telegram, send /newbot, copy the HTTP API Token, then open your new bot's chat and tap Start."
                            )
                            SetupStepItem(
                                number = "3",
                                title = "Telegram User ID (Optional Lock)",
                                body = "Message @userinfobot on Telegram to get your numeric Id and paste it above so only your forwarded videos are accepted."
                            )
                        }
                    }
                }
            }

            val activeError = validationError ?: (connectionState as? ConnectionState.Error)?.message
            if (activeError != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = NyxColors.ErrorContainer,
                    border = BorderStroke(1.dp, NyxColors.ErrorRed.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = activeError,
                        color = NyxColors.OnErrorContainer,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }

            // Primary Action + Live Status Pill
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Button(
                    onClick = {
                        val parsedApiId = apiIdText.trim().toIntOrNull()
                        val trimmedHash = apiHashText.trim()
                        val trimmedToken = botTokenText.trim()
                        val parsedAllowedId = if (allowedUserIdText.isBlank()) {
                            0L
                        } else {
                            allowedUserIdText.trim().toLongOrNull()
                        }

                        when {
                            parsedApiId == null || parsedApiId <= 0 -> {
                                validationError = "Please enter a valid positive numeric API ID."
                            }
                            trimmedHash.isBlank() -> {
                                validationError = "API Hash cannot be blank."
                            }
                            trimmedToken.isBlank() || !trimmedToken.contains(":") -> {
                                validationError = "Please enter a valid Bot Token from @BotFather."
                            }
                            parsedAllowedId == null -> {
                                validationError = "Allowed User ID must be a valid number."
                            }
                            else -> {
                                validationError = null
                                val parsedSecondaryIds = secondaryUserIdsText
                                    .split(',')
                                    .mapNotNull { it.trim().toLongOrNull() }
                                    .filter { it > 0L }
                                    .toSet()
                                onSaveAndConnect(
                                    UserCredentials(
                                        apiId = parsedApiId,
                                        apiHash = trimmedHash,
                                        botToken = trimmedToken,
                                        allowedUserId = parsedAllowedId,
                                        secondaryAllowedUserIds = parsedSecondaryIds
                                    )
                                )
                            }
                        }
                    },
                    enabled = !isConnecting,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = NyxColors.CobaltPrimary,
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, NyxColors.CobaltBright.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                ) {
                    if (isConnecting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = Color.White
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text("Connecting...")
                    } else {
                        Text(
                            text = "Save & Connect",
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                // Status Pill
                val (dotColor, statusText) = when (connectionState) {
                    is ConnectionState.Connected -> NyxColors.Mint to "Connected • TDLib Ready"
                    is ConnectionState.Connecting -> NyxColors.Azure to "Connecting to Telegram..."
                    is ConnectionState.Error -> NyxColors.ErrorRed to "Connection Error"
                    is ConnectionState.NoCredentials -> NyxColors.TextSecondary to "Waiting for credentials"
                }
                Surface(
                    shape = RoundedCornerShape(50),
                    color = NyxColors.SurfaceContainer,
                    border = BorderStroke(1.dp, NyxColors.OutlineVariant)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(dotColor)
                        )
                        Text(
                            text = statusText,
                            style = NyxTextStyles.TabularMono.copy(
                                fontSize = MaterialTheme.typography.labelSmall.fontSize,
                                color = NyxColors.TextSecondary
                            )
                        )
                    }
                }

                if (initialCredentials != null) {
                    OutlinedButton(
                        onClick = onClearCredentials,
                        enabled = !isConnecting,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, NyxColors.OutlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = Icons.Default.DeleteOutline,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = NyxColors.TextSecondary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Clear Saved Credentials", color = NyxColors.TextSecondary)
                    }
                }

                // Subtle Share with Friends chip
                Surface(
                    onClick = { showShareSheet = true },
                    shape = RoundedCornerShape(50),
                    color = NyxColors.SurfaceContainer,
                    border = BorderStroke(1.dp, NyxColors.OutlineVariant)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Share,
                            contentDescription = null,
                            tint = NyxColors.AzureBright,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "Share with Friends",
                            style = MaterialTheme.typography.labelSmall,
                            color = NyxColors.AzureBright
                        )
                    }
                }

                Text(
                    text = "Keys stay encrypted in Android Keystore. Zero telemetry.",
                    style = MaterialTheme.typography.bodySmall,
                    color = NyxColors.TextSecondary.copy(alpha = 0.8f),
                    textAlign = TextAlign.Center
                )
            }
        }
    }

    if (showShareSheet) {
        ShareGuideSheet(onDismiss = { showShareSheet = false })
    }
}

@Composable
private fun SetupStepItem(
    number: String,
    title: String,
    body: String
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .size(20.dp)
                .clip(CircleShape)
                .background(NyxColors.PrimaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = number,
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
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = NyxColors.TextPrimary
            )
            Text(
                text = body,
                style = MaterialTheme.typography.bodySmall,
                color = NyxColors.TextSecondary
            )
        }
    }
}
