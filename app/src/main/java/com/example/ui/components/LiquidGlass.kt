package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.LocalSemanticColors

/**
 * Minimal iOS Liquid Glass ambient backdrop with soft diffused radial light orbs.
 * Renders directly in DrawScope so it adapts seamlessly to any screen size or orientation.
 */
@Composable
fun LiquidGlassBackdrop(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val isDark = LocalSemanticColors.current.isDark
    val baseColor = if (isDark) Color(0xFF070A12) else Color(0xFFEEF2F8)
    val orbPrimary = if (isDark) Color(0x382563EB) else Color(0x220468FC)
    val orbCyan = if (isDark) Color(0x280891B2) else Color(0x1C06B6D4)
    val orbViolet = if (isDark) Color(0x224F46E5) else Color(0x146366F1)
    val orbPearl = if (isDark) Color(0x0DFFFFFF) else Color(0xB8FFFFFF)

    Box(
        modifier = modifier
            .fillMaxSize()
            .drawBehind {
                drawRect(color = baseColor)
                // Soft top-left cobalt aura
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(orbPrimary, Color.Transparent),
                        center = Offset(size.width * 0.14f, size.height * 0.08f),
                        radius = size.maxDimension * 0.62f,
                    ),
                    radius = size.maxDimension * 0.62f,
                    center = Offset(size.width * 0.14f, size.height * 0.08f),
                )
                // Soft mid-right aqua refraction
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(orbCyan, Color.Transparent),
                        center = Offset(size.width * 0.90f, size.height * 0.28f),
                        radius = size.maxDimension * 0.56f,
                    ),
                    radius = size.maxDimension * 0.56f,
                    center = Offset(size.width * 0.90f, size.height * 0.28f),
                )
                // Subtle bottom-left indigo warmth
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(orbViolet, Color.Transparent),
                        center = Offset(size.width * 0.24f, size.height * 0.88f),
                        radius = size.maxDimension * 0.58f,
                    ),
                    radius = size.maxDimension * 0.58f,
                    center = Offset(size.width * 0.24f, size.height * 0.88f),
                )
                // Delicate top center pearl highlight
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(orbPearl, Color.Transparent),
                        center = Offset(size.width * 0.55f, size.height * 0.02f),
                        radius = size.maxDimension * 0.45f,
                    ),
                    radius = size.maxDimension * 0.45f,
                    center = Offset(size.width * 0.55f, size.height * 0.02f),
                )
            },
    ) {
        CompositionLocalProvider(
            LocalContentColor provides MaterialTheme.colorScheme.onBackground,
        ) {
            content()
        }
    }
}

/**
 * Frosted translucent Liquid Glass surface with a vertical specular sheen and crisp top rim light.
 */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(26.dp),
    contentPadding: Dp = 18.dp,
    elevated: Boolean = true,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val isDark = LocalSemanticColors.current.isDark
    val fillBrush = remember(isDark) {
        if (isDark) {
            Brush.verticalGradient(
                colors = listOf(
                    Color(0xD11B2436),
                    Color(0xBD121826),
                    Color(0xB50D121E),
                ),
            )
        } else {
            Brush.verticalGradient(
                colors = listOf(
                    Color(0xE8FFFFFF),
                    Color(0xD4FBFDFE),
                    Color(0xC7F0F5FC),
                ),
            )
        }
    }
    val rimBrush = remember(isDark) {
        if (isDark) {
            Brush.verticalGradient(
                colors = listOf(
                    Color(0x5EFFFFFF),
                    Color(0x1CFFFFFF),
                    Color(0x28000000),
                ),
            )
        } else {
            Brush.verticalGradient(
                colors = listOf(
                    Color(0xFFFFFFFF),
                    Color(0xB8E2E8F0),
                    Color(0x99B8C5D8),
                ),
            )
        }
    }
    val sheenColor = if (isDark) Color(0x12FFFFFF) else Color(0x47FFFFFF)
    val undersideColor = if (isDark) Color(0x2E000000) else Color(0x140F172A)

    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (onClick != null && pressed) 0.985f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "glass_card_scale",
    )
    val pressShiftDp by animateFloatAsState(
        targetValue = if (onClick != null && pressed) 1.5f else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "glass_card_shift",
    )

    val shadowColor = if (isDark) Color(0x80000000) else Color(0x1D0F172A)
    val ambientColor = if (isDark) Color(0x52000000) else Color(0x120F172A)
    val cardElevation = when {
        onClick != null && pressed && elevated -> 5.dp
        elevated && isDark -> 14.dp
        elevated -> 12.dp
        isDark -> 5.dp
        else -> 4.dp
    }

    val baseModifier = modifier
        .fillMaxWidth()
        .graphicsLayer {
            scaleX = pressScale
            scaleY = pressScale
            translationY = pressShiftDp * density
        }
        .shadow(
            elevation = cardElevation,
            shape = shape,
            ambientColor = ambientColor,
            spotColor = shadowColor,
        )
        .clip(shape)
        .background(brush = fillBrush, shape = shape)
        .drawWithContent {
            drawContent()
            // Subtle top glass sheen catching overhead light
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(sheenColor, Color.Transparent),
                    startY = 0f,
                    endY = size.height * 0.34f,
                ),
                size = Size(size.width, size.height * 0.34f),
            )
            // Soft bottom lip for natural thickness
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color.Transparent, undersideColor),
                    startY = size.height * 0.88f,
                    endY = size.height,
                ),
                topLeft = Offset(0f, size.height * 0.88f),
                size = Size(size.width, size.height * 0.12f),
            )
        }
        .border(width = 1.dp, brush = rimBrush, shape = shape)
        .then(
            if (onClick != null) {
                Modifier.clickable(
                    interactionSource = interactionSource,
                    indication = ripple(),
                    onClick = onClick,
                )
            } else {
                Modifier
            },
        )

    CompositionLocalProvider(
        LocalContentColor provides MaterialTheme.colorScheme.onSurface,
    ) {
        Column(
            modifier = baseModifier.padding(contentPadding),
            content = content,
        )
    }
}

