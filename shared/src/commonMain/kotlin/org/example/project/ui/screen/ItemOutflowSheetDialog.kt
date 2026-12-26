package org.example.project.ui.screen

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import org.example.project.domain.model.ItemOutflowReport
import org.example.project.domain.model.ReorderSummaryItem
import org.example.project.domain.model.StockStatus
import org.example.project.domain.util.formatQuantity
import org.example.project.domain.util.formatShiftDate
import org.example.project.domain.util.toPersianDigits
import org.example.project.theme.AppThemeTokens
import org.example.project.ui.components.AppIcons
import org.example.project.ui.components.RasadCard
import org.example.project.ui.components.RasadSegmentedSelector
import org.example.project.ui.components.StatusBadge
import kotlin.math.roundToInt

private fun quantity(value: Double) = toPersianDigits(formatQuantity(value))

@Composable
internal fun ItemOutflowSheetDialog(
    item: ReorderSummaryItem,
    loadOutflow: suspend (String, Int) -> Result<ItemOutflowReport>,
    onClose: () -> Unit,
) {
    var days by rememberSaveable(item.itemId) { mutableIntStateOf(14) }
    var attempt by remember { mutableIntStateOf(0) }
    var result by remember(item.itemId, days, attempt) { mutableStateOf<Result<ItemOutflowReport>?>(null) }
    LaunchedEffect(item.itemId, days, attempt) { result = loadOutflow(item.itemId, days) }

    val colors = MaterialTheme.colorScheme
    val surfaces = AppThemeTokens.surfaceColors
    val status = AppThemeTokens.statusColors

    Dialog(onDismissRequest = onClose) {
        RasadCard(Modifier.widthIn(max = 560.dp).fillMaxWidth()) {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = "نمودار خروج کالا",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = item.name,
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = surfaces.tile,
                                contentColor = colors.onSurfaceVariant,
                            ) {
                                Text(
                                    text = item.category,
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                )
                            }
                            StatusBadge(item.stockStatus)
                        }
                    }
                    Surface(
                        onClick = onClose,
                        modifier = Modifier.size(44.dp),
                        shape = RoundedCornerShape(8.dp),
                        color = Color.Transparent,
                        contentColor = colors.onSurfaceVariant,
                    ) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = AppIcons.Close,
                                contentDescription = "بستن نمودار",
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
                RasadSegmentedSelector(
                    options = listOf(7, 14, 30),
                    selected = days,
                    label = { "${toPersianDigits(it.toString())} روز" },
                    onSelect = { days = it },
                )
                val loaded = result
                when {
                    loaded == null -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        val tone = surfaces.tile
                        val shape = RoundedCornerShape(12.dp)
                        Spacer(Modifier.fillMaxWidth(0.55f).height(18.dp).background(tone, shape))
                        Spacer(Modifier.fillMaxWidth(0.85f).height(28.dp).background(tone, shape))
                        Spacer(Modifier.fillMaxWidth().height(124.dp).background(tone, shape))
                        LinearProgressIndicator(Modifier.fillMaxWidth(), color = colors.primary, trackColor = surfaces.tile)
                    }
                    loaded.isFailure -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = status.criticalContainer,
                            contentColor = status.criticalContent,
                            border = BorderStroke(1.dp, status.criticalBorder ?: surfaces.outline),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(AppIcons.Warning, null, Modifier.size(18.dp))
                                Text(
                                    text = "دریافت آمار خروج کالا ممکن نشد.",
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                        OutlinedButton(
                            onClick = { attempt++ },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, surfaces.outline),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = surfaces.cardPure,
                                contentColor = colors.onSurface,
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier.heightIn(min = 44.dp),
                        ) { Text("تلاش دوباره", style = MaterialTheme.typography.labelMedium) }
                    }
                    else -> OutflowDetails(item, loaded.getOrThrow())
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OutflowDetails(item: ReorderSummaryItem, report: ItemOutflowReport) {
    val colors = MaterialTheme.colorScheme
    val surfaces = AppThemeTokens.surfaceColors
    val status = AppThemeTokens.statusColors
    fun amount(value: Double) = "${quantity(value)} ${item.baseUnit}"
    val peak = report.peakPoint
    val currentStockColor = when {
        item.isUncounted || item.currentStock == null -> colors.onSurfaceVariant
        item.currentStock <= 0.0 -> status.criticalContent
        item.stockStatus == StockStatus.CRITICAL -> status.criticalContent
        item.stockStatus == StockStatus.LOW -> status.lowContent
        else -> colors.onSurface
    }

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutflowMetricTile("مجموع خروج", amount(report.totalOutflow), Modifier.weight(1f))
        OutflowMetricTile("میانگین روزانه", amount(report.avgDailyOutflow), Modifier.weight(1f))
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutflowMetricTile(
            label = "بیشترین مصرف",
            value = peak?.let { "${amount(it.totalQuantity)} • ${formatShiftDate(it.dateIso).substringAfter('/')}" } ?: "—",
            modifier = Modifier.weight(1f),
        )
        val daysRemaining = item.estDaysRemaining?.let { "${quantity(it)} روز" } ?: "— روز"
        val currentStockValue = when {
            item.isUncounted || item.currentStock == null -> "شمارش‌نشده"
            item.currentStock == 0.0 -> "ناموجود (۰ ${item.baseUnit}) • $daysRemaining"
            else -> "${amount(item.currentStock)} • $daysRemaining"
        }
        OutflowMetricTile(
            label = "موجودی فعلی",
            value = currentStockValue,
            modifier = Modifier.weight(1f),
            valueColor = currentStockColor,
        )
    }
    if (peak == null) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            color = surfaces.tile,
            border = BorderStroke(1.dp, surfaces.outline),
        ) {
            Text(
                text = "در این بازه زمانی خروجی ثبت نشده است.",
                style = MaterialTheme.typography.labelMedium,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            )
        }
        return
    }

    var selected by remember(report) { mutableIntStateOf(report.points.indexOf(peak)) }
    val point = report.points[selected]
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = status.healthyContainer,
        contentColor = status.healthyContent,
        border = BorderStroke(1.dp, status.healthyBorder ?: surfaces.outline),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "${formatShiftDate(point.dateIso)} • ${amount(point.totalQuantity)}",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "صبح: ${quantity(point.morningQuantity)} • شب: ${quantity(point.nightQuantity)}",
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
            )
        }
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = surfaces.cardPure,
        border = BorderStroke(1.dp, surfaces.outline),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutflowChart(report, selected) { selected = it }
        }
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = surfaces.tile,
        border = BorderStroke(1.dp, surfaces.outline),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedButton(
                onClick = { selected-- },
                enabled = selected > 0,
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, surfaces.outline),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = surfaces.cardPure,
                    contentColor = colors.onSurface,
                ),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                modifier = Modifier.heightIn(min = 44.dp),
            ) { Text("روز قبل", style = MaterialTheme.typography.labelSmall) }
            Text(
                text = "خط‌چین: میانگین روزانه",
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            OutlinedButton(
                onClick = { selected++ },
                enabled = selected < report.points.lastIndex,
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, surfaces.outline),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = surfaces.cardPure,
                    contentColor = colors.onSurface,
                ),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                modifier = Modifier.heightIn(min = 44.dp),
            ) { Text("روز بعد", style = MaterialTheme.typography.labelSmall) }
        }
    }
    val morningShare = if (report.totalOutflow > 0) {
        (report.morningTotal / report.totalOutflow).toFloat().coerceIn(0f, 1f)
    } else {
        0f
    }
    val morningPercent = (morningShare * 100).roundToInt()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(10.dp)
            .clip(RoundedCornerShape(50))
            .background(surfaces.tile),
    ) {
        if (morningShare > 0f) {
            Box(
                Modifier
                    .weight(morningShare)
                    .fillMaxHeight()
                    .background(colors.primary),
            )
        }
        if (morningShare < 1f) {
            Box(
                Modifier
                    .weight(1f - morningShare)
                    .fillMaxHeight()
                    .background(status.lowContent),
            )
        }
    }
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        ShiftLegendItem(
            dotColor = colors.primary,
            text = "شیفت صبح: ${amount(report.morningTotal)} (${toPersianDigits(morningPercent.toString())}٪)",
        )
        ShiftLegendItem(
            dotColor = status.lowContent,
            text = "شیفت شب: ${amount(report.nightTotal)} (${toPersianDigits((100 - morningPercent).toString())}٪)",
        )
    }
}

