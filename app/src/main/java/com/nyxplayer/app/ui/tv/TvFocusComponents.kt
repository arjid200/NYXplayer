package com.nyxplayer.app.ui.tv

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Tv
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.ui.focus.focusProperties
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.nyxplayer.app.ui.ArtworkBackdrop
import com.nyxplayer.app.ui.theme.AppleTvColors
import com.nyxplayer.app.ui.theme.LocalLiquidGlassEnabled
import com.nyxplayer.app.ui.theme.liquidGlass

/**
 * 1920x1080 @ 320 dpi resolves to 960.dp x 540.dp logical viewport.
 * Safe overscan margins: 36.dp horizontal, 20.dp vertical.
 */
object TvMetrics {
    val SafeHorizontal = 36.dp
    val SafeVertical = 20.dp
    val TopBarHeight = 42.dp
    val HeroHeight = 286.dp
    val PosterWidth = 118.dp
    val PosterHeight = 177.dp
    val EaseOut = CubicBezierEasing(0.23f, 1f, 0.32f, 1f)
}

enum class TvTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    SEARCH("Search", Icons.Rounded.Search, Icons.Outlined.Search),
    HOME("Home", Icons.Rounded.Home, Icons.Outlined.Home),
    MOVIES("Movies", Icons.Rounded.Movie, Icons.Outlined.Movie),
    TV_SHOWS("TV Shows", Icons.Rounded.Tv, Icons.Outlined.Tv),
    LIBRARY("Library", Icons.Rounded.VideoLibrary, Icons.Outlined.VideoLibrary),
    SETTINGS("Settings", Icons.Rounded.Settings, Icons.Outlined.Settings)
}

