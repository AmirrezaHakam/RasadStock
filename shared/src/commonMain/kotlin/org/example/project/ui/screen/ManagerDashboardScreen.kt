package org.example.project.ui.screen

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.example.project.domain.model.Branch
import org.example.project.domain.model.CatalogItem
import org.example.project.domain.model.MovementType
import org.example.project.domain.model.ReorderSummaryItem
import org.example.project.domain.model.ShiftDispatchRecord
import org.example.project.domain.model.StockStatus
import org.example.project.domain.util.buildOrderCsv
import org.example.project.domain.util.buildOrderTextSummary
import org.example.project.domain.util.formatJalaliDateTime
import org.example.project.domain.util.formatQuantity
import org.example.project.domain.util.parsePositiveNumber
import org.example.project.domain.util.toPersianDigits
import org.example.project.platform.exportCsvFile
import org.example.project.theme.AppThemeTokens
import org.example.project.ui.components.AppIcons
import org.example.project.ui.components.AppTopBar
import org.example.project.ui.components.BranchSelector
import org.example.project.ui.components.InlineFeedbackBanner
import org.example.project.ui.components.RasadCard
import org.example.project.ui.components.RasadSegmentedSelector
import org.example.project.ui.components.StatusBadge
import org.example.project.ui.state.AdminInventoryActions
import org.example.project.ui.state.AdminInventoryState
import org.example.project.ui.state.StockStatusFilter

private val TableShape = RoundedCornerShape(14.dp)

private const val STOCK_COL_ITEM = 2.3f
private const val STOCK_COL_STATUS = 0.9f
private const val STOCK_COL_STOCK = 1.0f
private const val STOCK_COL_BURN = 1.0f
private const val STOCK_COL_DAYS = 1.6f
private const val STOCK_COL_ACTIONS = 1.2f

private const val ORDER_COL_ITEM = 2.2f
private const val ORDER_COL_STATUS = 0.9f
private const val ORDER_COL_STOCK = 1.0f
private const val ORDER_COL_BURN = 1.0f
private const val ORDER_COL_QUANTITY = 1.9f

private const val MAX_DAYS_SCALE = 30.0

@Composable
fun ManagerDashboardScreen(
    managerName: String,
    shiftFeed: @Composable () -> Unit,
    supervisorDirectory: @Composable () -> Unit,
    branches: List<Branch>,
    activeBranchId: String?,
    isBranchSwitching: Boolean,
    summary: List<ReorderSummaryItem>,
    dispatches: List<ShiftDispatchRecord>,
    statusFilter: StockStatusFilter,
    orderOverrides: Map<String, String>,
    isLoading: Boolean,
    isAdjusting: Boolean,
    admin: AdminInventoryState,
    adminActions: AdminInventoryActions,
    errorMessage: String?,
    successMessage: String?,
    onRefresh: () -> Unit,
    onLogout: () -> Unit,
    onBranchChange: (String) -> Unit,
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

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            AppTopBar(
                roleLabel = "مدیر شعبه",
                userName = managerName,
                isRefreshing = isLoading,
                onRefresh = onRefresh,
                onLogout = onLogout,
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentAlignment = Alignment.TopCenter,
        ) {
            val isCompact = maxWidth < 640.dp
            val isTableCompact = maxWidth < 840.dp
            val horizontal = if (isCompact) 16.dp else 24.dp

            Column(
                modifier = Modifier
                    .widthIn(max = 1280.dp)
                    .fillMaxSize(),
            ) {
                BranchSelector(
                    branches = branches,
                    activeBranchId = activeBranchId,
                    isSwitching = isBranchSwitching,
                    onSelect = onBranchChange,
                    modifier = Modifier.padding(horizontal = horizontal, vertical = 4.dp),
                )

                ManagerTabBar(
                    selectedTab = selectedTab,
                    isCompact = isCompact,
                    onSelect = { selectedTab = it },
                )

                val bannerMessage = errorMessage ?: successMessage
                if (bannerMessage != null) {
                    InlineFeedbackBanner(
                        message = bannerMessage,
                        isError = errorMessage != null,
                        onDismiss = onClearMessages,
                        modifier = Modifier.padding(start = horizontal, end = horizontal, bottom = 8.dp),
                    )
                }

                when (selectedTab) {
                    0 -> StockHealthTab(
                        summary = summary,
                        statusFilter = statusFilter,
                        isLoading = isLoading,
                        isAdjusting = isAdjusting,
                        isTableCompact = isTableCompact,
                        horizontal = horizontal,
                        onFilterChange = onFilterChange,
                        onSubmitAdjustment = onSubmitAdjustment,
                    )

                    1 -> {
                        var feed by rememberSaveable { mutableStateOf(DispatchFeedMode.CONSOLIDATED) }
                        RasadSegmentedSelector(
                            options = DispatchFeedMode.entries,
                            selected = feed,
                            label = { it.label },
                            onSelect = { feed = it },
                            modifier = Modifier.padding(horizontal = horizontal, vertical = 4.dp),
                        )
                        when (feed) {
                            DispatchFeedMode.CONSOLIDATED -> shiftFeed()
                            DispatchFeedMode.INDIVIDUAL -> DispatchFeedTab(dispatches, summary, isLoading, horizontal)
                        }
                    }

                    2 -> OrderTab(
                        summary = summary,
                        orderOverrides = orderOverrides,
                        isTableCompact = isTableCompact,
                        horizontal = horizontal,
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
                                    if (ok) "فایل CSV آماده شد." else "خروجی CSV ناموفق بود.",
                                )
                            }
                        },
                    )

                    else -> AdminInventoryTab(
                        supervisorDirectory = supervisorDirectory,
                        admin = admin,
                        actions = adminActions,
                        isCompact = isCompact,
                        horizontal = horizontal,
                    )
                }
            }
        }
    }
}