@Composable
private fun ShiftLegendItem(dotColor: Color, text: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(dotColor),
        )
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun OutflowMetricTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color? = null,
) {
    val colors = MaterialTheme.colorScheme
    val surfaces = AppThemeTokens.surfaceColors
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = surfaces.input,
        border = BorderStroke(1.dp, surfaces.outline),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = valueColor ?: colors.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun OutflowChart(report: ItemOutflowReport, selected: Int, onSelect: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val surfaces = AppThemeTokens.surfaceColors
    val status = AppThemeTokens.statusColors
    val points = report.points
    val select by rememberUpdatedState(onSelect)
    val peak = report.peakPoint?.totalQuantity ?: return
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(112.dp)
            .pointerInput(points) {
                detectTapGestures { tap ->
                    val column = (tap.x / size.width * points.size).toInt().coerceIn(points.indices)
                    select(points.lastIndex - column)
                }
            },
    ) {
        val step = size.width / points.size
        val baseline = size.height - 2.dp.toPx()
        val plotHeight = baseline - 4.dp.toPx()
        val barWidth = step * 0.62f
        val gap = (step - barWidth) / 2f
        val corner = CornerRadius(3.dp.toPx())
        points.forEachIndexed { index, point ->
            val height = plotHeight * (point.totalQuantity / peak).toFloat()
            if (height > 0) {
                val topLeft = Offset((points.lastIndex - index) * step + gap, baseline - height)
                val barSize = Size(barWidth, height)
                drawRoundRect(
                    color = if (index == selected) status.healthyContent else surfaces.tile,
                    topLeft = topLeft,
                    size = barSize,
                    cornerRadius = corner,
                )
                if (index != selected) {
                    drawRoundRect(
                        color = surfaces.outline,
                        topLeft = topLeft,
                        size = barSize,
                        cornerRadius = corner,
                        style = Stroke(width = 1.dp.toPx()),
                    )
                }
            }
        }
        drawLine(colors.outlineVariant, Offset(0f, baseline), Offset(size.width, baseline), 1.dp.toPx())
        val averageY = baseline - plotHeight * (report.avgDailyOutflow / peak).toFloat()
        drawLine(
            color = colors.onSurfaceVariant,
            start = Offset(0f, averageY),
            end = Offset(size.width, averageY),
            strokeWidth = 1.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())),
        )
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(
            formatShiftDate(points.first().dateIso).substringAfter('/'),
            style = MaterialTheme.typography.labelSmall,
            color = colors.onSurfaceVariant,
        )
        Text(
            formatShiftDate(points.last().dateIso).substringAfter('/'),
            style = MaterialTheme.typography.labelSmall,
            color = colors.onSurfaceVariant,
        )
    }
}
