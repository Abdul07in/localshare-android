package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.FileCategory
import com.example.ui.theme.LocalSemanticColors
import com.example.ui.theme.LsAmber
import com.example.ui.theme.LsCobalt
import com.example.ui.theme.LsEmerald
import com.example.ui.theme.LsTeal
import com.example.ui.theme.LsViolet
import com.example.utils.QrCodeGenerator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun LocalShareLogo(
    size: Dp = 36.dp,
    modifier: Modifier = Modifier,
) {
    val tileShape = RoundedCornerShape(size * 0.30f)
    Box(
        modifier = modifier
            .size(size)
            .shadow(
                elevation = 10.dp,
                shape = tileShape,
                ambientColor = LsCobalt.copy(alpha = 0.28f),
                spotColor = LsCobalt.copy(alpha = 0.48f),
            )
            .clip(tileShape)
            .background(
                Brush.linearGradient(
                    colors = listOf(Color(0xFF3490FF), LsCobalt, Color(0xFF0047C2)),
                ),
            )
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(
                    listOf(Color(0x99FFFFFF), Color(0x24FFFFFF), Color(0x2E001A52)),
                ),
                shape = tileShape,
            ),
        contentAlignment = Alignment.Center,
    ) {
        // Soft overhead curved sheen for tactile 3D app-icon depth
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(size * 0.46f)
                .align(Alignment.TopCenter)
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0x40FFFFFF), Color.Transparent),
                    ),
                ),
        )
        Icon(
            imageVector = Icons.Rounded.SwapHoriz,
            contentDescription = stringResource(R.string.cd_app_logo),
            tint = Color.White,
            modifier = Modifier.size(size * 0.6f),
        )
    }
}

@Composable
fun SurfaceCard(
    modifier: Modifier = Modifier,
    contentPadding: Dp = 18.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    GlassCard(
        modifier = modifier,
        contentPadding = contentPadding,
        content = content,
    )
}

@Composable
fun StatusPill(
    label: String,
    dotColor: Color,
    containerColor: Color,
    textColor: Color = dotColor,
    pulsing: Boolean = false,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.shadow(
            elevation = 3.dp,
            shape = CircleShape,
            ambientColor = dotColor.copy(alpha = 0.14f),
            spotColor = dotColor.copy(alpha = 0.22f),
        ),
        shape = CircleShape,
        color = containerColor,
        border = BorderStroke(
            width = 1.dp,
            brush = Brush.verticalGradient(
                listOf(Color.White.copy(alpha = 0.55f), dotColor.copy(alpha = 0.24f)),
            ),
        ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            PulsingStatusDot(
                color = dotColor,
                isPulsing = pulsing,
                size = 7.dp,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = textColor,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
fun QrCodeDisplay(
    content: String,
    size: Dp = 188.dp,
    modifier: Modifier = Modifier,
) {
    val bitmapState = produceState<Bitmap?>(initialValue = null, key1 = content) {
        value = withContext(Dispatchers.Default) {
            QrCodeGenerator.generateBitmap(content = content, sizePx = 560)
        }
    }

    Surface(
        modifier = modifier
            .size(size)
            .shadow(
                elevation = 16.dp,
                shape = RoundedCornerShape(24.dp),
                ambientColor = Color(0x180F172A),
                spotColor = Color(0x280468FC),
            ),
        shape = RoundedCornerShape(24.dp),
        color = Color.White,
        border = BorderStroke(
            width = 1.dp,
            brush = Brush.verticalGradient(
                listOf(Color(0xFFFFFFFF), Color(0xFFE6ECF5), Color(0xFFCCD7E8)),
            ),
        ),
    ) {
        Box(
            modifier = Modifier.padding(12.dp),
            contentAlignment = Alignment.Center,
        ) {
            val bmp = bitmapState.value
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = stringResource(R.string.cd_qr_code),
                    modifier = Modifier.size(size - 24.dp),
                    contentScale = ContentScale.Fit,
                )
            } else {
                Text(
                    text = "Generating…",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFF5A6475),
                )
            }
        }
    }
}

@Composable
fun FileTypeIconBadge(
    category: FileCategory,
    modifier: Modifier = Modifier,
) {
    val isDark = LocalSemanticColors.current.isDark
    val (icon, tint) = when (category) {
        FileCategory.IMAGE -> Icons.Rounded.Image to (if (isDark) Color(0xFF78A9FF) else LsCobalt)
        FileCategory.VIDEO -> Icons.Rounded.VideoFile to (if (isDark) Color(0xFFC4B5FD) else Color(0xFF5B21B6))
        FileCategory.AUDIO -> Icons.Rounded.AudioFile to (if (isDark) Color(0xFF67E8F9) else LsTeal)
        FileCategory.DOCUMENT -> Icons.Rounded.Description to (if (isDark) Color(0xFF34D399) else Color(0xFF047857))
        FileCategory.ARCHIVE -> Icons.Rounded.Archive to (if (isDark) Color(0xFFFBBF24) else Color(0xFF92400E))
        FileCategory.OTHER -> Icons.Rounded.InsertDriveFile to MaterialTheme.colorScheme.onSurfaceVariant
    }

    val badgeShape = RoundedCornerShape(14.dp)
    Box(
        modifier = modifier
            .size(44.dp)
            .shadow(
                elevation = 3.dp,
                shape = badgeShape,
                ambientColor = tint.copy(alpha = 0.14f),
                spotColor = tint.copy(alpha = 0.24f),
            )
            .clip(badgeShape)
            .background(
                Brush.verticalGradient(
                    listOf(tint.copy(alpha = 0.20f), tint.copy(alpha = 0.11f)),
                ),
            )
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(
                    listOf(Color.White.copy(alpha = 0.42f), tint.copy(alpha = 0.20f)),
                ),
                shape = badgeShape,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = category.name.lowercase(),
            tint = tint,
            modifier = Modifier.size(22.dp),
        )
    }
}

@Composable
fun EmptyStateView(
    icon: ImageVector,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(30.dp),
            )
        }
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (action != null) {
            Spacer(modifier = Modifier.height(18.dp))
            action()
        }
    }
}

@Composable
fun ConfirmActionDialog(
    title: String,
    message: String,
    confirmLabel: String,
    isDestructive: Boolean = true,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
        },
        text = {
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onConfirm()
                    onDismiss()
                },
                modifier = Modifier.heightIn(min = 48.dp),
                colors = if (isDestructive) {
                    ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                } else {
                    ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.primary)
                },
            ) {
                Text(confirmLabel)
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

fun formatRelativeTime(timestamp: Long, nowMs: Long = System.currentTimeMillis()): String {
    val diffSec = ((nowMs - timestamp) / 1000L).coerceAtLeast(0L)
    return when {
        diffSec < 10 -> "Just now"
        diffSec < 60 -> "${diffSec}s ago"
        diffSec < 3600 -> "${diffSec / 60}m ago"
        diffSec < 86400 -> "${diffSec / 3600}h ago"
        else -> SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(timestamp))
    }
}

fun formatShortDate(timestamp: Long): String =
    SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(timestamp))
