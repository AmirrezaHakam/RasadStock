package org.example.project.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.runtime.getValue
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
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
    val surfaces = AppThemeTokens.surfaceColors
    val statusColors = AppThemeTokens.statusColors
    val transition = rememberInfiniteTransition(label = "Warehouse doors")
    val open by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = keyframes {
                durationMillis = 3200
                0f at 0
                0f at 480
                1f at 1440
                1f at 2080
                0f at 3040
                0f at 3200
            },
            repeatMode = RepeatMode.Restart,
        ),
        label = "Door opening",
    )
    val sweep by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "Progress sweep",
    )
    val splashCanvas = colors.inverseSurface
    val splashContent = colors.inverseOnSurface
    val splashAccent = colors.inversePrimary
    val markContainer = surfaces.cardPure

    Box(modifier.fillMaxSize().background(splashCanvas)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Spacer(Modifier.height(48.dp))

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = markContainer,
                ) {
                    Canvas(
                        Modifier
                            .size(92.dp)
                            .padding(18.dp),
                    ) {
                        scale(size.width / 52f, pivot = Offset.Zero) {
                            val roof = Path().apply {
                                moveTo(6f, 22f)
                                lineTo(26f, 9f)
                                lineTo(46f, 22f)
                            }
                            val walls = Path().apply {
                                moveTo(11f, 20f)
                                lineTo(11f, 42f)
                                lineTo(41f, 42f)
                                lineTo(41f, 20f)
                            }
                            drawPath(
                                roof,
                                colors.primary,
                                style = Stroke(2.75f, cap = StrokeCap.Round, join = StrokeJoin.Round),
                            )
                            drawPath(
                                walls,
                                colors.onSurface,
                                style = Stroke(2.5f, cap = StrokeCap.Round, join = StrokeJoin.Round),
                            )

                            clipRect(16f, 24f, 36f, 42f) {
                                drawRect(
                                    colors.onSurface.copy(alpha = 0.16f),
                                    Offset(16f, 24f),
                                    Size(20f, 18f),
                                )
                                val crateAlpha = 0.25f + 0.75f * open
                                val crateCorner = CornerRadius(1f, 1f)
                                drawRoundRect(
                                    statusColors.lowContent.copy(alpha = crateAlpha),
                                    Offset(20f, 34f),
                                    Size(5.5f, 6f),
                                    crateCorner,
                                )
                                drawRoundRect(
                                    colors.primary.copy(alpha = crateAlpha),
                                    Offset(26.5f, 34f),
                                    Size(5.5f, 6f),
                                    crateCorner,
                                )
                                drawRoundRect(
                                    colors.secondary.copy(alpha = crateAlpha),
                                    Offset(23.2f, 27.5f),
                                    Size(5.5f, 5.5f),
                                    crateCorner,
                                )

                                val travel = 6.5f * open
                                val doorCorner = CornerRadius(1.2f, 1.2f)
                                val doorSize = Size(9f, 17.5f)
                                val leftDoor = Offset(16.5f - travel, 24.5f)
                                val rightDoor = Offset(26.5f + travel, 24.5f)
                                val doorStroke = Stroke(2f, join = StrokeJoin.Round)
                                drawRoundRect(markContainer, leftDoor, doorSize, doorCorner)
                                drawRoundRect(colors.primary, leftDoor, doorSize, doorCorner, style = doorStroke)
                                drawRoundRect(markContainer, rightDoor, doorSize, doorCorner)
                                drawRoundRect(colors.primary, rightDoor, doorSize, doorCorner, style = doorStroke)
                                drawLine(
                                    colors.primary,
                                    Offset(23.5f - travel, 32f),
                                    Offset(23.5f - travel, 35f),
                                    strokeWidth = 1.8f,
                                    cap = StrokeCap.Round,
                                )
                                drawLine(
                                    colors.primary,
                                    Offset(28.5f + travel, 32f),
                                    Offset(28.5f + travel, 35f),
                                    strokeWidth = 1.8f,
                                    cap = StrokeCap.Round,
                                )
                            }
                        }
                    }
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = "رصد انبار",
                        style = MaterialTheme.typography.displaySmall,
                        color = splashContent,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = "مدیریت هوشمند موجودی شعب",
                        style = MaterialTheme.typography.bodyMedium,
                        color = splashAccent,
                        textAlign = TextAlign.Center,
                    )
                }
            }

            Column(
                modifier = Modifier
                    .widthIn(max = 220.dp)
                    .fillMaxWidth()
                    .padding(bottom = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Canvas(
                    Modifier
                        .fillMaxWidth()
                        .height(6.dp),
                ) {
                    val radius = CornerRadius(size.height / 2f, size.height / 2f)
                    drawRoundRect(
                        splashContent.copy(alpha = 0.2f),
                        cornerRadius = radius,
                    )
                    val sweepWidth = size.width * 0.5f
                    val sweepX = (size.width + sweepWidth) * (1f - sweep) - sweepWidth
                    clipRect(0f, 0f, size.width, size.height) {
                        drawRoundRect(
                            markContainer,
                            topLeft = Offset(sweepX, 0f),
                            size = Size(sweepWidth, size.height),
                            cornerRadius = radius,
                        )
                    }
                }
                Text(
                    text = "در حال آماده‌سازی · نسخه ۱.۴.۰",
                    style = MaterialTheme.typography.labelSmall,
                    color = splashAccent,
                    textAlign = TextAlign.Center,
                )
            }
        }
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
    isCounted: Boolean = true,
) {
    val statusColors = AppThemeTokens.statusColors
    val surfaces = AppThemeTokens.surfaceColors
    val colors = MaterialTheme.colorScheme
    val (container, content, borderColor) = if (!isCounted) {
        Triple(surfaces.tile, colors.onSurfaceVariant, surfaces.outline)
    } else {
        when (status) {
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
    }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = container,
        contentColor = content,
        border = borderColor?.let { BorderStroke(1.dp, it) },
    ) {
        Text(
            text = if (isCounted) status.toPersianLabel() else "شمارش‌نشده",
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

/** Marks whether the active session runs against isolated in-memory demo data. */
val LocalIsDemoMode = staticCompositionLocalOf { false }

@Composable
fun AppTopBar(
    roleLabel: String? = null,
    userName: String = "",
    isRefreshing: Boolean = false,
    onRefresh: () -> Unit,
    onLogout: () -> Unit,
    isDarkTheme: Boolean = LocalIsDarkTheme.current,
    onToggleDarkMode: (() -> Unit)? = LocalToggleDarkTheme.current,
    isDemoMode: Boolean = LocalIsDemoMode.current,
    modeSwitchLabel: String? = null,
    modeSwitchEnabled: Boolean = true,
    onModeSwitch: (() -> Unit)? = null,
    onChangePassword: (() -> Unit)? = null,
    onHeaderClick: (() -> Unit)? = null,
    showActionButtons: Boolean = true,
) {
    val colors = MaterialTheme.colorScheme
    val surfaces = AppThemeTokens.surfaceColors
    val statusColors = AppThemeTokens.statusColors
    var overflowExpanded by remember { mutableStateOf(false) }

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
                        .padding(horizontal = if (isCompact) 16.dp else 24.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    val headerContent: @Composable () -> Unit = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(
                                horizontal = if (onHeaderClick != null) 6.dp else 0.dp,
                                vertical = if (onHeaderClick != null) 4.dp else 0.dp,
                            ),
                        ) {
                            Icon(
                                imageVector = AppIcons.Warehouse,
                                contentDescription = null,
                                tint = colors.primary,
                                modifier = Modifier.size(22.dp),
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                Text(
                                    text = "رصد انبار",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colors.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (!roleLabel.isNullOrBlank() || isDemoMode) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        if (!roleLabel.isNullOrBlank()) {
                                            Text(
                                                text = roleLabel,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = colors.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            if (onHeaderClick != null) {
                                                Icon(
                                                    imageVector = AppIcons.ChevronDown,
                                                    contentDescription = "منوی حساب کاربری",
                                                    tint = colors.onSurfaceVariant,
                                                    modifier = Modifier.size(16.dp),
                                                )
                                            }
                                        }
                                        if (isDemoMode) {
                                            Surface(
                                                shape = RoundedCornerShape(999.dp),
                                                color = statusColors.lowContainer,
                                                contentColor = statusColors.lowContent,
                                                border = statusColors.lowBorder?.let { BorderStroke(1.dp, it) },
                                            ) {
                                                Text(
                                                    text = "دمو",
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 1.dp),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (onHeaderClick != null) {
                            Surface(
                                onClick = onHeaderClick,
                                shape = RoundedCornerShape(10.dp),
                                color = Color.Transparent,
                                contentColor = colors.onSurface,
                            ) {
                                headerContent()
                            }
                        } else {
                            headerContent()
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (showActionButtons && !isCompact && userName.isNotBlank()) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(horizontal = 6.dp),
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

                        if (modeSwitchLabel != null && onModeSwitch != null) {
                            val modeIcon = if (modeSwitchLabel == "پنل مدیریت") {
                                AppIcons.BarChart
                            } else {
                                AppIcons.ReceiptLong
                            }
                            Surface(
                                onClick = onModeSwitch,
                                enabled = modeSwitchEnabled,
                                shape = RoundedCornerShape(10.dp),
                                color = colors.primaryContainer.copy(
                                    alpha = if (modeSwitchEnabled) 1f else 0.5f,
                                ),
                                contentColor = colors.primary.copy(
                                    alpha = if (modeSwitchEnabled) 1f else 0.5f,
                                ),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .heightIn(min = 38.dp)
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(
                                        imageVector = modeIcon,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Text(
                                        text = modeSwitchLabel,
                                        style = MaterialTheme.typography.labelLarge,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                }
                            }
                        }

                        if (showActionButtons) {
                            Box {
                                IconButton(
                                    onClick = { overflowExpanded = true },
                                    modifier = Modifier.size(44.dp),
                                ) {
                                    Icon(
                                        imageVector = AppIcons.MoreVert,
                                        contentDescription = "منوی بیشتر",
                                        tint = colors.onSurfaceVariant,
                                        modifier = Modifier.size(22.dp),
                                    )
                                }

                                DropdownMenu(
                                    expanded = overflowExpanded,
                                    onDismissRequest = { overflowExpanded = false },
                                    containerColor = surfaces.card,
                                ) {
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = "بروزرسانی",
                                                style = MaterialTheme.typography.bodyMedium,
                                            )
                                        },
                                        leadingIcon = {
                                            if (isRefreshing) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(18.dp),
                                                    strokeWidth = 2.dp,
                                                    color = colors.primary,
                                                )
                                            } else {
                                                Icon(
                                                    imageVector = AppIcons.Refresh,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(18.dp),
                                                )
                                            }
                                        },
                                        enabled = !isRefreshing,
                                        onClick = {
                                            overflowExpanded = false
                                            onRefresh()
                                        },
                                    )

                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = if (isDarkTheme) "حالت روز" else "حالت شب",
                                                style = MaterialTheme.typography.bodyMedium,
                                            )
                                        },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = if (isDarkTheme) AppIcons.Sun else AppIcons.Moon,
                                                contentDescription = null,
                                                tint = if (isDarkTheme) statusColors.lowContent else colors.onSurfaceVariant,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        },
                                        enabled = onToggleDarkMode != null,
                                        onClick = {
                                            overflowExpanded = false
                                            onToggleDarkMode?.invoke()
                                        },
                                    )

                                    if (onChangePassword != null) {
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = "تغییر رمز عبور",
                                                    style = MaterialTheme.typography.bodyMedium,
                                                )
                                            },
                                            leadingIcon = {
                                                Icon(
                                                    imageVector = AppIcons.Lock,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(18.dp),
                                                )
                                            },
                                            onClick = {
                                                overflowExpanded = false
                                                onChangePassword()
                                            },
                                        )
                                    }

                                    HorizontalDivider(
                                        color = colors.outlineVariant.copy(alpha = 0.6f),
                                    )

                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = "خروج از حساب",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = colors.error,
                                            )
                                        },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = AppIcons.Logout,
                                                contentDescription = null,
                                                tint = colors.error,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        },
                                        onClick = {
                                            overflowExpanded = false
                                            onLogout()
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
            HorizontalDivider(
                thickness = 1.dp,
                color = colors.outlineVariant.copy(alpha = 0.5f),
            )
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
