package com.example.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.TransferDirection
import com.example.data.model.TransferItem
import com.example.data.model.TransferStatus
import com.example.data.model.TransferTab
import com.example.data.security.SecurityUtils
import com.example.ui.MainUiState
import com.example.ui.components.ConfirmActionDialog
import com.example.ui.components.EmptyStateView
import com.example.ui.components.GlassCard
import com.example.ui.components.formatRelativeTime
import com.example.ui.theme.LocalSemanticColors
import com.example.ui.theme.MonoTextStyle

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TransfersScreen(
    uiState: MainUiState,
    onTabChange: (TransferTab) -> Unit,
    onCancelTransfer: (String) -> Unit,
    onClearHistory: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val semantic = LocalSemanticColors.current
    val isDark = semantic.isDark
    var showClearLogsDialog by remember { mutableStateOf(false) }
    val hasClearableLogs = uiState.allTransfers.any { it.status != TransferStatus.ACTIVE }
    val filtered = uiState.allTransfers.filter { item ->
        when (uiState.transferTab) {
            TransferTab.ALL -> true
            TransferTab.UPLOADING -> item.direction == TransferDirection.UPLOAD && item.status == TransferStatus.ACTIVE
            TransferTab.DOWNLOADING -> item.direction == TransferDirection.DOWNLOAD && item.status == TransferStatus.ACTIVE
            TransferTab.COMPLETED -> item.status == TransferStatus.COMPLETED
            TransferTab.FAILED -> item.status == TransferStatus.FAILED || item.status == TransferStatus.CANCELLED
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 108.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp)
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f, fill = false)) {
                    Text(
                        text = "Transfers",
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.6).sp,
                        ),
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text = if (uiState.activeTransferCount > 0) {
                            "${uiState.activeTransferCount} active · ${uiState.allTransfers.size} total"
                        } else {
                            "Live uploads and downloads"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (hasClearableLogs) {
                    TextButton(
                        onClick = { showClearLogsDialog = true },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("clear_transfer_logs_button"),
                        colors = ButtonDefaults.textButtonColors(
                            contentColor = semantic.danger,
                        ),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteSweep,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(text = stringResource(R.string.action_clear_logs))
                    }
                }
            }
        }

        item {
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val tabs = listOf(
                    TransferTab.ALL to "All",
                    TransferTab.UPLOADING to "Uploading",
                    TransferTab.DOWNLOADING to "Downloading",
                    TransferTab.COMPLETED to "Completed",
                    TransferTab.FAILED to "Failed",
                )
                items(tabs) { (tab, label) ->
                    val isSelected = uiState.transferTab == tab
                    FilterChip(
                        selected = isSelected,
                        onClick = { onTabChange(tab) },
                        label = { Text(label) },
                        shape = CircleShape,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("transfer_tab_${tab.name.lowercase()}"),
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = if (isDark) Color(0xCC141B29) else Color(0xE0FFFFFF),
                            labelColor = MaterialTheme.colorScheme.onSurface,
                            selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = if (isDark) 0.24f else 0.14f),
                            selectedLabelColor = MaterialTheme.colorScheme.primary,
                        ),
                        border = BorderStroke(
                            1.dp,
                            if (isSelected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.outline
                            },
                        ),
                    )
                }
            }
        }

        if (filtered.isEmpty()) {
            item {
                EmptyStateView(
                    icon = Icons.Outlined.SwapVert,
                    title = "No transfers yet",
                    subtitle = "Uploads and downloads through LocalShare appear here with live progress, speed, and ETA.",
                )
            }
        } else {
            items(filtered, key = { it.id }) { transfer ->
                TransferRowCard(
                    transfer = transfer,
                    onCancel = { onCancelTransfer(transfer.id) },
                    modifier = Modifier
                        .widthIn(max = 680.dp)
                        .animateItem(),
                )
            }
        }
    }

    if (showClearLogsDialog) {
        ConfirmActionDialog(
            title = "Clear transfer logs?",
            message = "This removes completed, failed, and cancelled transfer logs. Active transfers and your files will remain safe.",
            confirmLabel = stringResource(R.string.action_clear_logs),
            isDestructive = true,
            onConfirm = onClearHistory,
            onDismiss = { showClearLogsDialog = false },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TransferRowCard(
    transfer: TransferItem,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val semantic = LocalSemanticColors.current
    val animatedProgress by animateFloatAsState(
        targetValue = transfer.progress.coerceIn(0f, 1f),
        label = "transfer_progress",
    )
    val isUpload = transfer.direction == TransferDirection.UPLOAD
    val isActive = transfer.status == TransferStatus.ACTIVE

    val (badgeIcon, badgeColor, badgeBg) = when (transfer.status) {
        TransferStatus.ACTIVE -> if (isUpload) {
            Triple(Icons.Rounded.ArrowUpward, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primaryContainer)
        } else {
            Triple(Icons.Rounded.ArrowDownward, semantic.success, semantic.successContainer)
        }
        TransferStatus.COMPLETED -> Triple(Icons.Rounded.CheckCircle, semantic.success, semantic.successContainer)
        TransferStatus.FAILED, TransferStatus.CANCELLED -> Triple(Icons.Rounded.ErrorOutline, semantic.danger, semantic.dangerContainer)
    }

    GlassCard(
        modifier = modifier.testTag("transfer_card_${transfer.id}"),
        shape = RoundedCornerShape(22.dp),
        contentPadding = 16.dp,
        elevated = isActive,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                modifier = Modifier.size(42.dp),
                shape = RoundedCornerShape(13.dp),
                color = badgeBg.copy(alpha = 0.85f),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = badgeIcon,
                        contentDescription = transfer.direction.name,
                        tint = badgeColor,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = transfer.fileName,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = buildString {
                        append(if (isUpload) "Upload from " else "Download to ")
                        append(transfer.peerName)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            if (isActive) {
                IconButton(
                    onClick = onCancel,
                    modifier = Modifier.testTag("cancel_transfer_${transfer.id}"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.action_cancel),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp),
                    )
                }
            } else {
                Text(
                    text = formatRelativeTime(transfer.finishedAt ?: transfer.startedAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        LinearProgressIndicator(
            progress = { if (transfer.status == TransferStatus.COMPLETED) 1f else animatedProgress },
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(CircleShape),
            color = when (transfer.status) {
                TransferStatus.COMPLETED -> semantic.success
                TransferStatus.FAILED, TransferStatus.CANCELLED -> semantic.danger
                TransferStatus.ACTIVE -> MaterialTheme.colorScheme.primary
            },
            trackColor = if (semantic.isDark) Color(0x52FFFFFF) else Color(0x4D0F172A),
        )

        Spacer(modifier = Modifier.height(8.dp))

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            val pct = (transfer.progress * 100f).toInt().coerceIn(0, 100)
            Text(
                text = if (isActive) {
                    "$pct% · ${SecurityUtils.formatBytes(transfer.bytesTransferred)} / ${SecurityUtils.formatBytes(transfer.fileSizeBytes)}"
                } else {
                    "${transfer.status.name.lowercase().replaceFirstChar { it.uppercase() }} · ${SecurityUtils.formatBytes(transfer.fileSizeBytes)}"
                },
                style = MonoTextStyle.copy(fontSize = MaterialTheme.typography.labelSmall.fontSize),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(end = 8.dp),
            )
            Text(
                text = when {
                    isActive -> "${SecurityUtils.formatSpeed(transfer.speedBytesPerSec)} · ${SecurityUtils.formatEta(transfer.etaSeconds)}"
                    !transfer.errorMessage.isNullOrBlank() -> transfer.errorMessage
                    else -> transfer.peerIp
                },
                style = MonoTextStyle.copy(fontSize = MaterialTheme.typography.labelSmall.fontSize),
                color = if (transfer.status == TransferStatus.FAILED) semantic.danger else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
