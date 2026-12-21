package org.example.project.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.runtime.getValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.example.project.domain.model.Branch
import org.example.project.domain.model.StockStatus
import org.example.project.domain.util.toPersianLabel
import org.example.project.theme.AppThemeTokens
import org.example.project.theme.LocalIsDarkTheme
import org.example.project.theme.LocalToggleDarkTheme

@Composable
fun RasadLaunchLoader(modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val transition = rememberInfiniteTransition(label = "Warehouse doors")
    val open by transition.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(800, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "Door opening",
    )
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Canvas(
            Modifier
                .size(88.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(colors.primaryContainer),
        ) {
            scale(size.width / 88f, pivot = Offset.Zero) {
                val warehouse = Path().apply {
                    moveTo(12f, 35f)
                    lineTo(44f, 16f)
                    lineTo(76f, 35f)
                    lineTo(76f, 69f)
                    lineTo(12f, 69f)
                    close()
                }
                drawPath(warehouse, colors.primary)
                drawRect(colors.primaryContainer, Offset(22f, 37f), Size(44f, 32f))
                drawRect(colors.primary, Offset(30f, 56f), Size(13f, 11f))
                drawRect(colors.primary, Offset(45f, 56f), Size(13f, 11f))
                drawRect(colors.primary, Offset(37f, 43f), Size(13f, 11f))
                clipRect(22f, 37f, 66f, 69f) {
                    val travel = 21f * open
                    drawRect(colors.primary, Offset(22f - travel, 37f), Size(22f, 32f))
                    drawRect(colors.onPrimaryContainer, Offset(44f + travel, 37f), Size(22f, 32f))
                }
            }
        }
        Text(
            "رصد انبار",
            Modifier.padding(top = 12.dp),
            style = MaterialTheme.typography.headlineSmall,
            color = colors.onBackground,
        )
        Text("در حال بارگذاری...", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
    }
}

/** DESIGN.md shapes: `lg` (16dp) for cards, `md` (12dp) for inputs/tiles, `DEFAULT` (8dp) for nested segments. */
private val CardShape = RoundedCornerShape(16.dp)
private val FieldShape = RoundedCornerShape(12.dp)
private val SegmentShape = RoundedCornerShape(8.dp)

/**
 * DESIGN.md surface ladders: Light interactive tiles/inputs use `outline` (`#DAD7CD`),
 * while Dark raises them to `outline-strong` (`#435246`).
 */
@Composable
private fun controlBorderColor(): Color {
    val surfaces = AppThemeTokens.surfaceColors
    return if (LocalIsDarkTheme.current) surfaces.outlineStrong else surfaces.outline
}

@Composable
internal fun <T> RasadSegmentedSelector(
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = MaterialTheme.colorScheme
    val surfaces = AppThemeTokens.surfaceColors
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = FieldShape,
        color = surfaces.tile,
        border = BorderStroke(1.dp, controlBorderColor()),
    ) {
        Row(
            Modifier.selectableGroup().padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            options.forEach { option ->
                val active = option == selected
                Surface(
                    selected = active,
                    onClick = { onSelect(option) },
                    enabled = enabled,
                    modifier = Modifier.weight(1f),
                    shape = SegmentShape,
                    color = if (active) colors.primary else Color.Transparent,
                    contentColor = if (active) colors.onPrimary else colors.onSurfaceVariant,
                ) {
                    Box(
                        Modifier.heightIn(min = 44.dp).padding(horizontal = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            label(option),
                            style = MaterialTheme.typography.labelLarge,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun rasadFieldColors(): TextFieldColors {
    val colors = MaterialTheme.colorScheme
    val surfaces = AppThemeTokens.surfaceColors
    val borderColor = controlBorderColor()
    return OutlinedTextFieldDefaults.colors(
        focusedContainerColor = surfaces.input,
        unfocusedContainerColor = surfaces.input,
        focusedBorderColor = colors.primary,
        unfocusedBorderColor = borderColor,
        focusedTextColor = colors.onSurface,
        unfocusedTextColor = colors.onSurface,
        focusedPlaceholderColor = colors.onSurfaceVariant,
        unfocusedPlaceholderColor = colors.onSurfaceVariant,
        focusedLabelColor = colors.onSurfaceVariant,
        unfocusedLabelColor = colors.onSurfaceVariant,
        cursorColor = colors.primary,
    )
}

@Composable
fun RasadCard(
    modifier: Modifier = Modifier,
    containerColor: Color = AppThemeTokens.surfaceColors.card,
    borderColor: Color = AppThemeTokens.surfaceColors.outline,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier,
        shape = CardShape,
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        shadowElevation = 0.dp,
    ) {
        Column(
            modifier = Modifier.padding(contentPadding),
            content = content,
        )
    }
}

@Composable
fun RasadClickableCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    containerColor: Color = AppThemeTokens.surfaceColors.card,
    borderColor: Color = AppThemeTokens.surfaceColors.outline,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier,
        shape = CardShape,
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        shadowElevation = 0.dp,
    ) {
        Column(
            modifier = Modifier.padding(contentPadding),
            content = content,
        )
    }
}

@Composable
fun StatusBadge(
    status: StockStatus,
    modifier: Modifier = Modifier,
) {
    val statusColors = AppThemeTokens.statusColors
    val (container, content, borderColor) = when (status) {
        StockStatus.CRITICAL -> Triple(
            statusColors.criticalContainer,
            statusColors.criticalContent,
            statusColors.criticalBorder,
        )
        StockStatus.LOW -> Triple(
            statusColors.lowContainer,
            statusColors.lowContent,
            statusColors.lowBorder,
        )
        StockStatus.HEALTHY -> Triple(
            statusColors.healthyContainer,
            statusColors.healthyContent,
            statusColors.healthyBorder,
        )
    }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = container,
        contentColor = content,
        border = borderColor?.let { BorderStroke(1.dp, it) },
    ) {
        Text(
            text = status.toPersianLabel(),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
        )
    }
}

@Composable
fun BranchSelector(
    branches: List<Branch>,
    activeBranchId: String?,
    isSwitching: Boolean,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (branches.size <= 1) return
    val colors = MaterialTheme.colorScheme
    val branchBorder = controlBorderColor()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "شعبه:",
            style = MaterialTheme.typography.labelMedium,
            color = colors.onSurfaceVariant,
        )
        branches.forEach { branch ->
            val selected = branch.id == activeBranchId
            Surface(
                onClick = { onSelect(branch.id) },
                enabled = !isSwitching,
                shape = RoundedCornerShape(999.dp),
                color = if (selected) colors.primary else colors.surfaceVariant,
                contentColor = if (selected) colors.onPrimary else colors.onSurface,
                border = if (selected) null else BorderStroke(1.dp, branchBorder),
            ) {
                Box(
                    modifier = Modifier.heightIn(min = 44.dp).padding(horizontal = 16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = branch.name,
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                    )
                }
            }
        }
        if (isSwitching) {
            Spacer(Modifier.width(4.dp))
            androidx.compose.material3.CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                strokeWidth = 2.dp,
                color = colors.primary,
            )
        }
    }
}