private enum class DispatchFeedMode(val label: String) {
    CONSOLIDATED("فهرست تجمیعی شیفت‌ها"),
    INDIVIDUAL("حواله‌های جداگانه"),
}

private data class ManagerTab(val label: String, val icon: ImageVector)

@Composable
private fun ManagerTabBar(
    selectedTab: Int,
    isCompact: Boolean,
    onSelect: (Int) -> Unit,
) {
    val tabs = listOf(
        ManagerTab("وضعیت موجودی", AppIcons.InventoryBox),
        ManagerTab("تاریخچه حواله‌ها", AppIcons.History),
        ManagerTab("سفارش دوهفته‌ای", AppIcons.OrderList),
        ManagerTab("مدیریت کالا", AppIcons.Tune),
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = if (isCompact) 16.dp else 24.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        tabs.forEachIndexed { index, tab ->
            val selected = selectedTab == index
            Surface(
                onClick = { onSelect(index) },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(10.dp),
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                contentColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                if (isCompact) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp, horizontal = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Icon(
                            imageVector = tab.icon,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp),
                        )
                        Text(
                            text = tab.label,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 10.dp, horizontal = 8.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = tab.icon,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = tab.label,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Tab 1: Stock Health Board
// ---------------------------------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StockHealthTab(
    summary: List<ReorderSummaryItem>,
    statusFilter: StockStatusFilter,
    isLoading: Boolean,
    isAdjusting: Boolean,
    isTableCompact: Boolean,
    horizontal: Dp,
    onFilterChange: (StockStatusFilter) -> Unit,
    onSubmitAdjustment: (itemId: String, rawDelta: String, type: MovementType, note: String?) -> Unit,
) {
    var adjustmentTarget by remember { mutableStateOf<ReorderSummaryItem?>(null) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    val counts = stockCounts(summary)
    val statusColors = AppThemeTokens.statusColors
    val trimmedQuery = searchQuery.trim()
    val filtered = summary
        .filter { item ->
            (statusFilter.status == null || item.stockStatus == statusFilter.status) &&
                (trimmedQuery.isBlank() || item.name.contains(trimmedQuery) || item.category.contains(trimmedQuery))
        }
        .sortedWith(
            compareBy<ReorderSummaryItem> { statusRank(it.stockStatus) }
                .thenBy { it.estDaysRemaining ?: Double.MAX_VALUE }
                .thenBy { it.name },
        )

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = horizontal),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 24.dp),
    ) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                KpiCard(
                    title = "بحرانی",
                    count = counts.first,
                    containerColor = statusColors.criticalContainer,
                    contentColor = statusColors.criticalContent,
                    selected = statusFilter.status == StockStatus.CRITICAL,
                    onClick = { onFilterChange(toggleFilter(statusFilter, StockStatus.CRITICAL)) },
                    modifier = Modifier.weight(1f),
                )
                KpiCard(
                    title = "کم",
                    count = counts.second,
                    containerColor = statusColors.lowContainer,
                    contentColor = statusColors.lowContent,
                    selected = statusFilter.status == StockStatus.LOW,
                    onClick = { onFilterChange(toggleFilter(statusFilter, StockStatus.LOW)) },
                    modifier = Modifier.weight(1f),
                )
                KpiCard(
                    title = "سالم",
                    count = counts.third,
                    containerColor = statusColors.healthyContainer,
                    contentColor = statusColors.healthyContent,
                    selected = statusFilter.status == StockStatus.HEALTHY,
                    onClick = { onFilterChange(toggleFilter(statusFilter, StockStatus.HEALTHY)) },
                    modifier = Modifier.weight(1f),
                )
            }
        }

        item {
            SearchBox(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = "جستجوی نام کالا یا دسته‌بندی...",
                modifier = Modifier.fillMaxWidth(),
            )
        }

        item {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StockStatusFilter.entries.forEach { filter ->
                    FilterPill(
                        label = filter.label,
                        selected = statusFilter == filter,
                        onClick = { onFilterChange(filter) },
                    )
                }
            }
        }

        if (isLoading && summary.isEmpty()) {
            items(3) {
                RasadCard(modifier = Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(0.55f).height(20.dp),
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                        ) {}
                        Surface(
                            modifier = Modifier.fillMaxWidth(0.85f).height(14.dp),
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                        ) {}
                    }
                }
            }
        } else if (filtered.isEmpty()) {
            item {
                RasadCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "کالایی مطابق فیلتر انتخاب‌شده یافت نشد.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        } else if (isTableCompact) {
            items(filtered, key = { it.itemId }) { item ->
                MobileStockCard(item = item, onAdjust = { adjustmentTarget = item })
            }
        } else {
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = TableShape,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        StockTableHeader()
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        filtered.forEachIndexed { index, item ->
                            StockTableRow(
                                item = item,
                                alternate = index % 2 == 1,
                                onAdjust = { adjustmentTarget = item },
                            )
                            if (index < filtered.lastIndex) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
                            }
                        }
                    }
                }
            }
        }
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

