package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.WifiTethering
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.NetworkMode
import com.example.data.model.ServerStatus
import com.example.data.model.ThemePreference
import com.example.data.security.SecurityUtils
import com.example.ui.MainUiState
import com.example.ui.components.GlassCard
import com.example.ui.components.GlassIconButton
import com.example.ui.components.LocalShareLogo
import com.example.ui.components.QrCodeDisplay
import com.example.data.model.WatchPartyMediaType
import com.example.ui.components.QuickNotesCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.LocalSemanticColors
import com.example.ui.theme.MonoTextStyle

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    uiState: MainUiState,
    onToggleSharing: () -> Unit,
    onRefreshNetwork: () -> Unit,
    onOpenHotspotSettings: () -> Unit,
    onOpenWebPreview: () -> Unit,
    onPickFiles: () -> Unit,
    onTogglePinVisibility: () -> Unit,
    onRegeneratePin: () -> Unit,
    onCycleTheme: () -> Unit,
    onNavigateToDevices: () -> Unit,
    onNavigateToFiles: () -> Unit,
    onAddNote: (String) -> Unit,
    onDeleteNote: (String) -> Unit,
    onClearNotes: () -> Unit,
    onOpenWatchParty: () -> Unit,
    onEndWatchParty: () -> Unit,
    onCopyToast: (String) -> Unit,
    onDismissError: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val semantic = LocalSemanticColors.current
    val isDark = semantic.isDark
    val isRunning = uiState.serverStatus == ServerStatus.RUNNING
    val displayUrl = uiState.serverUrl ?: uiState.previewUrl
    val qrContent = if (uiState.settings.pinRequired && uiState.settings.sessionPin.isNotBlank()) {
        "${displayUrl.trimEnd('/')}/#pin=${uiState.settings.sessionPin}"
    } else {
        displayUrl
    }

    val primaryBtnInteraction = remember { MutableInteractionSource() }
    val primaryPressed by primaryBtnInteraction.collectIsPressedAsState()
    val primaryScale by animateFloatAsState(
        targetValue = if (primaryPressed) 0.975f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "primary_cta_scale",
    )
    val primaryShift by animateFloatAsState(
        targetValue = if (primaryPressed) 1.5f else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "primary_cta_shift",
    )

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 108.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Minimal floating header
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp)
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                ) {
                    LocalShareLogo(size = 42.dp)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "LocalShare",
                            style = MaterialTheme.typography.headlineSmall.copy(
                                fontWeight = FontWeight.Bold,
                                letterSpacing = (-0.5).sp,
                            ),
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        Text(
                            text = uiState.settings.deviceName,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    GlassIconButton(
                        onClick = onRefreshNetwork,
                        icon = Icons.Outlined.Refresh,
                        contentDescription = "Refresh network status",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.testTag("refresh_network_button"),
                    )
                    GlassIconButton(
                        onClick = onCycleTheme,
                        icon = when (uiState.settings.themePreference) {
                            ThemePreference.DARK -> Icons.Outlined.DarkMode
                            ThemePreference.LIGHT -> Icons.Outlined.LightMode
                            ThemePreference.SYSTEM -> if (isDark) Icons.Outlined.DarkMode else Icons.Outlined.LightMode
                        },
                        contentDescription = stringResource(R.string.cd_theme_toggle),
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.testTag("theme_toggle_button"),
                    )
                }
            }
        }

        // Error banner
        item {
            AnimatedVisibility(
                visible = uiState.serverError != null,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically(),
            ) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 680.dp),
                    shape = RoundedCornerShape(20.dp),
                    color = semantic.dangerContainer.copy(alpha = 0.88f),
                    border = BorderStroke(1.dp, semantic.danger.copy(alpha = 0.3f)),
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = uiState.serverError.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = semantic.danger,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            onClick = onDismissError,
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text("Dismiss", color = semantic.danger)
                        }
                    }
                }
            }
        }

        // Active Watch Party quick-resume banner
        item {
            AnimatedVisibility(
                visible = uiState.watchPartyState.active,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically(),
            ) {
                val party = uiState.watchPartyState
                GlassCard(
                    modifier = Modifier
                        .widthIn(max = 680.dp)
                        .testTag("home_watch_party_banner"),
                    shape = RoundedCornerShape(24.dp),
                    contentPadding = 16.dp,
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Surface(
                                modifier = Modifier.size(42.dp),
                                shape = RoundedCornerShape(13.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (party.mediaType == WatchPartyMediaType.VIDEO) {
                                            Icons.Rounded.LiveTv
                                        } else {
                                            Icons.Rounded.GraphicEq
                                        },
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(21.dp),
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (party.isPlaying) "Watch Party Live" else "Watch Party Paused",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = if (party.isPlaying) semantic.success else MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    text = party.fileName,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            TextButton(
                                onClick = onEndWatchParty,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("home_watch_party_end_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.StopCircle,
                                    contentDescription = null,
                                    tint = semantic.danger,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.action_end_party), color = semantic.danger)
                            }
                            Button(
                                onClick = onOpenWatchParty,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("home_watch_party_open_button"),
                                shape = CircleShape,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.action_open_player))
                            }
                        }
                    }
                }
            }
        }

        // Hero Liquid Glass Hub Card
        item {
            GlassCard(
                modifier = Modifier
                    .widthIn(max = 680.dp)
                    .animateContentSize(
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMediumLow,
                        ),
                    ),
                shape = RoundedCornerShape(30.dp),
                contentPadding = 22.dp,
            ) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    StatusPill(
                        label = when (uiState.serverStatus) {
                            ServerStatus.RUNNING -> "Live"
                            ServerStatus.STARTING -> "Starting…"
                            ServerStatus.ERROR -> "Error"
                            ServerStatus.STOPPED -> "Idle"
                        },
                        dotColor = when (uiState.serverStatus) {
                            ServerStatus.RUNNING -> semantic.success
                            ServerStatus.STARTING -> semantic.warning
                            ServerStatus.ERROR -> semantic.danger
                            ServerStatus.STOPPED -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        containerColor = when (uiState.serverStatus) {
                            ServerStatus.RUNNING -> semantic.successContainer.copy(alpha = 0.85f)
                            ServerStatus.STARTING -> semantic.warningContainer.copy(alpha = 0.85f)
                            ServerStatus.ERROR -> semantic.dangerContainer.copy(alpha = 0.85f)
                            ServerStatus.STOPPED -> if (isDark) Color(0x1EFFFFFF) else Color(0x99E2E8F0)
                        },
                        pulsing = isRunning,
                    )
                    NetworkModePill(mode = uiState.networkState.mode)
                }

                Spacer(modifier = Modifier.height(20.dp))

                AnimatedContent(
                    targetState = isRunning,
                    transitionSpec = {
                        (fadeIn(tween(200, easing = FastOutSlowInEasing)) +
                            scaleIn(initialScale = 0.97f, animationSpec = tween(220, easing = FastOutSlowInEasing))) togetherWith
                            fadeOut(tween(130, easing = FastOutSlowInEasing))
                    },
                    label = "hub_state_morph",
                ) { active ->
                    Column(modifier = Modifier.fillMaxWidth()) {
                        if (active) {
                    Text(
                        text = "Sharing is active",
                        style = MaterialTheme.typography.headlineSmall.copy(
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.4).sp,
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Open or scan from any device on the same network.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    // Translucent recessed endpoint pill
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = CircleShape,
                        color = if (isDark) Color(0xBD1E273B) else Color(0xDCEEF2F8),
                        border = BorderStroke(
                            width = 1.dp,
                            brush = Brush.verticalGradient(
                                if (isDark) listOf(Color(0x40000000), Color(0x28FFFFFF))
                                else listOf(Color(0x240F172A), Color(0xFFFFFFFF)),
                            ),
                        ),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 18.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = displayUrl,
                                style = MonoTextStyle.copy(
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                ),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f).padding(vertical = 8.dp),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            IconButton(
                                onClick = {
                                    copyToClipboard(context, "LocalShare URL", displayUrl)
                                    onCopyToast("Address copied")
                                },
                                modifier = Modifier.testTag("copy_url_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ContentCopy,
                                    contentDescription = stringResource(R.string.action_copy_url),
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            Spacer(modifier = Modifier.width(4.dp))
                            IconButton(
                                onClick = { shareText(context, "Connect to LocalShare: $displayUrl") },
                                modifier = Modifier.testTag("share_url_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Share,
                                    contentDescription = stringResource(R.string.action_share_url),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(22.dp))

                    // Centered floating QR glass frame
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        QrCodeDisplay(content = qrContent, size = 190.dp)
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = if (uiState.networkState.ipAddress != null) {
                                if (uiState.settings.pinRequired) {
                                    "Scan to autofill PIN · End-to-end local"
                                } else {
                                    "No app required · End-to-end local"
                                }
                            } else {
                                "Waiting for Wi-Fi · Previewing loopback"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    Spacer(modifier = Modifier.height(20.dp))

                    // Glass secondary pill actions (grow gracefully at 200% font scale)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Surface(
                            onClick = onOpenWebPreview,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .shadow(
                                    elevation = if (isDark) 6.dp else 4.dp,
                                    shape = RoundedCornerShape(24.dp),
                                    ambientColor = if (isDark) Color(0x55000000) else Color(0x140F172A),
                                    spotColor = if (isDark) Color(0x70000000) else Color(0x1E0F172A),
                                )
                                .testTag("open_web_preview_button"),
                            shape = RoundedCornerShape(24.dp),
                            color = if (isDark) Color(0xD1202A40) else Color(0xF0FFFFFF),
                            border = BorderStroke(
                                width = 1.dp,
                                brush = Brush.verticalGradient(
                                    if (isDark) listOf(Color(0x52FFFFFF), Color(0x1EFFFFFF), Color(0x30000000))
                                    else listOf(Color(0xFFFFFFFF), Color(0xC2DDE5F0), Color(0x99BAC7D9)),
                                ),
                            ),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.OpenInBrowser,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                    tint = MaterialTheme.colorScheme.onSurface,
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.action_open_web),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    textAlign = TextAlign.Center,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        Surface(
                            onClick = onPickFiles,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .shadow(
                                    elevation = if (isDark) 6.dp else 4.dp,
                                    shape = RoundedCornerShape(24.dp),
                                    ambientColor = if (isDark) Color(0x55000000) else Color(0x140F172A),
                                    spotColor = if (isDark) Color(0x70000000) else Color(0x1E0F172A),
                                )
                                .testTag("home_add_files_button"),
                            shape = RoundedCornerShape(24.dp),
                            color = if (isDark) Color(0xD1202A40) else Color(0xF0FFFFFF),
                            border = BorderStroke(
                                width = 1.dp,
                                brush = Brush.verticalGradient(
                                    if (isDark) listOf(Color(0x52FFFFFF), Color(0x1EFFFFFF), Color(0x30000000))
                                    else listOf(Color(0xFFFFFFFF), Color(0xC2DDE5F0), Color(0x99BAC7D9)),
                                ),
                            ),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.action_add_files),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    textAlign = TextAlign.Center,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                } else {
                    Text(
                        text = "Private local sharing",
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.6).sp,
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Turn this device into an instant offline web hub for Wi-Fi or hotspot transfers. Zero cloud, zero accounts.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        color = if (isDark) Color(0xBD1E273B) else Color(0xCCEEF2F8),
                        border = BorderStroke(
                            width = 1.dp,
                            brush = Brush.verticalGradient(
                                if (isDark) listOf(Color(0x40000000), Color(0x28FFFFFF))
                                else listOf(Color(0x240F172A), Color(0xFFFFFFFF)),
                            ),
                        ),
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 13.dp)) {
                            Text(
                                text = "Endpoint",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = uiState.networkState.ipAddress?.let { "http://$it:${uiState.settings.port}" }
                                    ?: "Port ${uiState.settings.port} · Waiting for Wi-Fi / Hotspot",
                                style = MonoTextStyle.copy(fontSize = 13.5.sp),
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                        }
                        Spacer(modifier = Modifier.height(20.dp))
                    }
                }

                // Luminous raised 3D capsule Start / Stop CTA (scales height with 200% font size)
                Button(
                    onClick = onToggleSharing,
                    interactionSource = primaryBtnInteraction,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 54.dp)
                        .graphicsLayer {
                            scaleX = primaryScale
                            scaleY = primaryScale
                            translationY = primaryShift * density
                        }
                        .shadow(
                            elevation = if (primaryPressed) 5.dp else 14.dp,
                            shape = RoundedCornerShape(28.dp),
                            ambientColor = if (isRunning) semantic.danger.copy(alpha = 0.28f)
                            else MaterialTheme.colorScheme.primary.copy(alpha = 0.30f),
                            spotColor = if (isRunning) semantic.danger.copy(alpha = 0.44f)
                            else MaterialTheme.colorScheme.primary.copy(alpha = 0.50f),
                        )
                        .testTag("toggle_sharing_button"),
                    shape = RoundedCornerShape(28.dp),
                    colors = if (isRunning) {
                        ButtonDefaults.buttonColors(
                            containerColor = semantic.dangerSolid,
                            contentColor = Color.White,
                        )
                    } else {
                        ButtonDefaults.buttonColors(
                            containerColor = Color.Transparent,
                            contentColor = Color.White,
                        )
                    },
                    contentPadding = PaddingValues(0.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                if (!isRunning) {
                                    Modifier.background(
                                        Brush.verticalGradient(
                                            listOf(
                                                Color(0xFF0462ED),
                                                Color(0xFF0354D6),
                                                Color(0xFF0241A8),
                                            ),
                                        ),
                                    )
                                } else {
                                    Modifier.background(
                                        Brush.verticalGradient(
                                            listOf(
                                                semantic.dangerSolid,
                                                semantic.dangerSolid.copy(alpha = 0.90f),
                                            ),
                                        ),
                                    )
                                },
                            )
                            .border(
                                width = 1.dp,
                                brush = Brush.verticalGradient(
                                    listOf(Color(0x66FFFFFF), Color(0x18FFFFFF), Color(0x38000000)),
                                ),
                                shape = RoundedCornerShape(28.dp),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            Icon(
                                imageVector = if (isRunning) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(22.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (isRunning) stringResource(R.string.action_stop_sharing)
                                else stringResource(R.string.action_start_sharing),
                                style = MaterialTheme.typography.labelLarge.copy(fontSize = 15.sp),
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            }
        }

        // Hotspot prompt card when Wi-Fi is unavailable
        item {
            AnimatedVisibility(visible = uiState.networkState.mode == NetworkMode.DISCONNECTED) {
                GlassCard(
                    modifier = Modifier.widthIn(max = 680.dp),
                    shape = RoundedCornerShape(24.dp),
                    contentPadding = 16.dp,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Surface(
                            modifier = Modifier.size(44.dp),
                            shape = RoundedCornerShape(14.dp),
                            color = semantic.warningContainer.copy(alpha = 0.85f),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Outlined.WifiTethering,
                                    contentDescription = null,
                                    tint = semantic.warning,
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "No Wi-Fi detected",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "Enable your mobile hotspot in system settings, then refresh.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Surface(
                        onClick = onOpenHotspotSettings,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("open_hotspot_settings_button"),
                        shape = RoundedCornerShape(24.dp),
                        color = semantic.warningContainer.copy(alpha = 0.65f),
                        border = BorderStroke(1.dp, semantic.warning.copy(alpha = 0.45f)),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.WifiTethering,
                                contentDescription = null,
                                tint = semantic.warning,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.action_open_hotspot_settings),
                                style = MaterialTheme.typography.labelLarge,
                                color = semantic.warning,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            }
        }

        // Session PIN Liquid Glass Strip
        item {
            GlassCard(
                modifier = Modifier.widthIn(max = 680.dp),
                shape = RoundedCornerShape(24.dp),
                contentPadding = 16.dp,
            ) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.weight(1f, fill = false),
                    ) {
                        Surface(
                            modifier = Modifier.size(40.dp),
                            shape = RoundedCornerShape(13.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.78f),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Lock,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                        Column {
                            Text(
                                text = if (uiState.settings.pinRequired) "Session PIN" else "Open access",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = if (uiState.settings.pinRequired) "Pair browsers securely"
                                else "PIN check disabled",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    if (uiState.settings.pinRequired) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            AnimatedContent(
                                targetState = uiState.pinVisible,
                                transitionSpec = {
                                    fadeIn(tween(150)) togetherWith fadeOut(tween(120))
                                },
                                label = "pin_visibility_morph",
                            ) { visible ->
                                Text(
                                    text = if (visible) uiState.settings.sessionPin else "••••••",
                                    style = MonoTextStyle.copy(
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 2.sp,
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                            IconButton(
                                onClick = onTogglePinVisibility,
                                modifier = Modifier.testTag("toggle_pin_visibility_button"),
                            ) {
                                Icon(
                                    imageVector = if (uiState.pinVisible) Icons.Rounded.VisibilityOff
                                    else Icons.Rounded.Visibility,
                                    contentDescription = stringResource(R.string.cd_toggle_pin_visibility),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            IconButton(
                                onClick = {
                                    copyToClipboard(context, "LocalShare PIN", uiState.settings.sessionPin)
                                    onCopyToast("PIN copied")
                                },
                                modifier = Modifier.testTag("copy_pin_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ContentCopy,
                                    contentDescription = stringResource(R.string.cd_copy_pin),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                }
                if (uiState.settings.pinRequired) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        TextButton(
                            onClick = onRegeneratePin,
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text("Rotate PIN")
                        }
                    }
                }
            }
        }

        // Instant Text & Clipboard Sharing Card
        item {
            QuickNotesCard(
                notes = uiState.notes,
                onAddNote = onAddNote,
                onDeleteNote = onDeleteNote,
                onClearNotes = onClearNotes,
                onCopyToast = onCopyToast,
                modifier = Modifier.widthIn(max = 680.dp),
            )
        }

        // Responsive 2-column Liquid Glass metrics
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                GlassCard(
                    onClick = onNavigateToDevices,
                    shape = RoundedCornerShape(24.dp),
                    contentPadding = 18.dp,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("home_devices_metric_card"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Devices,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp),
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "${uiState.connectedDeviceCount}",
                        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = if (uiState.connectedDeviceCount == 1) "Device" else "Devices",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                GlassCard(
                    onClick = onNavigateToFiles,
                    shape = RoundedCornerShape(24.dp),
                    contentPadding = 18.dp,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("home_files_metric_card"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FolderOpen,
                        contentDescription = null,
                        tint = semantic.success,
                        modifier = Modifier.size(22.dp),
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "${uiState.files.size}",
                        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = SecurityUtils.formatBytes(uiState.storageInfo.totalUsedBytes),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun NetworkModePill(mode: NetworkMode) {
    val semantic = LocalSemanticColors.current
    val isDark = semantic.isDark
    val (icon, label, color) = when (mode) {
        NetworkMode.WIFI -> Triple(Icons.Rounded.Wifi, "Wi-Fi", MaterialTheme.colorScheme.primary)
        NetworkMode.HOTSPOT -> Triple(Icons.Rounded.WifiTethering, "Hotspot", semantic.warning)
        NetworkMode.DISCONNECTED -> Triple(Icons.Rounded.WifiOff, "Offline", MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Surface(
        modifier = Modifier.shadow(
            elevation = if (isDark) 4.dp else 3.dp,
            shape = CircleShape,
            ambientColor = if (isDark) Color(0x50000000) else Color(0x140F172A),
            spotColor = if (isDark) Color(0x70000000) else Color(0x1E0F172A),
        ),
        shape = CircleShape,
        color = if (isDark) Color(0xD11D263A) else Color(0xEBFFFFFF),
        border = BorderStroke(
            width = 1.dp,
            brush = Brush.verticalGradient(
                if (isDark) listOf(Color(0x4DFFFFFF), Color(0x1CFFFFFF))
                else listOf(Color(0xFFFFFFFF), Color(0xB8CBD5E1)),
            ),
        ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = color, modifier = Modifier.size(15.dp))
            Text(text = label, style = MaterialTheme.typography.labelMedium, color = color)
        }
    }
}

private fun copyToClipboard(context: Context, label: String, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
}

private fun shareText(context: Context, text: String) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    context.startActivity(Intent.createChooser(intent, "Share LocalShare address"))
}