@Composable
private fun TopBarActionButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    containerColor: Color = MaterialTheme.colorScheme.surfaceVariant,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    borderColor: Color = MaterialTheme.colorScheme.outlineVariant,
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.size(44.dp),
        shape = SegmentShape,
        color = containerColor,
        contentColor = contentColor,
        border = BorderStroke(1.dp, borderColor),
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
fun AppTopBar(
    roleLabel: String? = null,
    userName: String = "",
    isRefreshing: Boolean = false,
    onRefresh: () -> Unit,
    onLogout: () -> Unit,
    isDarkTheme: Boolean = LocalIsDarkTheme.current,
    onToggleDarkMode: (() -> Unit)? = LocalToggleDarkTheme.current,
) {
    val colors = MaterialTheme.colorScheme
    val surfaces = AppThemeTokens.surfaceColors
    val statusColors = AppThemeTokens.statusColors
    val actionContainer = if (isDarkTheme) surfaces.tile.copy(alpha = 0.7f) else surfaces.input

    Surface(
        color = colors.surface,
        contentColor = colors.onSurface,
        shadowElevation = 0.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.fillMaxWidth()) {
            BoxWithConstraints(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                val isCompact = maxWidth < 640.dp
                Row(
                    modifier = Modifier
                        .widthIn(max = 1280.dp)
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = if (isCompact) 16.dp else 24.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f, fill = false),
                    ) {
                        Surface(
                            shape = SegmentShape,
                            color = colors.primary,
                            contentColor = colors.onPrimary,
                        ) {
                            Box(
                                modifier = Modifier.size(36.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = AppIcons.Warehouse,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "رصد انبار",
                                style = MaterialTheme.typography.titleLarge,
                                color = colors.onSurface,
                                maxLines = 1,
                            )
                            if (!roleLabel.isNullOrBlank()) {
                                Text(
                                    text = roleLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (!isCompact && userName.isNotBlank()) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(horizontal = 4.dp),
                            ) {
                                Icon(
                                    imageVector = AppIcons.Person,
                                    contentDescription = null,
                                    tint = colors.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = userName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        TopBarActionButton(
                            icon = if (isDarkTheme) AppIcons.Sun else AppIcons.Moon,
                            contentDescription = if (isDarkTheme) "تغییر به حالت روشن" else "تغییر به حالت تاریک",
                            onClick = { onToggleDarkMode?.invoke() },
                            enabled = onToggleDarkMode != null,
                            containerColor = actionContainer,
                            contentColor = if (isDarkTheme) statusColors.lowContent else colors.onSurface,
                        )

                        TopBarActionButton(
                            icon = AppIcons.Refresh,
                            contentDescription = "به‌روزرسانی",
                            onClick = onRefresh,
                            enabled = !isRefreshing,
                            containerColor = actionContainer,
                            contentColor = colors.onSurface,
                        )

                        TopBarActionButton(
                            icon = AppIcons.Logout,
                            contentDescription = "خروج",
                            onClick = onLogout,
                            containerColor = statusColors.criticalContainer.copy(alpha = 0.6f),
                            contentColor = statusColors.criticalContent,
                            borderColor = statusColors.criticalBorder ?: colors.outlineVariant,
                        )
                    }
                }
            }
            HorizontalDivider(thickness = 1.dp, color = colors.outlineVariant)
        }
    }
}

@Composable
fun InlineFeedbackBanner(
    message: String,
    isError: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val statusColors = AppThemeTokens.statusColors
    val containerColor = if (isError) statusColors.criticalContainer else statusColors.healthyContainer
    val contentColor = if (isError) statusColors.criticalContent else statusColors.healthyContent
    val borderColor = (if (isError) statusColors.criticalBorder else statusColors.healthyBorder)
        ?: colors.outlineVariant
    val icon = if (isError) AppIcons.Warning else AppIcons.Check

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = FieldShape,
        color = containerColor,
        contentColor = contentColor,
        border = BorderStroke(1.dp, borderColor),
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = message,
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.weight(1f),
            )
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.size(44.dp),
            ) {
                Icon(
                    imageVector = AppIcons.Close,
                    contentDescription = "بستن",
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}