private fun toggleFilter(current: StockStatusFilter, status: StockStatus): StockStatusFilter {
    return if (current.status == status) {
        StockStatusFilter.ALL
    } else {
        StockStatusFilter.entries.first { it.status == status }
    }
}

@Composable
private fun KpiCard(
    title: String,
    count: Int,
    containerColor: Color,
    contentColor: Color,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = containerColor,
        contentColor = contentColor,
        border = BorderStroke(
            width = if (selected) 2.dp else 1.dp,
            color = if (selected) contentColor else MaterialTheme.colorScheme.outlineVariant,
        ),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .background(contentColor),
            )
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                Text(
                    text = toPersianDigits(count.toString()),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = contentColor,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium,
                    color = contentColor,
                )
            }
        }
    }
}

@Composable
private fun FilterPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(999.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        contentColor = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.outlineVariant,
        ),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
        )
    }
}

@Composable
private fun SearchBox(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        placeholder = {
            Text(
                text = placeholder,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        leadingIcon = {
            Icon(
                imageVector = AppIcons.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        },
        trailingIcon = {
            if (value.isNotEmpty()) {
                IconButton(onClick = { onValueChange("") }) {
                    Icon(
                        imageVector = AppIcons.Close,
                        contentDescription = "پاک کردن جستجو",
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        },
        singleLine = true,
        shape = RoundedCornerShape(12.dp),
        colors = OutlinedTextFieldDefaults.colors(
            unfocusedContainerColor = MaterialTheme.colorScheme.surface,
            focusedContainerColor = MaterialTheme.colorScheme.surface,
            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
            focusedBorderColor = MaterialTheme.colorScheme.primary,
        ),
        modifier = modifier,
    )
}

@Composable
private fun RowScope.TableCell(
    weight: Float,
    alignment: Alignment = Alignment.CenterStart,
    content: @Composable () -> Unit,
) {
    Box(modifier = Modifier.weight(weight), contentAlignment = alignment) {
        content()
    }
}

@Composable
private fun StockTableHeader() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HeaderCell("کالا", STOCK_COL_ITEM)
        HeaderCell("وضعیت", STOCK_COL_STATUS)
        HeaderCell("موجودی", STOCK_COL_STOCK)
        HeaderCell("مصرف روزانه", STOCK_COL_BURN)
        HeaderCell("روز باقی‌مانده", STOCK_COL_DAYS)
        HeaderCell("عملیات", STOCK_COL_ACTIONS)
    }
}

@Composable
private fun RowScope.HeaderCell(label: String, weight: Float) {
    Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(weight),
    )
}

@Composable
private fun StockTableRow(
    item: ReorderSummaryItem,
    alternate: Boolean,
    onAdjust: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                if (alternate) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                else MaterialTheme.colorScheme.surface,
            )
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TableCell(STOCK_COL_ITEM) {
            Column {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = item.category,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        TableCell(STOCK_COL_STATUS) {
            StatusBadge(status = item.stockStatus)
        }
        TableCell(STOCK_COL_STOCK) {
            Text(
                text = "${toPersianDigits(formatQuantity(item.currentStock))} ${item.baseUnit}",
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        TableCell(STOCK_COL_BURN) {
            Text(
                text = toPersianDigits(formatQuantity(item.avgDailyBurn)),
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        TableCell(STOCK_COL_DAYS) {
            StockDaysBar(days = item.estDaysRemaining, status = item.stockStatus)
        }
        TableCell(STOCK_COL_ACTIONS) {
            OutlinedButton(
                onClick = onAdjust,
                shape = RoundedCornerShape(9.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
            ) {
                Icon(
                    imageVector = AppIcons.Tune,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                )
                Spacer(Modifier.width(5.dp))
                Text("شارژ / تعدیل", style = MaterialTheme.typography.labelSmall, maxLines = 1)
            }
        }
    }
}

@Composable
private fun StockDaysBar(
    days: Double?,
    status: StockStatus,
    modifier: Modifier = Modifier,
) {
    val statusColors = AppThemeTokens.statusColors
    val barColor = when (status) {
        StockStatus.CRITICAL -> statusColors.criticalContent
        StockStatus.LOW -> statusColors.lowContent
        StockStatus.HEALTHY -> statusColors.healthyContent
    }
    val fraction = if (days == null) 0f else (days / MAX_DAYS_SCALE).coerceIn(0.03, 1.0).toFloat()

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .height(6.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(MaterialTheme.colorScheme.outlineVariant),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(999.dp))
                    .background(barColor),
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = days?.let { "${toPersianDigits(formatQuantity(it))} روز" } ?: "—",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

@Composable
private fun MobileStockCard(item: ReorderSummaryItem, onAdjust: () -> Unit) {
    RasadCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = item.category,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(8.dp))
            StatusBadge(status = item.stockStatus)
        }

        Spacer(Modifier.height(12.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            MetricBlock(
                label = "موجودی",
                value = "${toPersianDigits(formatQuantity(item.currentStock))} ${item.baseUnit}",
                modifier = Modifier.weight(1f),
            )
            MetricBlock(
                label = "مصرف روزانه",
                value = toPersianDigits(formatQuantity(item.avgDailyBurn)),
                modifier = Modifier.weight(1f),
            )
            MetricBlock(
                label = "روز باقی‌مانده",
                value = item.estDaysRemaining?.let { toPersianDigits(formatQuantity(it)) } ?: "—",
                modifier = Modifier.weight(1f),
            )
        }

        Spacer(Modifier.height(10.dp))

        StockDaysBar(
            days = item.estDaysRemaining,
            status = item.stockStatus,
            modifier = Modifier.fillMaxWidth(),
        )

        Spacer(Modifier.height(10.dp))

        OutlinedButton(
            onClick = onAdjust,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(
                imageVector = AppIcons.Tune,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text("شارژ / تعدیل", style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun MetricBlock(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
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

    val parsed = parsePositiveNumber(rawValue)
    val showError = rawValue.isNotBlank() && parsed == null

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(18.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("شارژ / تعدیل موجودی", style = MaterialTheme.typography.titleMedium)
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AdjustmentTypeChip(
                        label = "شارژ انبار",
                        icon = AppIcons.Add,
                        selected = type == MovementType.RESTOCK,
                        onClick = { type = MovementType.RESTOCK },
                        modifier = Modifier.weight(1f),
                    )
                    AdjustmentTypeChip(
                        label = "تعدیل شمارش",
                        icon = AppIcons.Tune,
                        selected = type == MovementType.AUDIT,
                        onClick = { type = MovementType.AUDIT },
                        modifier = Modifier.weight(1f),
                    )
                }

                Text(
                    text = "موجودی فعلی: ${toPersianDigits(formatQuantity(item.currentStock))} ${item.baseUnit}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                OutlinedTextField(
                    value = rawValue,
                    onValueChange = { rawValue = it },
                    label = { Text(if (type == MovementType.RESTOCK) "مقدار شارژ" else "مقدار شمارش‌شده") },
                    suffix = {
                        Text(
                            text = item.baseUnit,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    isError = showError,
                    supportingText = if (showError) {
                        {
                            Text(
                                text = "مقدار وارد شده معتبر نیست.",
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    } else {
                        null
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = RoundedCornerShape(10.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                        focusedContainerColor = MaterialTheme.colorScheme.surface,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )

                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("یادداشت (اختیاری)") },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                        focusedContainerColor = MaterialTheme.colorScheme.surface,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSubmit(rawValue, type, note.ifBlank { null }) },
                enabled = !isSubmitting && parsed != null,
                shape = RoundedCornerShape(10.dp),
            ) {
                if (isSubmitting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text("ثبت")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("انصراف")
            }
        },
    )
}

@Composable
private fun AdjustmentTypeChip(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        contentColor = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.outlineVariant,
        ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Tab 2: Dispatch Feed
// ---------------------------------------------------------------------------------------------

@Composable
private fun DispatchFeedTab(
    dispatches: List<ShiftDispatchRecord>,
    summary: List<ReorderSummaryItem>,
    isLoading: Boolean,
    horizontal: Dp,
) {
    val unitByItem = remember(summary) { summary.associate { it.itemId to it.baseUnit } }
    val sorted = remember(dispatches) {
        dispatches.sortedWith(compareByDescending<ShiftDispatchRecord> { it.submittedAtIso.orEmpty() })
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = horizontal),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 24.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "تاریخچه حواله‌های شیفت",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ) {
                    Text(
                        text = "${toPersianDigits(sorted.size.toString())} حواله",
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
        }

        if (isLoading && sorted.isEmpty()) {
            items(3) {
                RasadCard(modifier = Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(0.6f).height(20.dp),
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                        ) {}
                        Surface(
                            modifier = Modifier.fillMaxWidth(0.85f).height(14.dp),
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                        ) {}
                    }
                }
            }
        }

        if (sorted.isEmpty() && !isLoading) {
            item {
                RasadCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = AppIcons.History,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(28.dp),
                        )
                        Text(
                            text = "هنوز حواله‌ای ثبت نشده است.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        items(sorted, key = { it.id }) { dispatch ->
            DispatchFeedCard(dispatch = dispatch, unitByItem = unitByItem)
        }
    }
}

@Composable
private fun DispatchFeedCard(
    dispatch: ShiftDispatchRecord,
    unitByItem: Map<String, String>,
) {
    var expanded by rememberSaveable(dispatch.id) { mutableStateOf(false) }
    val lineCount = dispatch.lines.size

    RasadCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FlowRow(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.primary,
                ) {
                    Text(
                        text = dispatch.shiftLabel,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
                if (dispatch.isDelayed) DelayedEntryBadge()
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            imageVector = AppIcons.History,
                            contentDescription = null,
                            modifier = Modifier.size(12.dp),
                        )
                        Text(
                            text = formatJalaliDateTime(dispatch.submittedAtIso).ifBlank { "بدون تاریخ" },
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = AppIcons.Person,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    text = dispatch.submittedByName.ifBlank { "ثبت‌کننده نامشخص" },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = "${toPersianDigits(lineCount.toString())} قلم کالا",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (!dispatch.note.isNullOrBlank()) {
            Spacer(Modifier.height(8.dp))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
            ) {
                Text(
                    text = "یادداشت: ${dispatch.note}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                )
            }
        }

        Spacer(Modifier.height(4.dp))

        TextButton(
            onClick = { expanded = !expanded },
            shape = RoundedCornerShape(8.dp),
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
        ) {
            Text(
                text = if (expanded) "بستن اقلام" else "نمایش اقلام",
                style = MaterialTheme.typography.labelMedium,
            )
            Spacer(Modifier.width(4.dp))
            Icon(
                imageVector = if (expanded) AppIcons.ChevronUp else AppIcons.ChevronDown,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
            )
        }

        if (expanded) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(Modifier.height(4.dp))
            dispatch.lines.forEachIndexed { index, line ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = line.itemName.ifBlank { line.itemId },
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (!line.note.isNullOrBlank()) {
                            Text(
                                text = line.note,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "${toPersianDigits(formatQuantity(kotlin.math.abs(line.deltaBase)))} ${unitByItem[line.itemId].orEmpty()}",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                    )
                }
                if (index < dispatch.lines.lastIndex) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Tab 3: Bi-Weekly Order Generator
// ---------------------------------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OrderTab(
    summary: List<ReorderSummaryItem>,
    orderOverrides: Map<String, String>,
    isTableCompact: Boolean,
    horizontal: Dp,
    onOrderOverrideChange: (String, String) -> Unit,
    onOrderOverrideReset: (String) -> Unit,
    onCopy: () -> Unit,
    onExportCsv: () -> Unit,
) {
    val rows = summaryWithOverrides(summary, orderOverrides)
    val needsRestock = rows.count { it.stockStatus != StockStatus.HEALTHY }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = horizontal),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 24.dp),
    ) {
        item {
            RasadCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "سفارش دوهفته‌ای",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "${toPersianDigits(needsRestock.toString())} قلم نیازمند تأمین",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = onCopy,
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Icon(
                            imageVector = AppIcons.ContentCopy,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("کپی متن سفارش", style = MaterialTheme.typography.labelLarge)
                    }
                    Button(
                        onClick = onExportCsv,
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Icon(
                            imageVector = AppIcons.Download,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("دانلود اکسل (CSV)", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }

        if (rows.isEmpty()) {
            item {
                RasadCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "کالایی برای سفارش وجود ندارد.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        } else if (isTableCompact) {
            items(rows, key = { it.itemId }) { item ->
                MobileOrderCard(
                    item = item,
                    override = orderOverrides[item.itemId].orEmpty(),
                    onOverrideChange = { onOrderOverrideChange(item.itemId, it) },
                    onReset = { onOrderOverrideReset(item.itemId) },
                )
            }
        } else {
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = TableShape,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            HeaderCell("کالا", ORDER_COL_ITEM)
                            HeaderCell("وضعیت", ORDER_COL_STATUS)
                            HeaderCell("موجودی", ORDER_COL_STOCK)
                            HeaderCell("مصرف ۱۴ روزه", ORDER_COL_BURN)
                            HeaderCell("مقدار سفارش", ORDER_COL_QUANTITY)
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        rows.forEachIndexed { index, item ->
                            OrderTableRow(
                                item = item,
                                override = orderOverrides[item.itemId].orEmpty(),
                                alternate = index % 2 == 1,
                                onOverrideChange = { onOrderOverrideChange(item.itemId, it) },
                                onReset = { onOrderOverrideReset(item.itemId) },
                            )
                            if (index < rows.lastIndex) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OrderTableRow(
    item: ReorderSummaryItem,
    override: String,
    alternate: Boolean,
    onOverrideChange: (String) -> Unit,
    onReset: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                if (alternate) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                else MaterialTheme.colorScheme.surface,
            )
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        TableCell(ORDER_COL_ITEM) {
            Column {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = item.category,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        TableCell(ORDER_COL_STATUS) {
            StatusBadge(status = item.stockStatus)
        }
        TableCell(ORDER_COL_STOCK) {
            Text(
                text = "${toPersianDigits(formatQuantity(item.currentStock))} ${item.baseUnit}",
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        TableCell(ORDER_COL_BURN) {
            Text(
                text = toPersianDigits(formatQuantity(item.avgDailyBurn)),
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Box(modifier = Modifier.weight(ORDER_COL_QUANTITY), contentAlignment = Alignment.CenterStart) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                OutlinedTextField(
                    value = override,
                    onValueChange = onOverrideChange,
                    placeholder = {
                        Text(
                            text = toPersianDigits(formatQuantity(item.suggestedBiweeklyOrder)),
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                        )
                    },
                    suffix = {
                        Text(
                            text = item.baseUnit,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodySmall,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = RoundedCornerShape(9.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                        focusedContainerColor = MaterialTheme.colorScheme.surface,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                    ),
                    modifier = Modifier.weight(1f),
                )
                ResetOrderButton(enabled = override.isNotBlank(), onReset = onReset)
            }
        }
    }
}

@Composable
private fun MobileOrderCard(
    item: ReorderSummaryItem,
    override: String,
    onOverrideChange: (String) -> Unit,
    onReset: () -> Unit,
) {
    RasadCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = item.category,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(8.dp))
            StatusBadge(status = item.stockStatus)
        }

        Spacer(Modifier.height(10.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            MetricBlock(
                label = "موجودی فعلی",
                value = "${toPersianDigits(formatQuantity(item.currentStock))} ${item.baseUnit}",
                modifier = Modifier.weight(1f),
            )
            MetricBlock(
                label = "مصرف ۱۴ روزه",
                value = toPersianDigits(formatQuantity(item.avgDailyBurn)),
                modifier = Modifier.weight(1f),
            )
            MetricBlock(
                label = "پیشنهاد سیستم",
                value = toPersianDigits(formatQuantity(item.suggestedBiweeklyOrder)),
                modifier = Modifier.weight(1f),
            )
        }

        Spacer(Modifier.height(10.dp))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            OutlinedTextField(
                value = override,
                onValueChange = onOverrideChange,
                label = { Text("مقدار سفارش") },
                placeholder = {
                    Text(
                        text = toPersianDigits(formatQuantity(item.suggestedBiweeklyOrder)),
                        style = MaterialTheme.typography.bodySmall,
                    )
                },
                suffix = {
                    Text(
                        text = item.baseUnit,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                shape = RoundedCornerShape(10.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                ),
                modifier = Modifier.weight(1f),
            )
            ResetOrderButton(enabled = override.isNotBlank(), onReset = onReset)
        }
    }
}

@Composable
private fun ResetOrderButton(enabled: Boolean, onReset: () -> Unit) {
    IconButton(
        onClick = onReset,
        enabled = enabled,
    ) {
        Icon(
            imageVector = AppIcons.Undo,
            contentDescription = "بازنشانی به مقدار پیشنهادی",
            tint = if (enabled) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
            },
            modifier = Modifier.size(18.dp),
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Shared helpers
// ---------------------------------------------------------------------------------------------

private fun summaryWithOverrides(
    summary: List<ReorderSummaryItem>,
    overrides: Map<String, String>,
): List<ReorderSummaryItem> {
    return summary.sortedWith(compareBy<ReorderSummaryItem> { statusRank(it.stockStatus) }.thenBy { it.name }).map { item ->
        val parsed = parsePositiveNumber(overrides[item.itemId].orEmpty())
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