@Composable
fun TvTopTabBar(
    currentTab: TvTab,
    onSelectTab: (TvTab) -> Unit,
    onTabFocused: (TvTab) -> Unit = {},
    onMoveDownToContent: (TvTab) -> Boolean = { false },
    modifier: Modifier = Modifier,
    tabFocusRequesters: Map<TvTab, FocusRequester> = emptyMap()
) {
    val useLiquidGlass = LocalLiquidGlassEnabled.current
    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .height(TvMetrics.TopBarHeight)
                .then(
                    if (useLiquidGlass) {
                        Modifier.liquidGlass(shape = CircleShape, elevation = 12.dp)
                    } else {
                        Modifier
                            .background(Color(0xE612141A), CircleShape)
                            .border(0.75.dp, Color.White.copy(alpha = 0.16f), CircleShape)
                    }
                )
                .padding(horizontal = 6.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val tabs = TvTab.entries
            tabs.forEachIndexed { tabIndex, tab ->
                val isSelected = tab == currentTab
                val useLiquidGlass = LocalLiquidGlassEnabled.current
    var isFocused by remember { mutableStateOf(false) }
                val requester = tabFocusRequesters[tab]
                val leftTarget = if (tabIndex > 0) tabFocusRequesters[tabs[tabIndex - 1]] else FocusRequester.Cancel
                val rightTarget = if (tabIndex < tabs.lastIndex) tabFocusRequesters[tabs[tabIndex + 1]] else FocusRequester.Cancel
                val pillBg by animateColorAsState(
                    targetValue = when {
                        isFocused -> Color.White.copy(alpha = 0.94f)
                        isSelected -> Color(0xFF282C38)
                        else -> Color.Transparent
                    },
                    animationSpec = tween(durationMillis = 140, easing = TvMetrics.EaseOut),
                    label = "tvTabBg"
                )
                val tabScale by animateFloatAsState(
                    targetValue = if (isFocused) 1.04f else 1.0f,
                    animationSpec = tween(durationMillis = 140, easing = TvMetrics.EaseOut),
                    label = "tvTabScale"
                )
                val iconTint by animateColorAsState(
                    targetValue = when {
                        isFocused -> Color(0xFF0A0B0E)
                        isSelected -> Color.White
                        else -> AppleTvColors.MetadataLight.copy(alpha = 0.70f)
                    },
                    animationSpec = tween(durationMillis = 140, easing = TvMetrics.EaseOut),
                    label = "tvTabTint"
                )

                Row(
                    modifier = Modifier
                        .graphicsLayer {
                            scaleX = tabScale
                            scaleY = tabScale
                        }
                        .then(if (requester != null) Modifier.focusRequester(requester) else Modifier)
                        .focusProperties {
                            if (leftTarget != null) left = leftTarget
                            if (rightTarget != null) right = rightTarget
                        }
                        .background(pillBg, CircleShape)
                        .onFocusChanged { state ->
                            isFocused = state.isFocused
                            if (state.isFocused) {
                                onTabFocused(tab)
                            }
                        }
                        .focusable()
                        .onKeyEvent { event ->
                            if (event.type == KeyEventType.KeyDown &&
                                (event.key.nativeKeyCode == android.view.KeyEvent.KEYCODE_DPAD_DOWN ||
                                    event.key.nativeKeyCode == android.view.KeyEvent.KEYCODE_DPAD_CENTER ||
                                    event.key.nativeKeyCode == android.view.KeyEvent.KEYCODE_ENTER)
                            ) {
                                if (currentTab != tab) {
                                    onSelectTab(tab)
                                }
                                onMoveDownToContent(tab)
                                true
                            } else {
                                false
                            }
                        }
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            onSelectTab(tab)
                            onMoveDownToContent(tab)
                        }
                        .padding(horizontal = if (isSelected || isFocused) 14.dp else 11.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = if (isSelected || isFocused) tab.selectedIcon else tab.unselectedIcon,
                        contentDescription = tab.label,
                        tint = iconTint,
                        modifier = Modifier.size(17.dp)
                    )
                    if (isSelected || isFocused) {
                        Text(
                            text = tab.label,
                            color = iconTint,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun TvFrostedPillButton(
    label: String,
    icon: ImageVector? = null,
    isPrimary: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null
) {
    val useLiquidGlass = LocalLiquidGlassEnabled.current
    var isFocused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (isFocused) 1.04f else 1.0f,
        animationSpec = spring(dampingRatio = 0.8f, stiffness = 500f),
        label = "tvPillScale"
    )
    val bgColor by animateColorAsState(
        targetValue = when {
            isPrimary && isFocused -> Color.White
            isPrimary -> Color.White.copy(alpha = 0.90f)
            isFocused -> Color.White.copy(alpha = 0.28f)
            else -> Color(0xFF242428).copy(alpha = 0.78f)
        },
        animationSpec = tween(durationMillis = 130, easing = FastOutSlowInEasing),
        label = "tvPillBg"
    )
    val contentColor = if (isPrimary) Color.Black else Color.White
    val borderColor by animateColorAsState(
        targetValue = when {
            isFocused -> Color.White
            isPrimary -> Color.Transparent
            else -> Color.White.copy(alpha = 0.18f)
        },
        animationSpec = tween(durationMillis = 130, easing = FastOutSlowInEasing),
        label = "tvPillBorder"
    )

    Row(
        modifier = modifier
            .zIndex(if (isFocused) 1f else 0f)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .then(
                if (useLiquidGlass) {
                    Modifier.liquidGlass(
                        shape = CircleShape,
                        tintColor = when {
                            isPrimary && isFocused -> Color.White.copy(alpha = 0.94f)
                            isPrimary -> Color.White.copy(alpha = 0.84f)
                            isFocused -> Color(0xFF28344B).copy(alpha = 0.62f)
                            else -> Color(0xFF1A2233).copy(alpha = 0.44f)
                        },
                        focused = isFocused,
                        borderWidth = if (isFocused) 1.5.dp else 1.dp
                    )
                } else {
                    Modifier
                        .clip(CircleShape)
                        .background(bgColor)
                        .border(1.5.dp, borderColor, CircleShape)
                }
            )
            .onFocusChanged { isFocused = it.isFocused }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .focusable()
            .padding(horizontal = 18.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(16.dp)
            )
        }
        Text(
            text = label,
            color = contentColor,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TvPosterCard(
    title: String,
    posterPath: String?,
    subtitle: String? = null,
    badgeText: String? = null,
    progressFraction: Float? = null,
    onClick: () -> Unit,
    onLongClickOrMenu: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null
) {
    val useLiquidGlass = LocalLiquidGlassEnabled.current
    var isFocused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (isFocused) 1.045f else 1.0f,
        animationSpec = tween(durationMillis = 150, easing = TvMetrics.EaseOut),
        label = "tvPosterScale"
    )
    val liftPx by animateFloatAsState(
        targetValue = if (isFocused) -6f else 0f,
        animationSpec = tween(durationMillis = 150, easing = TvMetrics.EaseOut),
        label = "tvPosterLift"
    )
    val borderColor by animateColorAsState(
        targetValue = if (isFocused) Color.White else Color(0x1EFFFFFF),
        animationSpec = tween(durationMillis = 150, easing = TvMetrics.EaseOut),
        label = "tvPosterBorder"
    )
    val titleColor by animateColorAsState(
        targetValue = if (isFocused) Color.White else AppleTvColors.MetadataLight.copy(alpha = 0.80f),
        animationSpec = tween(durationMillis = 150, easing = TvMetrics.EaseOut),
        label = "tvPosterTitle"
    )
    val fallbackPalette = remember(title) {
        listOf(Color(0xFF1A1E28), Color(0xFF0B0D12))
    }
    val cardShape = remember { RoundedCornerShape(12.dp) }

    Column(
        modifier = modifier
            .width(TvMetrics.PosterWidth)
            .zIndex(if (isFocused) 1f else 0f)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationY = liftPx
            }
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .onFocusChanged { state ->
                isFocused = state.isFocused
            }
            .then(
                if (onLongClickOrMenu != null) {
                    Modifier.onKeyEvent { ev ->
                        if (ev.type == KeyEventType.KeyUp &&
                            ev.key.nativeKeyCode == android.view.KeyEvent.KEYCODE_MENU
                        ) {
                            onLongClickOrMenu()
                            true
                        } else {
                            false
                        }
                    }
                } else {
                    Modifier
                }
            )
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
                onLongClick = onLongClickOrMenu
            )
            .focusable(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .width(TvMetrics.PosterWidth)
                .height(TvMetrics.PosterHeight)
                .then(
                    if (useLiquidGlass) {
                        Modifier.liquidGlass(
                            shape = cardShape,
                            tintColor = Color(0xFF131824),
                            focused = isFocused,
                            borderWidth = if (isFocused) 2.dp else 1.dp
                        )
                    } else {
                        Modifier
                            .clip(cardShape)
                            .background(Color(0xFF13151C))
                            .border(
                                width = 2.dp,
                                color = borderColor,
                                shape = cardShape
                            )
                    }
                )
        ) {
            ArtworkBackdrop(
                artworkPath = posterPath,
                fallbackColors = fallbackPalette,
                contentDescription = title,
                modifier = Modifier.fillMaxSize()
            )
            if (!badgeText.isNullOrBlank() || (progressFraction != null && progressFraction > 0.01f)) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0.65f to Color.Transparent,
                                1.0f to Color(0x88000000)
                            )
                        )
                )
            }
            if (!badgeText.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .background(Color(0xCC0B0D12), RoundedCornerShape(6.dp))
                        .border(0.5.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(6.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = badgeText,
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }
            if (progressFraction != null && progressFraction > 0.01f) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(Color(0x40FFFFFF))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progressFraction.coerceIn(0f, 1f))
                            .height(3.dp)
                            .background(Color(0xFFE5B869))
                    )
                }
            }
        }
        Text(
            text = title,
            color = titleColor,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                color = AppleTvColors.TextSecondary,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
