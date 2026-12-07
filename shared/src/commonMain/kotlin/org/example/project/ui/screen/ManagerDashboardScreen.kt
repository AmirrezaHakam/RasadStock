package org.example.project.ui.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.example.project.domain.model.MovementType
import org.example.project.domain.model.ReorderSummaryItem
import org.example.project.domain.model.ShiftDispatchRecord
import org.example.project.domain.model.StockStatus
import org.example.project.domain.util.buildOrderCsv
import org.example.project.domain.util.buildOrderTextSummary
import org.example.project.domain.util.formatJalaliDateTime
import org.example.project.domain.util.formatQuantity
import org.example.project.domain.util.toPersianDigits
import org.example.project.platform.exportCsvFile
import org.example.project.theme.AppThemeTokens
import org.example.project.ui.state.StockStatusFilter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ManagerDashboardScreen(
    managerName: String,
    summary: List<ReorderSummaryItem>,
    dispatches: List<ShiftDispatchRecord>,
    statusFilter: StockStatusFilter,
    orderOverrides: Map<String, String>,
    isLoading: Boolean,
    isAdjusting: Boolean,
    errorMessage: String?,
    successMessage: String?,
    onRefresh: () -> Unit,
    onLogout: () -> Unit,
    onFilterChange: (StockStatusFilter) -> Unit,
    onOrderOverrideChange: (String, String) -> Unit,
    onOrderOverrideReset: (String) -> Unit,
    onSubmitAdjustment: (itemId: String, rawDelta: String, type: MovementType, note: String?) -> Unit,
    onClearMessages: () -> Unit,
) {
    var selectedTab by rememberSaveable { mutableStateOf(0) }
    val snackbarHostState = remember { SnackbarHostState() }
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val tabs = listOf("وضعیت موجودی", "تاریخچه حواله‌ها", "سفارش دوهفته‌ای")

    LaunchedEffect(errorMessage, successMessage) {
        val message = errorMessage ?: successMessage
        if (message != null) {
            snackbarHostState.showSnackbar(message)
            onClearMessages()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("داشبورد مدیر شعبه") },
                actions = {
                    Text(managerName, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 8.dp))
                    TextButton(onClick = onRefresh) { Text("به‌روزرسانی") }
                    TextButton(onClick = onLogout) { Text("خروج") }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            TabRow(selectedTabIndex = selectedTab) {
                tabs.forEachIndexed { index, title ->
                    Tab(selected = selectedTab == index, onClick = { selectedTab = index }, text = { Text(title) })
                }
            }
            when (selectedTab) {
                0 -> StockHealthTab(
                    summary = summary,
                    statusFilter = statusFilter,
                    isLoading = isLoading,
                    isAdjusting = isAdjusting,
                    onFilterChange = onFilterChange,
                    onSubmitAdjustment = onSubmitAdjustment,
                )
                1 -> DispatchHistoryTab(dispatches = dispatches, isLoading = isLoading)
                2 -> OrderTab(
                    summary = summary,
                    orderOverrides = orderOverrides,
                    onOrderOverrideChange = onOrderOverrideChange,
                    onOrderOverrideReset = onOrderOverrideReset,
                    onCopy = {
                        val rows = summaryWithOverrides(summary, orderOverrides)
                        clipboard.setText(AnnotatedString(buildOrderTextSummary(rows)))
                        scope.launch { snackbarHostState.showSnackbar("متن سفارش کپی شد.") }
                    },
                    onExportCsv = {
                        val rows = summaryWithOverrides(summary, orderOverrides)
                        val ok = exportCsvFile("velenjak-order.csv", buildOrderCsv(rows))
                        scope.launch {
                            snackbarHostState.showSnackbar(
                                if (ok) "فایل CSV آماده شد." else "خروجی CSV ناموفق بود."
                            )
                        }
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StockHealthTab(
    summary: List<ReorderSummaryItem>,
    statusFilter: StockStatusFilter,
    isLoading: Boolean,
    isAdjusting: Boolean,
    onFilterChange: (StockStatusFilter) -> Unit,
    onSubmitAdjustment: (itemId: String, rawDelta: String, type: MovementType, note: String?) -> Unit,
) {
    var adjustmentTarget by remember { mutableStateOf<ReorderSummaryItem?>(null) }
    val counts = stockCounts(summary)
    val statusColors = AppThemeTokens.statusColors
    val filtered = when (statusFilter.status) {
        null -> summary
        else -> summary.filter { it.stockStatus == statusFilter.status }
    }.sortedWith(compareBy<ReorderSummaryItem> { statusRank(it.stockStatus) }.thenBy { it.estDaysRemaining ?: Double.MAX_VALUE }.thenBy { it.name })

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { Spacer(Modifier.height(8.dp)) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                KpiCard("بحرانی", counts.first, Modifier.weight(1f), statusColors.criticalContainer, statusColors.criticalContent)
                KpiCard("کم", counts.second, Modifier.weight(1f), statusColors.lowContainer, statusColors.lowContent)
                KpiCard("سالم", counts.third, Modifier.weight(1f), statusColors.healthyContainer, statusColors.healthyContent)
            }
        }
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StockStatusFilter.entries.forEach { filter ->
                    FilterChip(
                        selected = statusFilter == filter,
                        onClick = { onFilterChange(filter) },
                        label = { Text(filter.label) },
                    )
                }
            }
        }
        if (isLoading) {
            item { Text("در حال بارگذاری...", modifier = Modifier.padding(8.dp)) }
        }
        items(filtered, key = { it.itemId }) { item ->
            StockItemCard(item = item, onAdjust = { adjustmentTarget = item })
        }
        item { Spacer(Modifier.height(24.dp)) }
    }

    val target = adjustmentTarget
    if (target != null) {
        AdjustmentDialog(
            item = target,
            isSubmitting = isAdjusting,
            onDismiss = { adjustmentTarget = null },
            onSubmit = { rawDelta, type, note ->
                onSubmitAdjustment(target.itemId, rawDelta, type, note)
                adjustmentTarget = null
            },
        )
    }
}

@Composable
private fun KpiCard(
    title: String,
    count: Int,
    modifier: Modifier = Modifier,
    containerColor: androidx.compose.ui.graphics.Color,
    contentColor: androidx.compose.ui.graphics.Color,
) {
    Card(modifier = modifier, colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = containerColor, contentColor = contentColor)) {
        Column(modifier = Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(toPersianDigits(count.toString()), style = MaterialTheme.typography.headlineMedium)
            Text(title, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun StockItemCard(item: ReorderSummaryItem, onAdjust: () -> Unit) {
    val statusColors = AppThemeTokens.statusColors
    val statusColor = when (item.stockStatus) {
        StockStatus.CRITICAL -> statusColors.criticalContent
        StockStatus.LOW -> statusColors.lowContent
        StockStatus.HEALTHY -> statusColors.healthyContent
    }
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(item.name, style = MaterialTheme.typography.titleMedium)
                    Text(item.category, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(statusLabel(item.stockStatus), color = statusColor, style = MaterialTheme.typography.labelLarge)
            }
            Text("موجودی فعلی: ${toPersianDigits(formatQuantity(item.currentStock))} ${item.baseUnit}")
            Text("مصرف روزانه (۱۴ روز): ${toPersianDigits(formatQuantity(item.avgDailyBurn))} ${item.baseUnit}")
            val days = item.estDaysRemaining?.let { toPersianDigits(formatQuantity(it)) } ?: "-"
            Text("روزهای باقی‌مانده: $days")
            OutlinedButton(onClick = onAdjust) { Text("شارژ / تعدیل") }
        }
    }
}

@Composable
private fun AdjustmentDialog(
    item: ReorderSummaryItem,
    isSubmitting: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (rawDelta: String, type: MovementType, note: String?) -> Unit,
) {
    var rawValue by rememberSaveable(item.itemId) { mutableStateOf("") }
    var note by rememberSaveable(item.itemId + "_note") { mutableStateOf("") }
    var type by rememberSaveable(item.itemId + "_type") { mutableStateOf(MovementType.RESTOCK) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("شارژ / تعدیل موجودی") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(item.name, style = MaterialTheme.typography.bodyLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = type == MovementType.RESTOCK, onClick = { type = MovementType.RESTOCK }, label = { Text("ورود/شارژ") })
                    FilterChip(selected = type == MovementType.AUDIT, onClick = { type = MovementType.AUDIT }, label = { Text("کسر/تعدیل") })
                }
                OutlinedTextField(
                    value = rawValue,
                    onValueChange = { rawValue = it },
                    label = { Text("مقدار (${item.baseUnit})") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("یادداشت (اختیاری)") },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(onClick = { onSubmit(rawValue, type, note.ifBlank { null }) }, enabled = !isSubmitting && rawValue.isNotBlank()) {
                Text("ثبت")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("انصراف") } },
    )
}

@Composable
private fun DispatchHistoryTab(dispatches: List<ShiftDispatchRecord>, isLoading: Boolean) {
    LazyColumn(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Spacer(Modifier.height(8.dp)) }
        if (isLoading) item { Text("در حال بارگذاری...") }
        if (!isLoading && dispatches.isEmpty()) item { Text("حواله‌ای ثبت نشده است.") }
        items(dispatches, key = { it.id }) { dispatch -> DispatchCard(dispatch) }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun DispatchCard(dispatch: ShiftDispatchRecord) {
    var expanded by rememberSaveable(dispatch.id) { mutableStateOf(false) }
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(dispatch.shiftLabel, style = MaterialTheme.typography.titleMedium)
            Text(formatJalaliDateTime(dispatch.submittedAtIso), style = MaterialTheme.typography.bodySmall)
            Text("ثبت‌کننده: ${dispatch.submittedByName.ifBlank { "-" }}", style = MaterialTheme.typography.bodySmall)
            if (!dispatch.note.isNullOrBlank()) {
                Text("یادداشت: ${dispatch.note}", style = MaterialTheme.typography.bodySmall)
            }
            TextButton(onClick = { expanded = !expanded }) {
                Text(if (expanded) "بستن اقلام" else "نمایش اقلام (${toPersianDigits(dispatch.lines.size.toString())})")
            }
            if (expanded) {
                dispatch.lines.forEach { line ->
                    val qty = toPersianDigits(formatQuantity(kotlin.math.abs(line.deltaBase)))
                    Text("• ${line.itemName.ifBlank { line.itemId }}: $qty", style = MaterialTheme.typography.bodySmall)
                    if (!line.note.isNullOrBlank()) {
                        Text("  ${line.note}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OrderTab(
    summary: List<ReorderSummaryItem>,
    orderOverrides: Map<String, String>,
    onOrderOverrideChange: (String, String) -> Unit,
    onOrderOverrideReset: (String) -> Unit,
    onCopy: () -> Unit,
    onExportCsv: () -> Unit,
) {
    val rows = summaryWithOverrides(summary, orderOverrides)
    LazyColumn(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Spacer(Modifier.height(8.dp)) }
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onCopy) { Text("کپی متن سفارش") }
                OutlinedButton(onClick = onExportCsv) { Text("خروجی اکسل (CSV)") }
            }
        }
        items(rows, key = { it.itemId }) { item ->
            val override = orderOverrides[item.itemId] ?: ""
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(item.name, style = MaterialTheme.typography.titleMedium)
                    Text("پیشنهاد سیستم: ${toPersianDigits(formatQuantity(item.suggestedBiweeklyOrder))} ${item.baseUnit}", style = MaterialTheme.typography.bodySmall)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = override,
                            onValueChange = { onOrderOverrideChange(item.itemId, it) },
                            label = { Text("مقدار سفارش (${item.baseUnit})") },
                            placeholder = { Text(toPersianDigits(formatQuantity(item.suggestedBiweeklyOrder))) },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(8.dp))
                        TextButton(onClick = { onOrderOverrideReset(item.itemId) }) { Text("بازنشانی") }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

private fun summaryWithOverrides(
    summary: List<ReorderSummaryItem>,
    overrides: Map<String, String>,
): List<ReorderSummaryItem> {
    return summary.sortedWith(compareBy<ReorderSummaryItem> { statusRank(it.stockStatus) }.thenBy { it.name }).map { item ->
        val parsed = org.example.project.domain.util.parsePositiveNumber(overrides[item.itemId].orEmpty())
        if (parsed == null) item else item.copy(suggestedBiweeklyOrder = parsed)
    }
}

private fun stockCounts(items: List<ReorderSummaryItem>): Triple<Int, Int, Int> {
    val critical = items.count { it.stockStatus == StockStatus.CRITICAL }
    val low = items.count { it.stockStatus == StockStatus.LOW }
    val healthy = items.count { it.stockStatus == StockStatus.HEALTHY }
    return Triple(critical, low, healthy)
}

private fun statusRank(status: StockStatus): Int = when (status) {
    StockStatus.CRITICAL -> 0
    StockStatus.LOW -> 1
    StockStatus.HEALTHY -> 2
}

private fun statusLabel(status: StockStatus): String = when (status) {
    StockStatus.CRITICAL -> "بحرانی"
    StockStatus.LOW -> "کم"
    StockStatus.HEALTHY -> "سالم"
}