/**
 * Circular frosted Liquid Glass icon button with subtle convex 3D dome finish,
 * guaranteed 48.dp touch target, and tactile press depression.
 */
@Composable
fun GlassIconButton(
    onClick: () -> Unit,
    icon: ImageVector,
    contentDescription: String,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    visualSize: Dp = 42.dp,
) {
    val isDark = LocalSemanticColors.current.isDark
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.92f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "glass_icon_scale",
    )
    val pressShift by animateFloatAsState(
        targetValue = if (pressed) 1.2f else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "glass_icon_shift",
    )
    val domeFill = remember(isDark) {
        if (isDark) {
            Brush.verticalGradient(listOf(Color(0xD4232D42), Color(0xBD151B28)))
        } else {
            Brush.verticalGradient(listOf(Color(0xF5FFFFFF), Color(0xD4EBF0F8)))
        }
    }
    val domeRim = remember(isDark) {
        if (isDark) {
            Brush.verticalGradient(listOf(Color(0x58FFFFFF), Color(0x20FFFFFF), Color(0x30000000)))
        } else {
            Brush.verticalGradient(listOf(Color(0xFFFFFFFF), Color(0xC2DCE4EF), Color(0x8FB8C5D8)))
        }
    }

    Box(
        modifier = modifier
            .size(48.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationY = pressShift * density
            }
            .clip(CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = true),
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(visualSize)
                .shadow(
                    elevation = if (pressed) 2.dp else if (isDark) 7.dp else 5.dp,
                    shape = CircleShape,
                    ambientColor = if (isDark) Color(0x66000000) else Color(0x160F172A),
                    spotColor = if (isDark) Color(0x88000000) else Color(0x200F172A),
                )
                .clip(CircleShape)
                .background(brush = domeFill, shape = CircleShape)
                .border(width = 1.dp, brush = domeRim, shape = CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = tint,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/**
 * Luminous status dot that subtly breathes when active.
 */
@Composable
fun PulsingStatusDot(
    color: Color,
    isPulsing: Boolean,
    size: Dp = 8.dp,
) {
    if (!isPulsing) {
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(color),
        )
        return
    }
    val infiniteTransition = rememberInfiniteTransition(label = "pulse_dot")
    val haloScale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.9f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400),
            repeatMode = RepeatMode.Restart,
        ),
        label = "halo_scale",
    )
    val haloAlpha by infiniteTransition.animateFloat(
        initialValue = 0.55f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400),
            repeatMode = RepeatMode.Restart,
        ),
        label = "halo_alpha",
    )

    Box(
        modifier = Modifier.size(size * 2f),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(size)
                .graphicsLayer {
                    scaleX = haloScale
                    scaleY = haloScale
                    alpha = haloAlpha
                }
                .clip(CircleShape)
                .background(color),
        )
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(color),
        )
    }
}

/**
 * Lightweight descriptor for floating navigation items.
 */
data class GlassNavDestination(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val selected: Boolean,
    val badgeCount: Int,
    val tag: String,
    val onClick: () -> Unit,
)

/**
 * Signature iOS Liquid Glass floating bottom capsule navigation bar.
 * Respects system navigation bar / gesture pill insets safely.
 */
