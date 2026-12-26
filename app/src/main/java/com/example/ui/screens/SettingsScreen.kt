package com.example.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.ThemePreference
import com.example.data.security.SecurityUtils
import com.example.ui.MainUiState
import com.example.ui.components.ConfirmActionDialog
import com.example.ui.components.SurfaceCard
import com.example.ui.theme.MonoTextStyle

@Composable
fun SettingsScreen(
    uiState: MainUiState,
    onUpdateDeviceName: (String) -> Unit,
    onUpdatePort: (Int) -> Unit,
    onUpdatePinRequired: (Boolean) -> Unit,
    onUpdateSessionPin: (String) -> Unit,
    onRegeneratePin: () -> Unit,
    onUpdateAllowDeleteByPeers: (Boolean) -> Unit,
    onUpdateMaxConcurrentTransfers: (Int) -> Unit,
    onUpdateMaxUploadSizeMb: (Int) -> Unit,
    onUpdateDirectTransferEnabled: (Boolean) -> Unit,
    onUpdateAutoStopMinutes: (Int) -> Unit,
    onUpdateSessionExpireMinutes: (Int) -> Unit,
    onUpdateThemePreference: (ThemePreference) -> Unit,
    onClearTransferHistory: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val settings = uiState.settings
    var showNameDialog by remember { mutableStateOf(false) }
    var showPortDialog by remember { mutableStateOf(false) }
    var showPinDialog by remember { mutableStateOf(false) }
    var showMaxUploadDialog by remember { mutableStateOf(false) }
    var showAutoStopDialog by remember { mutableStateOf(false) }
    var showClearHistoryDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 108.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp)
                    .padding(vertical = 4.dp),
            ) {
                Text(
                    text = "Settings",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = "Local server, pairing security, storage, and theme",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // Group 1: Identity & Network
        item {
            SettingsGroupTitle("Identity & Server", Modifier.widthIn(max = 680.dp))
            Spacer(modifier = Modifier.height(6.dp))
            SurfaceCard(modifier = Modifier.widthIn(max = 680.dp), contentPadding = 0.dp) {
                SettingsRow(
                    title = "Device name",
                    subtitle = "Shown on connected browsers",
                    trailingText = settings.deviceName,
                    onClick = { showNameDialog = true },
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SettingsRow(
                    title = "Server port",
                    subtitle = "Applies next time sharing starts",
                    trailingText = settings.port.toString(),
                    monoTrailing = true,
                    onClick = { showPortDialog = true },
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SettingsRow(
                    title = "Auto-stop sharing",
                    subtitle = "Stop automatically when idle",
                    trailingText = if (settings.autoStopMinutes == 0) "Off" else "${settings.autoStopMinutes} min",
                    onClick = { showAutoStopDialog = true },
                )
            }
        }

        // Group 2: Security
        item {
            SettingsGroupTitle("Security", Modifier.widthIn(max = 680.dp))
            Spacer(modifier = Modifier.height(6.dp))
            SurfaceCard(modifier = Modifier.widthIn(max = 680.dp), contentPadding = 0.dp) {
                SettingsToggleRow(
                    title = "Require session PIN",
                    subtitle = "Protect uploads, downloads, and file list",
                    checked = settings.pinRequired,
                    onCheckedChange = onUpdatePinRequired,
                )
                if (settings.pinRequired) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    SettingsRow(
                        title = "Session PIN",
                        subtitle = "Tap to customize or rotate",
                        trailingText = settings.sessionPin,
                        monoTrailing = true,
                        onClick = { showPinDialog = true },
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SettingsToggleRow(
                    title = "Allow browsers to delete files",
                    subtitle = "Paired devices may remove files from hub",
                    checked = settings.allowDeleteByPeers,
                    onCheckedChange = onUpdateAllowDeleteByPeers,
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SettingsRow(
                    title = "Session expiry",
                    subtitle = "Re-pair required after this duration",
                    trailingText = "${settings.sessionExpireMinutes} min",
                    onClick = {
                        val next = when (settings.sessionExpireMinutes) {
                            30 -> 60
                            60 -> 120
                            120 -> 240
                            else -> 30
                        }
                        onUpdateSessionExpireMinutes(next)
                    },
                )
            }
        }

        // Group 3: Transfers & Storage
        item {
            SettingsGroupTitle("Transfers & Storage", Modifier.widthIn(max = 680.dp))
            Spacer(modifier = Modifier.height(6.dp))
            SurfaceCard(modifier = Modifier.widthIn(max = 680.dp), contentPadding = 0.dp) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Max concurrent transfers",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "Simultaneous incoming uploads",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        IconButton(
                            onClick = { onUpdateMaxConcurrentTransfers(settings.maxConcurrentTransfers - 1) },
                            enabled = settings.maxConcurrentTransfers > 1,
                        ) {
                            Icon(Icons.Rounded.Remove, contentDescription = "Decrease concurrent transfers")
                        }
                        Text(
                            text = "${settings.maxConcurrentTransfers}",
                            style = MonoTextStyle,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                        IconButton(
                            onClick = { onUpdateMaxConcurrentTransfers(settings.maxConcurrentTransfers + 1) },
                            enabled = settings.maxConcurrentTransfers < 10,
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = "Increase concurrent transfers")
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SettingsToggleRow(
                    title = "Direct transfer (no copy)",
                    subtitle = "Stream picked files directly without duplicating them on device",
                    checked = settings.directTransferEnabled,
                    onCheckedChange = onUpdateDirectTransferEnabled,
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SettingsRow(
                    title = "Max upload size",
                    subtitle = "Per-file limit for incoming uploads",
                    trailingText = when {
                        settings.maxUploadSizeMb <= 0 -> "Unlimited"
                        settings.maxUploadSizeMb >= 1024 -> "${settings.maxUploadSizeMb / 1024} GB"
                        else -> "${settings.maxUploadSizeMb} MB"
                    },
                    onClick = { showMaxUploadDialog = true },
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Folder,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Storage destination",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "${uiState.storageInfo.storagePathLabel} · ${SecurityUtils.formatBytes(uiState.storageInfo.availableBytes)} free",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .clickable { showClearHistoryDialog = true }
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                        .testTag("clear_history_button"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteSweep,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(22.dp),
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = "Clear transfer history",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }

        // Group 4: Appearance
        item {
            SettingsGroupTitle("Appearance", Modifier.widthIn(max = 680.dp))
            Spacer(modifier = Modifier.height(6.dp))
            SurfaceCard(modifier = Modifier.widthIn(max = 680.dp), contentPadding = 16.dp) {
                Text(
                    text = "Theme",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(10.dp))
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    val options = listOf(
                        ThemePreference.SYSTEM to "System",
                        ThemePreference.LIGHT to "Light",
                        ThemePreference.DARK to "Dark",
                    )
                    options.forEachIndexed { index, (pref, label) ->
                        SegmentedButton(
                            shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
                            selected = settings.themePreference == pref,
                            onClick = { onUpdateThemePreference(pref) },
                            modifier = Modifier.heightIn(min = 48.dp),
                            colors = SegmentedButtonDefaults.colors(
                                activeContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                activeContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                activeBorderColor = MaterialTheme.colorScheme.primary,
                                inactiveContainerColor = MaterialTheme.colorScheme.surface,
                                inactiveContentColor = MaterialTheme.colorScheme.onSurface,
                                inactiveBorderColor = MaterialTheme.colorScheme.outline,
                            ),
                        ) {
                            Text(
                                text = label,
                                maxLines = 2,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            }
        }

        // Group 5: Local-only Architecture Info
        item {
            SurfaceCard(modifier = Modifier.widthIn(max = 680.dp), contentPadding = 16.dp) {
                Row(
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                    Column {
                        Text(
                            text = "Private & offline by design",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "LocalShare runs an embedded HTTP/WebSocket server directly on this device with zero cloud storage or accounts. Files stay confined to LocalShare/Received and LocalShare/Shared. Android requires toggling Mobile Hotspot manually in system settings when Wi-Fi is unavailable.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(16.dp)) }
    }

    if (showNameDialog) {
        TextEditDialog(
            title = "Device name",
            initialValue = settings.deviceName,
            keyboardType = KeyboardType.Text,
            onSave = { onUpdateDeviceName(it) },
            onDismiss = { showNameDialog = false },
        )
    }

    if (showPortDialog) {
        TextEditDialog(
            title = "Server port (1024–65535)",
            initialValue = settings.port.toString(),
            keyboardType = KeyboardType.Number,
            onSave = { input ->
                input.toIntOrNull()?.takeIf { it in 1024..65535 }?.let(onUpdatePort)
            },
            onDismiss = { showPortDialog = false },
        )
    }

    if (showPinDialog) {
        var pinInput by remember { mutableStateOf(settings.sessionPin) }
        AlertDialog(
            onDismissRequest = { showPinDialog = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            title = {
                Text(
                    text = "Session PIN",
                    color = MaterialTheme.colorScheme.onSurface,
                )
            },
            text = {
                Column {
                    Text(
                        text = "Enter 4 to 8 digits, or generate a new random PIN.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedTextField(
                        value = pinInput,
                        onValueChange = { pinInput = it.filter { ch -> ch.isDigit() }.take(8) },
                        label = { Text("PIN (4–8 digits)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp),
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    TextButton(
                        onClick = {
                            onRegeneratePin()
                            showPinDialog = false
                        },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text("Generate random PIN")
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (pinInput.length >= 4) onUpdateSessionPin(pinInput)
                        showPinDialog = false
                    },
                    enabled = pinInput.length >= 4,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showPinDialog = false },
                    modifier = Modifier.heightIn(min = 48.dp),
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant),
                ) {
                    Text("Cancel")
                }
            },
        )
    }

    if (showMaxUploadDialog) {
        val presets = listOf(
            0 to "Unlimited (free storage)",
            500 to "500 MB",
            1024 to "1 GB",
            2048 to "2 GB",
            5120 to "5 GB",
            10240 to "10 GB",
        )
        AlertDialog(
            onDismissRequest = { showMaxUploadDialog = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            title = {
                Text(
                    text = "Max upload size",
                    color = MaterialTheme.colorScheme.onSurface,
                )
            },
            text = {
                Column {
                    presets.forEach { (mb, label) ->
                        val selected = settings.maxUploadSizeMb == mb
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clickable {
                                    onUpdateMaxUploadSizeMb(mb)
                                    showMaxUploadDialog = false
                                }
                                .padding(horizontal = 4.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(
                                    imageVector = if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                                    contentDescription = null,
                                    tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp),
                                )
                                Text(
                                    text = label,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                            if (selected) {
                                Text(
                                    text = "Selected",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { showMaxUploadDialog = false },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text("Done") }
            },
        )
    }

    if (showAutoStopDialog) {
        val presets = listOf(0 to "Off", 15 to "15 min", 30 to "30 min", 60 to "1 hour")
        AlertDialog(
            onDismissRequest = { showAutoStopDialog = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            title = {
                Text(
                    text = "Auto-stop sharing when idle",
                    color = MaterialTheme.colorScheme.onSurface,
                )
            },
            text = {
                Column {
                    presets.forEach { (mins, label) ->
                        val selected = settings.autoStopMinutes == mins
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clickable {
                                    onUpdateAutoStopMinutes(mins)
                                    showAutoStopDialog = false
                                }
                                .padding(horizontal = 4.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(
                                    imageVector = if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                                    contentDescription = null,
                                    tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp),
                                )
                                Text(
                                    text = label,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                            if (selected) {
                                Text(
                                    text = "Selected",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { showAutoStopDialog = false },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text("Done") }
            },
        )
    }

    if (showClearHistoryDialog) {
        ConfirmActionDialog(
            title = "Clear transfer history?",
            message = "This removes completed and failed transfer records. Your shared and received files will remain safe.",
            confirmLabel = "Clear history",
            isDestructive = true,
            onConfirm = onClearTransferHistory,
            onDismiss = { showClearHistoryDialog = false },
        )
    }
}

@Composable
private fun SettingsGroupTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
    )
}

@Composable
private fun SettingsRow(
    title: String,
    subtitle: String,
    trailingText: String,
    monoTrailing: Boolean = false,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = trailingText,
            style = if (monoTrailing) MonoTextStyle else MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.End,
            maxLines = 2,
            modifier = Modifier.widthIn(max = 160.dp),
        )
        Spacer(modifier = Modifier.width(4.dp))
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun TextEditDialog(
    title: String,
    initialValue: String,
    keyboardType: KeyboardType,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var value by remember { mutableStateOf(initialValue) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        title = {
            Text(
                text = title,
                color = MaterialTheme.colorScheme.onSurface,
            )
        },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                label = { Text(title) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp),
            )
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onSave(value)
                    onDismiss()
                },
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp),
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant),
            ) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}
