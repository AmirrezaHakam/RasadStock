package org.example.project.ui.screen

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import org.example.project.domain.model.ItemOutflowReport
import org.example.project.domain.model.ReorderSummaryItem
import org.example.project.domain.util.formatQuantity
import org.example.project.domain.util.formatShiftDate
import org.example.project.domain.util.toPersianDigits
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

    Dialog(onDismissRequest = onClose) {
        RasadCard(Modifier.widthIn(max = 560.dp).fillMaxWidth()) {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("نمودار خروج کالا", style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(item.name, style = MaterialTheme.typography.titleLarge)
                    }
                    IconButton(onClick = onClose) { Icon(AppIcons.Close, "بستن نمودار") }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.surfaceVariant) {
                        Text(item.category, Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.labelMedium)
                    }
                    StatusBadge(item.stockStatus)
                }
                RasadSegmentedSelector(listOf(7, 14, 30), days, { "${toPersianDigits(it.toString())} روز" }, { days = it })
                val loaded = result
                when {
                    loaded == null -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        val tone = MaterialTheme.colorScheme.surfaceVariant
                        val shape = RoundedCornerShape(10.dp)
                        Spacer(Modifier.fillMaxWidth(0.55f).height(18.dp).background(tone, shape))
                        Spacer(Modifier.fillMaxWidth(0.85f).height(28.dp).background(tone, shape))
                        Spacer(Modifier.fillMaxWidth().height(124.dp).background(tone, shape))
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                    loaded.isFailure -> Column {
                        Text("دریافت آمار خروج کالا ممکن نشد.")
                        TextButton(onClick = { attempt++ }) { Text("تلاش دوباره") }
                    }
                    else -> OutflowDetails(item, loaded.getOrThrow())
                }
            }
        }
    }
}

@Composable
private fun OutflowDetails(item: ReorderSummaryItem, report: ItemOutflowReport) {
    fun amount(value: Double) = "${quantity(value)} ${item.baseUnit}"
    val peak = report.peakPoint
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        OutflowMetric("مجموع خروج", amount(report.totalOutflow), Modifier.weight(1f))
        OutflowMetric("میانگین روزانه", amount(report.avgDailyOutflow), Modifier.weight(1f))
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        OutflowMetric("بیشترین مصرف", peak?.let { "${amount(it.totalQuantity)} • ${formatShiftDate(it.dateIso).substringAfter('/')}" }
            ?: "—", Modifier.weight(1f))
        val daysRemaining = item.estDaysRemaining?.let { "${quantity(it)} روز" } ?: "— روز"
        OutflowMetric("موجودی فعلی", "${amount(item.currentStock)} • $daysRemaining", Modifier.weight(1f))
    }
    HorizontalDivider()
    if (peak == null) {
        Text("در این بازه زمانی خروجی ثبت نشده است.", Modifier.padding(vertical = 14.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }

    var selected by remember(report) { mutableIntStateOf(report.points.indexOf(peak)) }
    val point = report.points[selected]
    Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(12.dp)) {
        Column(Modifier.fillMaxWidth().padding(10.dp)) {
            Text("${formatShiftDate(point.dateIso)} • ${amount(point.totalQuantity)}", fontWeight = FontWeight.Bold)
            Text("صبح: ${quantity(point.morningQuantity)} • شب: ${quantity(point.nightQuantity)}",
                style = MaterialTheme.typography.bodySmall)
        }
    }
    OutflowChart(report, selected) { selected = it }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = { selected-- }, enabled = selected > 0) { Text("روز قبل") }
        Text("خط‌چین: میانگین روزانه", style = MaterialTheme.typography.labelSmall)
        TextButton(onClick = { selected++ }, enabled = selected < report.points.lastIndex) { Text("روز بعد") }
    }
    val morningShare = (report.morningTotal / report.totalOutflow).toFloat().coerceIn(0f, 1f)
    val morningPercent = (morningShare * 100).roundToInt()
    Box(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(50))
        .background(MaterialTheme.colorScheme.secondaryContainer)) {
        Spacer(Modifier.fillMaxWidth(morningShare).fillMaxHeight().background(MaterialTheme.colorScheme.primary))
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("شیفت صبح: ${amount(report.morningTotal)} (${toPersianDigits(morningPercent.toString())}٪)",
            style = MaterialTheme.typography.bodySmall)
        Text("شیفت شب: ${amount(report.nightTotal)} (${toPersianDigits((100 - morningPercent).toString())}٪)",
            style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun OutflowMetric(label: String, value: String, modifier: Modifier) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun OutflowChart(report: ItemOutflowReport, selected: Int, onSelect: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val points = report.points
    val select by rememberUpdatedState(onSelect)
    val peak = report.peakPoint?.totalQuantity ?: return
    Canvas(Modifier.fillMaxWidth().height(124.dp).pointerInput(points) {
        detectTapGestures { tap ->
            val column = (tap.x / size.width * points.size).toInt().coerceIn(points.indices)
            select(points.lastIndex - column)
        }
    }) {
        val step = size.width / points.size
        val baseline = size.height - 2.dp.toPx()
        val plotHeight = baseline - 4.dp.toPx()
        points.forEachIndexed { index, point ->
            val height = plotHeight * (point.totalQuantity / peak).toFloat()
            val x = (points.lastIndex - index + 0.15f) * step
            if (height > 0) drawRoundRect(
                color = if (index == selected) colors.secondary else colors.primary,
                topLeft = Offset(x, baseline - height),
                size = Size(step * 0.7f, height),
                cornerRadius = CornerRadius(3.dp.toPx()),
            )
        }
        drawLine(colors.outlineVariant, Offset(0f, baseline), Offset(size.width, baseline), 1.dp.toPx())
        val averageY = baseline - plotHeight * (report.avgDailyOutflow / peak).toFloat()
        drawLine(colors.onSurfaceVariant, Offset(0f, averageY), Offset(size.width, averageY), 1.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())))
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(formatShiftDate(points.first().dateIso).substringAfter('/'), style = MaterialTheme.typography.labelSmall)
        Text(formatShiftDate(points.last().dateIso).substringAfter('/'), style = MaterialTheme.typography.labelSmall)
    }
}