@Composable
fun FloatingGlassNavBar(
    items: List<GlassNavDestination>,
    modifier: Modifier = Modifier,
) {
    val isDark = LocalSemanticColors.current.isDark
    val capsuleFill = remember(isDark) {
        if (isDark) {
            Brush.verticalGradient(
                listOf(Color(0xDE20283B), Color(0xC9141A26), Color(0xC40F141F)),
            )
        } else {
            Brush.verticalGradient(
                listOf(Color(0xF5FFFFFF), Color(0xE0F6F9FD), Color(0xD6EBF1FA)),
            )
        }
    }
    val capsuleBorder = remember(isDark) {
        if (isDark) {
            Brush.verticalGradient(
                listOf(Color(0x66FFFFFF), Color(0x20FFFFFF), Color(0x30000000)),
            )
        } else {
            Brush.verticalGradient(
                listOf(Color(0xFFFFFFFF), Color(0xB8D5DFEC), Color(0x99B2C0D4)),
            )
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 520.dp)
                .shadow(
                    elevation = if (isDark) 24.dp else 18.dp,
                    shape = CircleShape,
                    ambientColor = if (isDark) Color(0x99000000) else Color(0x1C0F172A),
                    spotColor = if (isDark) Color(0xB8000000) else Color(0x2A0F172A),
                )
                .clip(CircleShape)
                .background(brush = capsuleFill, shape = CircleShape)
                .drawWithContent {
                    drawContent()
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                if (isDark) Color(0x16FFFFFF) else Color(0x52FFFFFF),
                                Color.Transparent,
                            ),
                            startY = 0f,
                            endY = size.height * 0.42f,
                        ),
                        size = Size(size.width, size.height * 0.42f),
                    )
                }
                .border(width = 1.dp, brush = capsuleBorder, shape = CircleShape)
                .padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items.forEach { item ->
                GlassNavBarItem(
                    item = item,
                    isDark = isDark,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun GlassNavBarItem(
    item: GlassNavDestination,
    isDark: Boolean,
    modifier: Modifier = Modifier,
) {
    val activeBg by animateColorAsState(
        targetValue = when {
            item.selected && isDark -> Color(0x364F8BFF)
            item.selected && !isDark -> Color(0x220468FC)
            else -> Color.Transparent
        },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "nav_pill_bg",
    )
    val activeBorder by animateColorAsState(
        targetValue = when {
            item.selected && isDark -> Color(0x47FFFFFF)
            item.selected && !isDark -> Color(0xFFFFFFFF)
            else -> Color.Transparent
        },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "nav_pill_border",
    )
    val tint by animateColorAsState(
        targetValue = if (item.selected) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        label = "nav_item_tint",
    )

    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.92f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "nav_item_press",
    )
    val pressShift by animateFloatAsState(
        targetValue = if (pressed) 1f else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "nav_item_shift",
    )

    Box(
        modifier = modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 56.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationY = pressShift * density
            }
            .clip(CircleShape)
            .background(activeBg, CircleShape)
            .then(
                if (item.selected) {
                    Modifier.border(width = 1.dp, color = activeBorder, shape = CircleShape)
                } else {
                    Modifier
                },
            )
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = true),
                onClick = item.onClick,
            )
            .padding(horizontal = 2.dp, vertical = 6.dp)
            .testTag(item.tag),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(contentAlignment = Alignment.TopEnd) {
                Icon(
                    imageVector = if (item.selected) item.selectedIcon else item.unselectedIcon,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(22.dp),
                )
                if (item.badgeCount > 0) {
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minWidth = 18.dp, minHeight = 18.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary)
                            .border(1.5.dp, if (isDark) Color(0xFF141925) else Color.White, CircleShape)
                            .padding(horizontal = 4.dp, vertical = 1.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = if (item.badgeCount > 9) "9+" else "${item.badgeCount}",
                            color = MaterialTheme.colorScheme.onPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            lineHeight = 13.sp,
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = item.label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = if (item.selected) FontWeight.SemiBold else FontWeight.Medium,
                ),
                color = tint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Matching translucent Liquid Glass navigation rail for tablets, foldables, and landscape screens.
 */
@Composable
fun FloatingGlassNavRail(
    items: List<GlassNavDestination>,
    modifier: Modifier = Modifier,
) {
    val isDark = LocalSemanticColors.current.isDark
    val railFill = remember(isDark) {
        if (isDark) {
            Brush.verticalGradient(listOf(Color(0xD620283B), Color(0xC2141A26), Color(0xBE0F141F)))
        } else {
            Brush.verticalGradient(listOf(Color(0xF2FFFFFF), Color(0xDCF6F9FD), Color(0xD0EBF1FA)))
        }
    }
    val railBorder = remember(isDark) {
        if (isDark) {
            Brush.verticalGradient(listOf(Color(0x5EFFFFFF), Color(0x1EFFFFFF), Color(0x30000000)))
        } else {
            Brush.verticalGradient(listOf(Color(0xFFFFFFFF), Color(0xB8D5DFEC), Color(0x99B2C0D4)))
        }
    }

    Column(
        modifier = modifier
            .padding(start = 12.dp, top = 16.dp, bottom = 16.dp)
            .widthIn(min = 84.dp, max = 112.dp)
            .shadow(
                elevation = if (isDark) 22.dp else 16.dp,
                shape = RoundedCornerShape(30.dp),
                ambientColor = if (isDark) Color(0x88000000) else Color(0x1C0F172A),
                spotColor = if (isDark) Color(0xB0000000) else Color(0x280F172A),
            )
            .clip(RoundedCornerShape(30.dp))
            .background(brush = railFill, shape = RoundedCornerShape(30.dp))
            .border(width = 1.dp, brush = railBorder, shape = RoundedCornerShape(30.dp))
            .padding(vertical = 12.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        items.forEach { item ->
            GlassNavBarItem(
                item = item,
                isDark = isDark,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
