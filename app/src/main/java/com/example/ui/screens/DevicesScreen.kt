package com.example.ui.screens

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Tablet
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.ConnectedDevice
import com.example.data.model.ServerStatus
import com.example.data.security.SecurityUtils
import com.example.server.SessionRegistry
import com.example.ui.MainUiState
import com.example.ui.components.ConfirmActionDialog
import com.example.ui.components.EmptyStateView
import com.example.ui.components.GlassCard
import com.example.ui.components.StatusPill
import com.example.ui.components.formatRelativeTime
import com.example.ui.theme.LocalSemanticColors
import com.example.ui.theme.MonoTextStyle
import kotlinx.coroutines.delay

@Composable
fun DevicesScreen(
    uiState: MainUiState,
    onRevokeDevice: (String) -> Unit,
    onRestoreDevice: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var devicePendingRevoke by remember { mutableStateOf<ConnectedDevice?>(null) }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(uiState.devices.isNotEmpty()) {
        if (uiState.devices.isEmpty()) return@LaunchedEffect
        while (true) {
            delay(15_000L)
            nowMs = System.currentTimeMillis()
        }
    }

    val isRunning = uiState.serverStatus == ServerStatus.RUNNING
    val activeCount = uiState.activeDeviceCount(nowMs)
    val totalCount = uiState.devices.size

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 108.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp)
                    .padding(vertical = 4.dp),
            ) {
                Text(
                    text = "Devices",
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.6).sp,
                    ),
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = when {
                        !isRunning -> "Sharing is paused"
                        totalCount == 0 -> "0 active on this local network session"
                        activeCount == totalCount -> "$activeCount active on this local network session"
                        else -> "$activeCount active · $totalCount seen this session"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        if (uiState.devices.isEmpty()) {
            item {
                EmptyStateView(
                    icon = Icons.Outlined.Devices,
                    title = if (isRunning) "No connected devices" else "Sharing is paused",
                    subtitle = if (isRunning) {
                        "Devices that open your LocalShare address or scan the QR code appear here for activity monitoring and access control."
                    } else {
                        "Start sharing on Home to detect devices that connect over your local network."
                    },
                )
            }
        } else {
            items(uiState.devices, key = { it.id }) { device ->
                DeviceCard(
                    device = device,
                    isActive = isRunning && SessionRegistry.isDeviceActive(device, nowMs),
                    nowMs = nowMs,
                    onRevoke = { devicePendingRevoke = device },
                    onRestore = { onRestoreDevice(device.id) },
                    modifier = Modifier
                        .widthIn(max = 680.dp)
                        .animateItem(),
                )
            }
        }
    }

    devicePendingRevoke?.let { target ->
        ConfirmActionDialog(
            title = "Revoke access?",
            message = "Block \"${target.name}\" (${target.ipAddress}) from uploading, downloading, or viewing shared files during this session?",
            confirmLabel = stringResource(R.string.action_revoke),
            isDestructive = true,
            onConfirm = { onRevokeDevice(target.id) },
            onDismiss = { devicePendingRevoke = null },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DeviceCard(
    device: ConnectedDevice,
    isActive: Boolean,
    nowMs: Long,
    onRevoke: () -> Unit,
    onRestore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val semantic = LocalSemanticColors.current
    val isTablet = device.name.contains("iPad", ignoreCase = true) ||
        device.userAgent.contains("iPad", ignoreCase = true) ||
        device.userAgent.contains("tablet", ignoreCase = true)
    val isMobile = !isTablet && (
        device.userAgent.contains("mobile", ignoreCase = true) ||
            device.name.contains("iPhone", ignoreCase = true) ||
            device.name.contains("Android", ignoreCase = true)
        )

    val deviceIcon = when {
        isTablet -> Icons.Rounded.Tablet
        isMobile -> Icons.Rounded.Smartphone
        else -> Icons.Rounded.Computer
    }

    val statusLabel = when {
        device.isRevoked -> "Revoked"
        isActive -> "Active"
        else -> "Idle"
    }
    val statusDot = when {
        device.isRevoked -> semantic.danger
        isActive -> semantic.success
        else -> semantic.warning
    }
    val statusBg = when {
        device.isRevoked -> semantic.dangerContainer
        isActive -> semantic.successContainer
        else -> semantic.warningContainer
    }
    val roleLabel = if (device.isPaired) "Paired" else "Browsing"
    val transferWord = if (device.transferCount == 1) "transfer" else "transfers"

    GlassCard(
        modifier = modifier.testTag("device_card_${device.id}"),
        shape = RoundedCornerShape(24.dp),
        contentPadding = 16.dp,
        elevated = !device.isRevoked && isActive,
    ) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f, fill = false),
            ) {
                Surface(
                    modifier = Modifier.size(44.dp),
                    shape = RoundedCornerShape(14.dp),
                    color = when {
                        device.isRevoked -> semantic.dangerContainer.copy(alpha = 0.85f)
                        isActive -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f)
                        else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.9f)
                    },
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = deviceIcon,
                            contentDescription = null,
                            tint = when {
                                device.isRevoked -> semantic.danger
                                isActive -> MaterialTheme.colorScheme.primary
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f, fill = false)) {
                    Text(
                        text = device.name,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${device.ipAddress} · $roleLabel",
                        style = MonoTextStyle.copy(fontSize = MaterialTheme.typography.bodySmall.fontSize),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            StatusPill(
                label = statusLabel,
                dotColor = statusDot,
                containerColor = statusBg.copy(alpha = 0.9f),
                textColor = statusDot,
                pulsing = !device.isRevoked && isActive,
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f, fill = false)) {
                Text(
                    text = "Last active ${formatRelativeTime(device.lastActivityAt, nowMs)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "${device.transferCount} $transferWord · ${SecurityUtils.formatBytes(device.bytesTransferred)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (device.isRevoked) {
                TextButton(
                    onClick = onRestore,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.primary),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("restore_device_${device.id}"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Restore,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Restore")
                }
            } else {
                TextButton(
                    onClick = onRevoke,
                    colors = ButtonDefaults.textButtonColors(contentColor = semantic.danger),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("revoke_device_${device.id}"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Block,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Revoke")
                }
            }
        }
    }
}
