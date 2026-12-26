package com.example.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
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
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.example.R
import com.example.data.model.FileFilter
import com.example.data.model.FileSortOption
import com.example.data.model.FileSource
import com.example.data.model.SharedFileItem
import com.example.data.model.WatchPartyMediaType
import com.example.data.security.SecurityUtils
import com.example.server.WatchPartyManager
import com.example.ui.MainUiState
import com.example.ui.components.ConfirmActionDialog
import com.example.ui.components.EmptyStateView
import com.example.ui.components.FileTypeIconBadge
import com.example.ui.components.GlassCard
import com.example.ui.components.GlassIconButton
import com.example.ui.components.formatShortDate
import com.example.ui.theme.LocalSemanticColors
import com.example.ui.theme.MonoTextStyle
import java.io.File

@Composable
fun FilesScreen(
    uiState: MainUiState,
    onSearchChange: (String) -> Unit,
    onFilterChange: (FileFilter) -> Unit,
    onSortChange: (FileSortOption) -> Unit,
    onPickFiles: () -> Unit,
    onDeleteFile: (String) -> Unit,
    onStartWatchParty: (SharedFileItem) -> Unit,
    getDiskFile: (SharedFileItem) -> File?,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val isDark = LocalSemanticColors.current.isDark
    var sortMenuExpanded by remember { mutableStateOf(false) }
    var filePendingDelete by remember { mutableStateOf<SharedFileItem?>(null) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 160.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp)
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        text = "Files",
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.6).sp,
                        ),
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text = "${uiState.files.size} items · ${SecurityUtils.formatBytes(uiState.storageInfo.totalUsedBytes)} used · ${SecurityUtils.formatBytes(uiState.storageInfo.availableBytes)} free",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Box {
                    GlassIconButton(
                        onClick = { sortMenuExpanded = true },
                        icon = Icons.AutoMirrored.Rounded.Sort,
                        contentDescription = stringResource(R.string.cd_sort_files),
                        modifier = Modifier.testTag("sort_files_button"),
                    )
                    DropdownMenu(
                        expanded = sortMenuExpanded,
                        onDismissRequest = { sortMenuExpanded = false },
                    ) {
                        DropdownMenuItem(
                            text = { Text("Newest first") },
                            onClick = {
                                onSortChange(FileSortOption.DATE_DESC)
                                sortMenuExpanded = false
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Name (A–Z)") },
                            onClick = {
                                onSortChange(FileSortOption.NAME_ASC)
                                sortMenuExpanded = false
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Largest first") },
                            onClick = {
                                onSortChange(FileSortOption.SIZE_DESC)
                                sortMenuExpanded = false
                            },
                        )
                    }
                }
            }
        }

        // Translucent search pill
        item {
            OutlinedTextField(
                value = uiState.searchQuery,
                onValueChange = onSearchChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp)
                    .heightIn(min = 56.dp)
                    .testTag("files_search_input"),
                label = { Text("Search files") },
                placeholder = { Text("Filter by name or type") },
                singleLine = true,
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
                trailingIcon = {
                    if (uiState.searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchChange("") }) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.cd_clear_search),
                            )
                        }
                    }
                },
                shape = CircleShape,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = if (isDark) Color(0xCC182030) else Color(0xE0FFFFFF),
                    unfocusedContainerColor = if (isDark) Color(0xBD141B29) else Color(0xCCFFFFFF),
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                    focusedTextColor = MaterialTheme.colorScheme.onSurface,
                    unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                    focusedLabelColor = MaterialTheme.colorScheme.primary,
                    unfocusedLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
            )
        }

        // Glass pill filters
        item {
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val options = listOf(
                    FileFilter.ALL to "All",
                    FileFilter.IMAGES to "Images",
                    FileFilter.DOCS to "Docs",
                    FileFilter.MEDIA to "Media",
                    FileFilter.ARCHIVES to "Archives",
                )
                items(options) { (filter, label) ->
                    val isSelected = uiState.fileFilter == filter
                    FilterChip(
                        selected = isSelected,
                        onClick = { onFilterChange(filter) },
                        label = { Text(label) },
                        shape = CircleShape,
                        modifier = Modifier.heightIn(min = 48.dp),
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

        if (uiState.filteredFiles.isEmpty()) {
            item {
                EmptyStateView(
                    icon = Icons.Outlined.FolderOpen,
                    title = if (uiState.files.isEmpty()) "No files yet" else "No matching files",
                    subtitle = if (uiState.files.isEmpty()) {
                        "Tap Add files to share from your device, or wait for incoming uploads."
                    } else {
                        "Try adjusting your search or category filter."
                    },
                )
            }
        } else {
            items(uiState.filteredFiles, key = { it.id }) { file ->
                FileRowCard(
                    file = file,
                    modifier = Modifier
                        .widthIn(max = 680.dp)
                        .animateItem(),
                    onOpenOrShare = {
                        if (file.isDirect && !file.directContentUri.isNullOrBlank()) {
                            runCatching {
                                val parsed = Uri.parse(file.directContentUri)
                                if (parsed.scheme == "content") {
                                    shareContentUri(context, parsed, file.mimeType, file.name)
                                }
                            }
                        } else {
                            val diskFile = getDiskFile(file)
                            if (diskFile != null && diskFile.exists()) {
                                shareLocalFile(context, diskFile, file.mimeType, file.name)
                            }
                        }
                    },
                    onDeleteClick = { filePendingDelete = file },
                    onWatchPartyClick = WatchPartyManager.detectWatchPartyMediaType(file)?.let {
                        { onStartWatchParty(file) }
                    },
                )
            }
        }
    }

    filePendingDelete?.let { target ->
        ConfirmActionDialog(
            title = if (target.isDirect) "Remove shared link?" else "Delete file?",
            message = if (target.isDirect) {
                "Stop sharing \"${target.name}\"? Your original file on this device will not be deleted."
            } else {
                "Remove \"${target.name}\" from LocalShare storage? This cannot be undone."
            },
            confirmLabel = if (target.isDirect) "Remove" else stringResource(R.string.action_delete),
            isDestructive = true,
            onConfirm = { onDeleteFile(target.id) },
            onDismiss = { filePendingDelete = null },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FileRowCard(
    file: SharedFileItem,
    onOpenOrShare: () -> Unit,
    onDeleteClick: () -> Unit,
    onWatchPartyClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val semantic = LocalSemanticColors.current
    val mediaType = remember(file.id, file.mimeType, file.name, file.category) {
        WatchPartyManager.detectWatchPartyMediaType(file)
    }
    val sourceLabel = if (file.source == FileSource.RECEIVED) "Received" else "Shared"
    val sourceColor = if (file.source == FileSource.RECEIVED) semantic.success else MaterialTheme.colorScheme.primary

    GlassCard(
        modifier = modifier.testTag("file_item_card_${file.id}"),
        shape = RoundedCornerShape(22.dp),
        contentPadding = 0.dp,
        elevated = false,
        onClick = onOpenOrShare,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FileTypeIconBadge(category = file.category)
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = file.name,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(3.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = sourceLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = sourceColor,
                    )
                    if (file.isDirect) {
                        Text(
                            text = "· Direct",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = semantic.warning,
                        )
                    }
                    Text(
                        text = "· ${SecurityUtils.formatBytes(file.sizeBytes)}",
                        style = MonoTextStyle.copy(fontSize = MaterialTheme.typography.labelSmall.fontSize),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = "· ${formatShortDate(file.addedAt)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (onWatchPartyClick != null && mediaType != null) {
                Spacer(modifier = Modifier.width(4.dp))
                IconButton(
                    onClick = onWatchPartyClick,
                    modifier = Modifier.testTag("watch_party_launch_${file.id}"),
                ) {
                    Icon(
                        imageVector = if (mediaType == WatchPartyMediaType.VIDEO) {
                            Icons.Rounded.LiveTv
                        } else {
                            Icons.Rounded.GraphicEq
                        },
                        contentDescription = "Start Watch Party for ${file.name}",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(21.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.width(4.dp))
            IconButton(onClick = onOpenOrShare) {
                Icon(
                    imageVector = Icons.Outlined.Share,
                    contentDescription = "Share ${file.name}",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(21.dp),
                )
            }
            Spacer(modifier = Modifier.width(4.dp))
            IconButton(onClick = onDeleteClick) {
                Icon(
                    imageVector = Icons.Outlined.Delete,
                    contentDescription = "Delete ${file.name}",
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(21.dp),
                )
            }
        }
    }
}

private fun shareLocalFile(context: Context, file: File, mimeType: String, name: String) {
    runCatching {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        shareContentUri(context, uri, mimeType, name)
    }
}

private fun shareContentUri(context: Context, uri: Uri, mimeType: String, name: String) {
    runCatching {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TITLE, name)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, name))
    }
}
