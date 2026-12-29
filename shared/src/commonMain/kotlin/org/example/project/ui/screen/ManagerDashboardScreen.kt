package org.example.project.ui.screen

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.example.project.domain.model.ItemOutflowReport
import org.example.project.domain.model.Branch
import org.example.project.domain.model.CatalogItem
import org.example.project.domain.model.MovementType
import org.example.project.domain.model.ReorderSummaryItem
import org.example.project.domain.model.StockStatus
import org.example.project.domain.model.toPersianLabel
import org.example.project.domain.util.buildOrderCsv
import org.example.project.domain.util.buildOrderTextSummary
import org.example.project.domain.util.formatQuantity
import org.example.project.domain.util.normalizeSearchText
import org.example.project.domain.util.parsePositiveNumber
import org.example.project.domain.util.stockAdjustmentQuantity
import org.example.project.domain.util.toPersianDigits
import org.example.project.platform.csvExportSuccessMessage
import org.example.project.platform.exportCsvFile
import org.example.project.theme.AppThemeTokens
import org.example.project.theme.LocalIsDarkTheme
import org.example.project.theme.LocalToggleDarkTheme
import org.example.project.ui.components.AppIcons
import org.example.project.ui.components.AppTopBar
import org.example.project.ui.components.BranchSelector
import org.example.project.ui.components.InlineFeedbackBanner
import org.example.project.ui.components.RasadCard
import org.example.project.ui.components.RasadSegmentedSelector
import org.example.project.ui.components.StatusBadge
import org.example.project.ui.components.rasadFieldColors
import org.example.project.ui.state.AdminInventoryActions
import org.example.project.ui.state.AdminInventoryState
import org.example.project.ui.state.PendingAdjustment
import org.example.project.ui.state.StockStatusFilter
import org.example.project.ui.state.SupervisorDraftState

internal fun managerCategoryOptions(
    summary: List<ReorderSummaryItem>,
    frequentItemIds: Set<String>,
): List<String> {
    val realCategories = summary.map { it.category }.distinct()
    return if (summary.any { it.itemId in frequentItemIds }) {
        listOf(SupervisorDraftState.FREQUENT_CATEGORY_FILTER) + realCategories
    } else {
        realCategories
    }
}

internal fun filterManagerSummary(
    summary: List<ReorderSummaryItem>,
    statusFilter: StockStatusFilter,
    category: String?,
    trimmedQuery: String,
    frequentItemIds: Set<String>,
    itemAliases: Map<String, List<String>> = emptyMap(),
): List<ReorderSummaryItem> {
    val normalizedQuery = normalizeSearchText(trimmedQuery)
    return summary
        .filter { item ->
            val matchesCategory = when (category) {
                null -> true
                SupervisorDraftState.FREQUENT_CATEGORY_FILTER -> item.itemId in frequentItemIds
                else -> item.category == category
            }
            val matchesStatus = when (statusFilter.status) {
                null -> true
                else -> !item.isUncounted && item.stockStatus == statusFilter.status
            }
            val matchesQuery = normalizedQuery.isBlank() ||
                normalizeSearchText(item.name).contains(normalizedQuery) ||
                normalizeSearchText(item.category).contains(normalizedQuery) ||
                itemAliases[item.itemId].orEmpty().any { normalizeSearchText(it).contains(normalizedQuery) }
            matchesStatus && matchesCategory && matchesQuery
        }
        .sortedWith(
            compareBy<ReorderSummaryItem> { if (it.isUncounted) 3 else statusRank(it.stockStatus) }
                .thenBy { it.estDaysRemaining ?: Double.MAX_VALUE }
                .thenBy { it.name },
        )
}

private const val STOCK_COL_ITEM = 2.3f
private const val STOCK_COL_STATUS = 0.9f
private const val STOCK_COL_STOCK = 1.0f
private const val STOCK_COL_BURN = 1.0f
private const val STOCK_COL_DAYS = 1.6f
private const val STOCK_COL_ACTIONS = 1.8f

private const val ORDER_COL_ITEM = 2.2f
private const val ORDER_COL_STATUS = 0.9f
private const val ORDER_COL_STOCK = 1.0f
private const val ORDER_COL_BURN = 1.0f
private const val ORDER_COL_QUANTITY = 1.9f

private const val MAX_DAYS_SCALE = 30.0

@Composable
fun ManagerDashboardScreen(
    loadOutflow: suspend (String, Int) -> Result<ItemOutflowReport>,
    managerName: String,
    shiftFeed: @Composable () -> Unit,
    supervisorDirectory: @Composable () -> Unit,
    branches: List<Branch>,
    activeBranchId: String?,
    isBranchSwitching: Boolean,
    summary: List<ReorderSummaryItem>,
    statusFilter: StockStatusFilter,
    orderOverrides: Map<String, String>,
    isLoading: Boolean,
    isAdjusting: Boolean,
    admin: AdminInventoryState,
    adminActions: AdminInventoryActions,
    bulkStockActions: BulkStockActions,
    summaryError: String?,
    errorMessage: String?,
    successMessage: String?,
    onRefresh: () -> Unit,
    onLogout: () -> Unit,
    onBranchChange: (String) -> Unit,
    onFilterChange: (StockStatusFilter) -> Unit,
    onOrderOverrideChange: (String, String) -> Unit,
    onOrderOverrideReset: (String) -> Unit,
    onSubmitAdjustment: (itemId: String, rawDelta: String, type: MovementType, note: String?) -> Unit,
    pendingAdjustment: PendingAdjustment?,
    adjustmentTarget: ReorderSummaryItem?,
    adjustmentError: String?,
    onBeginAdjustment: (ReorderSummaryItem) -> Unit,
    onDismissAdjustment: () -> Unit,
    onRetryAdjustment: (PendingAdjustment) -> Unit,
    onAbandonAdjustment: (PendingAdjustment) -> Unit,
    onClearMessages: () -> Unit,
    isUpdatingPassword: Boolean = false,
    passwordUpdateError: String? = null,
    onClearPasswordUpdateError: () -> Unit = {},
    onUpdatePassword: (newPassword: String, confirmPassword: String, onSuccess: () -> Unit) -> Unit = { _, _, _ -> },
    onSwitchToDispatch: (() -> Unit)? = null,
    frequentItemIds: Set<String> = emptySet(),
    itemAliases: Map<String, List<String>> = emptyMap(),
) {
    var selectedTab by rememberSaveable { mutableStateOf(0) }
    if (adjustmentTarget != null) {
        AdjustmentDialog(
            item = adjustmentTarget,
            isSubmitting = isAdjusting || isBranchSwitching || isLoading,
            pending = pendingAdjustment,
            error = adjustmentError,
            onDismiss = {
                if (pendingAdjustment == null) onDismissAdjustment() else onAbandonAdjustment(pendingAdjustment)
            },
            onSubmit = { quantity, type, note ->
                if (pendingAdjustment == null) onSubmitAdjustment(adjustmentTarget.itemId, quantity, type, note)
                else onRetryAdjustment(pendingAdjustment)
            },
        )
    } else if (pendingAdjustment != null && !isAdjusting) {
        val item = summary.firstOrNull { it.itemId == pendingAdjustment.movement.itemId }
        val amount = toPersianDigits(formatQuantity(pendingAdjustment.quantity))
        AlertDialog(
            onDismissRequest = {},
            title = { Text("ثبت تعدیل تأیید نشد") },
            text = {
                Text(
                    "${item?.name ?: pendingAdjustment.movement.itemId} • ${pendingAdjustment.type.toPersianLabel()} • $amount\n" +
                        "تلاش دوباره با همان شناسه انجام می‌شود. انصراف، تغییر ثبت‌شده در سرور را برنمی‌گرداند.",
                )
            },
            confirmButton = {
                Button(onClick = { onRetryAdjustment(pendingAdjustment) }, enabled = !isLoading && !isBranchSwitching) {
                    Text("تلاش دوباره")
                }
            },
            dismissButton = {
                TextButton(onClick = { onAbandonAdjustment(pendingAdjustment) }) { Text("انصراف از پیگیری") }
            },
        )
    }
    var adminSearchQuery by rememberSaveable(activeBranchId) { mutableStateOf("") }
    var showAccountSheet by remember { mutableStateOf(false) }
    var showChangePasswordDialog by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val isDarkTheme = LocalIsDarkTheme.current
    val onToggleDarkTheme = LocalToggleDarkTheme.current

    val managerDisplayName = managerName.trim().ifBlank { "مدیر شعبه" }
    val activeBranchName = branches.firstOrNull { it.id == activeBranchId }?.name ?: "شعبه ولنجک"

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            AppTopBar(
                roleLabel = managerDisplayName,
                userName = managerDisplayName,
                isRefreshing = isLoading,
                onRefresh = onRefresh,
                onLogout = onLogout,
                modeSwitchLabel = if (onSwitchToDispatch != null) "ثبت حواله" else null,
                modeSwitchEnabled = !isBranchSwitching,
                onModeSwitch = onSwitchToDispatch,
                onHeaderClick = { showAccountSheet = true },
                showActionButtons = false,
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
                    isSwitching = isBranchSwitching || isAdjusting || admin.bulkStock.isPreviewing ||
                        admin.isCommitting || admin.supervisors.busy,
                    onSelect = onBranchChange,
                    modifier = Modifier.padding(horizontal = horizontal, vertical = 4.dp),
                )

                ManagerTabBar(
                    selectedTab = selectedTab,
                    isCompact = isCompact,
                    onSelect = { selectedTab = it },
                )

                val bannerMessage = errorMessage ?: successMessage
                if (bannerMessage != null && adjustmentTarget == null) {
                    InlineFeedbackBanner(
                        message = bannerMessage,
                        isError = errorMessage != null,
                        onDismiss = onClearMessages,
                        modifier = Modifier.padding(start = horizontal, end = horizontal, bottom = 8.dp),
                    )
                }

                if ((selectedTab == 0 || selectedTab == 2) && summary.isNotEmpty() && summaryError != null) {
                    Box(Modifier.padding(start = horizontal, end = horizontal, bottom = 8.dp)) {
                        StockErrorCard(
                            message = "به‌روزرسانی موجودی ناموفق بود. آخرین اطلاعات دریافتی را می‌بینید.",
                            onRetry = onRefresh,
                        )
                    }
                }

                when (selectedTab) {
                    0 -> StockHealthTab(
                        branchId = activeBranchId,
                        loadOutflow = loadOutflow,
                        summary = summary,
                        frequentItemIds = frequentItemIds,
                        itemAliases = itemAliases,
                        statusFilter = statusFilter,
                        isLoading = isLoading,
                        isTableCompact = isTableCompact,
                        horizontal = horizontal,
                        errorMessage = summaryError,
                        onRefresh = onRefresh,
                        onFilterChange = onFilterChange,
                        onAdjust = onBeginAdjustment,
                    )

                    1 -> shiftFeed()

                    2 -> OrderTab(
                        summary = summary,
                        isLoading = isLoading,
                        summaryError = summaryError,
                        onRefresh = onRefresh,
                        orderOverrides = orderOverrides,
                        isTableCompact = isTableCompact,
                        horizontal = horizontal,
                        onOrderOverrideChange = onOrderOverrideChange,
                        onOrderOverrideReset = onOrderOverrideReset,
                        onCopy = { rows ->
                            clipboard.setText(AnnotatedString(buildOrderTextSummary(rows)))
                            scope.launch { snackbarHostState.showSnackbar("متن سفارش کپی شد.") }
                        },
                        onExportCsv = { rows ->
                            scope.launch {
                                val ok = exportCsvFile("velenjak-order.csv", buildOrderCsv(rows))
                                snackbarHostState.showSnackbar(
                                    if (ok) csvExportSuccessMessage else "خروجی CSV ناموفق بود.",
                                )
                            }
                        },
                    )

                    else -> AdminInventoryTab(
                        searchQuery = adminSearchQuery,
                        onSearchChange = { adminSearchQuery = it },
                        admin = admin,
                        actions = adminActions,
                        bulkStockActions = bulkStockActions,
                        isAdjusting = isAdjusting || isBranchSwitching,
                        isCompact = isCompact,
                        horizontal = horizontal,
                    )
                }
            }
        }
    }

    if (showAccountSheet) {
        ManagerAccountSheet(
            managerName = managerDisplayName,
            branchName = activeBranchName,
            supervisorDirectory = supervisorDirectory,
            isDarkTheme = isDarkTheme,
            isRefreshing = isLoading,
            onDismiss = { showAccountSheet = false },
            onToggleDarkTheme = { onToggleDarkTheme?.invoke() },
            onRefresh = {
                showAccountSheet = false
                onRefresh()
            },
            onChangePassword = {
                showAccountSheet = false
                onClearPasswordUpdateError()
                showChangePasswordDialog = true
            },
            onLogout = {
                showAccountSheet = false
                onLogout()
            },
        )
    }

    if (showChangePasswordDialog) {
        ChangePasswordDialog(
            isSubmitting = isUpdatingPassword,
            errorMessage = passwordUpdateError,
            onDismiss = {
                if (!isUpdatingPassword) {
                    onClearPasswordUpdateError()
                    showChangePasswordDialog = false
                }
            },
            onSubmit = { newPassword, confirmPassword ->
                onUpdatePassword(newPassword, confirmPassword) {
                    showChangePasswordDialog = false
                    scope.launch {
                        snackbarHostState.showSnackbar("رمز عبور با موفقیت تغییر یافت.")
                    }
                }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ManagerAccountSheet(
    managerName: String,
    branchName: String,
    supervisorDirectory: @Composable () -> Unit,
    isDarkTheme: Boolean,
    isRefreshing: Boolean,
    onDismiss: () -> Unit,
    onToggleDarkTheme: () -> Unit,
    onRefresh: () -> Unit,
    onChangePassword: () -> Unit,
    onLogout: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val colors = MaterialTheme.colorScheme
    val surfaces = AppThemeTokens.surfaceColors
    val statusColors = AppThemeTokens.statusColors

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = surfaces.card,
        contentColor = colors.onSurface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Profile header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    shape = CircleShape,
                    color = colors.primaryContainer,
                    contentColor = colors.onPrimaryContainer,
                    border = BorderStroke(1.dp, statusColors.healthyBorder ?: surfaces.outline),
                    modifier = Modifier.size(48.dp),
                ) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = managerName.firstOrNull()?.toString().orEmpty(),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = managerName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "مدیر شعبه • $branchName",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            HorizontalDivider(color = surfaces.outline)

            supervisorDirectory()

            // Theme toggle row
            Surface(
                onClick = onToggleDarkTheme,
                shape = RoundedCornerShape(12.dp),
                color = surfaces.tile,
                contentColor = colors.onSurface,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        imageVector = if (isDarkTheme) AppIcons.Sun else AppIcons.Moon,
                        contentDescription = null,
                        tint = if (isDarkTheme) statusColors.lowContent else colors.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = "حالت تاریک",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = isDarkTheme,
                        onCheckedChange = { onToggleDarkTheme() },
                    )
                }
            }

            // Sync / Refresh row
            Surface(
                onClick = onRefresh,
                enabled = !isRefreshing,
                shape = RoundedCornerShape(12.dp),
                color = surfaces.tile,
                contentColor = colors.onSurface,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        imageVector = AppIcons.Refresh,
                        contentDescription = null,
                        tint = colors.primary,
                        modifier = Modifier.size(20.dp),
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = "به‌روزرسانی اطلاعات",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = if (isRefreshing) "در حال همگام‌سازی..." else "دریافت آخرین موجودی",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                }
            }

            // Change Password row
            Surface(
                onClick = onChangePassword,
                shape = RoundedCornerShape(12.dp),
                color = surfaces.tile,
                contentColor = colors.onSurface,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        imageVector = AppIcons.Lock,
                        contentDescription = null,
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = "تغییر رمز عبور",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            HorizontalDivider(color = surfaces.outline)

            // Logout row
            Surface(
                onClick = onLogout,
                shape = RoundedCornerShape(12.dp),
                color = statusColors.criticalContainer.copy(alpha = 0.65f),
                contentColor = statusColors.criticalContent,
                border = BorderStroke(1.dp, statusColors.criticalBorder ?: surfaces.outline),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        imageVector = AppIcons.Logout,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = "خروج از حساب کاربری",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun ChangePasswordDialog(
    isSubmitting: Boolean,
    errorMessage: String?,
    onDismiss: () -> Unit,
    onSubmit: (newPassword: String, confirmPassword: String) -> Unit,
) {
    var newPassword by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var newPasswordVisible by remember { mutableStateOf(false) }
    var confirmPasswordVisible by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val statusColors = AppThemeTokens.statusColors
    val surfaces = AppThemeTokens.surfaceColors
    val fieldColors = rasadFieldColors()
    val fieldShape = RoundedCornerShape(12.dp)

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = surfaces.card,
        title = {
            Text(
                text = "تغییر رمز عبور",
                style = MaterialTheme.typography.titleLarge,
                color = colors.onSurface,
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "رمز عبور جدید باید حداقل ۸ کاراکتر باشد.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "رمز عبور جدید",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.onSurface,
                    )
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        OutlinedTextField(
                            value = newPassword,
                            onValueChange = { newPassword = it },
                            placeholder = { Text("••••••••", style = MaterialTheme.typography.bodyMedium) },
                            trailingIcon = {
                                IconButton(
                                    onClick = { newPasswordVisible = !newPasswordVisible },
                                    enabled = !isSubmitting,
                                    modifier = Modifier.size(44.dp),
                                ) {
                                    Icon(
                                        imageVector = if (newPasswordVisible) AppIcons.VisibilityOff else AppIcons.Visibility,
                                        contentDescription = if (newPasswordVisible) "پنهان کردن رمز عبور" else "نمایش رمز عبور",
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            },
                            singleLine = true,
                            enabled = !isSubmitting,
                            visualTransformation = if (newPasswordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            shape = fieldShape,
                            colors = fieldColors,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        )
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "تکرار رمز عبور جدید",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.onSurface,
                    )
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        OutlinedTextField(
                            value = confirmPassword,
                            onValueChange = { confirmPassword = it },
                            placeholder = { Text("••••••••", style = MaterialTheme.typography.bodyMedium) },
                            trailingIcon = {
                                IconButton(
                                    onClick = { confirmPasswordVisible = !confirmPasswordVisible },
                                    enabled = !isSubmitting,
                                    modifier = Modifier.size(44.dp),
                                ) {
                                    Icon(
                                        imageVector = if (confirmPasswordVisible) AppIcons.VisibilityOff else AppIcons.Visibility,
                                        contentDescription = if (confirmPasswordVisible) "پنهان کردن تکرار رمز عبور" else "نمایش تکرار رمز عبور",
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            },
                            singleLine = true,
                            enabled = !isSubmitting,
                            visualTransformation = if (confirmPasswordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            shape = fieldShape,
                            colors = fieldColors,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        )
                    }
                }
                if (!errorMessage.isNullOrBlank()) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        color = statusColors.criticalContainer,
                        contentColor = statusColors.criticalContent,
                        border = BorderStroke(1.dp, statusColors.criticalBorder ?: surfaces.outline),
                    ) {
                        Text(
                            text = errorMessage,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSubmit(newPassword, confirmPassword) },
                enabled = !isSubmitting,
                shape = fieldShape,
                modifier = Modifier.heightIn(min = 44.dp),
            ) {
                if (isSubmitting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = colors.onPrimary,
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text("ثبت رمز جدید", style = MaterialTheme.typography.labelMedium)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isSubmitting,
                modifier = Modifier.heightIn(min = 44.dp),
            ) {
                Text("انصراف", style = MaterialTheme.typography.labelMedium)
            }
        },
    )
}

private data class ManagerTab(val label: String, val icon: ImageVector)

@Composable
private fun ManagerTabBar(
    selectedTab: Int,
    isCompact: Boolean,
    onSelect: (Int) -> Unit,
) {
    val tabs = listOf(
        ManagerTab("موجودی", AppIcons.InventoryBox),
        ManagerTab("تاریخچه", AppIcons.History),
        ManagerTab("سفارش", AppIcons.OrderList),
        ManagerTab("کالاها", AppIcons.Tune),
    )
    val colors = MaterialTheme.colorScheme
    val surfaces = AppThemeTokens.surfaceColors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(surfaces.card),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = if (isCompact) 8.dp else 12.dp,
                    vertical = 4.dp,
                ),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            tabs.forEachIndexed { index, tab ->
                val selected = selectedTab == index
                Surface(
                    onClick = { onSelect(index) },
                    selected = selected,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(8.dp),
                    color = if (selected) colors.primary else Color.Transparent,
                    contentColor = if (selected) colors.onPrimary else colors.onSurfaceVariant,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .padding(horizontal = 4.dp, vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            imageVector = tab.icon,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = tab.label,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        HorizontalDivider(thickness = Dp.Hairline, color = surfaces.outline)
    }
}

// ---------------------------------------------------------------------------------------------
// Tab 1: Stock Health Board
// ---------------------------------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
private fun StockHealthTab(
    branchId: String?,
    loadOutflow: suspend (String, Int) -> Result<ItemOutflowReport>,
    summary: List<ReorderSummaryItem>,
    frequentItemIds: Set<String>,
    itemAliases: Map<String, List<String>>,
    statusFilter: StockStatusFilter,
    isLoading: Boolean,
    isTableCompact: Boolean,
    horizontal: Dp,
    errorMessage: String?,
    onRefresh: () -> Unit,
    onFilterChange: (StockStatusFilter) -> Unit,
    onAdjust: (ReorderSummaryItem) -> Unit,
) {
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedCategory by rememberSaveable(branchId) { mutableStateOf<String?>(null) }
    var chartItemId by rememberSaveable(branchId) { mutableStateOf<String?>(null) }
    val categories = remember(summary, frequentItemIds) { managerCategoryOptions(summary, frequentItemIds) }
    val category = selectedCategory?.takeIf { it in categories }
    val counts = remember(summary) { stockCounts(summary) }
    val statusColors = AppThemeTokens.statusColors
    val trimmedQuery = remember(searchQuery) { searchQuery.trim() }
    val filtered = remember(summary, statusFilter, category, trimmedQuery, frequentItemIds, itemAliases) {
        filterManagerSummary(summary, statusFilter, category, trimmedQuery, frequentItemIds, itemAliases)
    }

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
                    title = "رو به اتمام",
                    count = counts.second,
                    containerColor = statusColors.lowContainer,
                    contentColor = statusColors.lowContent,
                    selected = statusFilter.status == StockStatus.LOW,
                    onClick = { onFilterChange(toggleFilter(statusFilter, StockStatus.LOW)) },
                    modifier = Modifier.weight(1f),
                )
                KpiCard(
                    title = "مطلوب",
                    count = counts.third,
                    containerColor = statusColors.healthyContainer,
                    contentColor = statusColors.healthyContent,
                    selected = statusFilter.status == StockStatus.HEALTHY,
                    onClick = { onFilterChange(toggleFilter(statusFilter, StockStatus.HEALTHY)) },
                    modifier = Modifier.weight(1f),
                )
            }
        }

        stickyHeader(key = "manager_inventory_search_and_categories") {
            val surfaces = AppThemeTokens.surfaceColors
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.background,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SearchBox(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = "جستجوی نام کالا یا دسته‌بندی...",
                        modifier = Modifier.fillMaxWidth(),
                    )
                    InventoryCategoryTags(categories, category, !isTableCompact) { selectedCategory = it }
                    HorizontalDivider(thickness = Dp.Hairline, color = surfaces.outline)
                }
            }
        }

        if (isLoading && summary.isEmpty()) {
            items(3) { InventoryRowSkeleton() }
        } else if (summary.isEmpty() && errorMessage != null) {
            item(key = "stock-error") {
                StockErrorCard(message = errorMessage, onRetry = onRefresh)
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
                MobileStockCard(item, onChart = { chartItemId = item.itemId }, onAdjust = { onAdjust(item) })
            }
        } else {
            item(key = "stock-table-header") {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    StockTableHeader()
                }
            }
            items(filtered, key = { it.itemId }) { item ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    StockTableRow(
                        item = item,
                        onChart = { chartItemId = item.itemId },
                        onAdjust = { onAdjust(item) },
                    )
                }
            }
        }
    }

    summary.firstOrNull { it.itemId == chartItemId }?.let { item ->
        ItemOutflowSheetDialog(item, loadOutflow, onClose = { chartItemId = null })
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
    val outline = AppThemeTokens.surfaceColors.outline
    Surface(
        onClick = onClick,
        modifier = modifier.heightIn(min = 76.dp),
        shape = RoundedCornerShape(12.dp),
        color = containerColor,
        contentColor = contentColor,
        border = BorderStroke(
            width = if (selected) 2.dp else 1.dp,
            color = if (selected) contentColor else outline,
        ),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .background(contentColor),
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Medium,
                    color = contentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = toPersianDigits(count.toString()),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = contentColor,
                )
            }
        }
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
        colors = rasadFieldColors(),
        modifier = modifier,
    )
}

@Composable
internal fun InventoryRowSkeleton() {
    RasadCard(modifier = Modifier.fillMaxWidth().semantics { progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate }) {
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

@Composable
internal fun InlineErrorText(message: String) {
    Text(
        text = message,
        color = MaterialTheme.colorScheme.error,
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    )
}

@Composable
internal fun StockErrorCard(message: String, onRetry: () -> Unit, retryEnabled: Boolean = true) {
    val status = AppThemeTokens.statusColors
    val surfaces = AppThemeTokens.surfaceColors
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
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = AppIcons.Warning,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = status.criticalContent,
            )
            Text(
                text = message.ifBlank { "خطا در دریافت موجودی." },
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
            )
            OutlinedButton(
                onClick = onRetry,
                enabled = retryEnabled,
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, surfaces.outline),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = surfaces.cardPure,
                    contentColor = status.criticalContent,
                ),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                modifier = Modifier.heightIn(min = 44.dp),
            ) {
                Text("تلاش دوباره", style = MaterialTheme.typography.labelSmall)
            }
        }
    }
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
            .padding(horizontal = 16.dp, vertical = 12.dp),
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
    onChart: () -> Unit,
    onAdjust: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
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
            StatusBadge(status = item.stockStatus, isCounted = !item.isUncounted)
        }
        TableCell(STOCK_COL_STOCK) {
            Text(
                text = formatStockLabel(item),
                style = MaterialTheme.typography.bodySmall,
                color = stockValueColor(item),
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
            StockActions(onChart, onAdjust)
        }
    }
}

@Composable
private fun StockDaysBar(
    days: Double?,
    status: StockStatus,
    modifier: Modifier = Modifier,
    showLabel: Boolean = true,
) {
    val statusColors = AppThemeTokens.statusColors
    val surfaces = AppThemeTokens.surfaceColors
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
                .background(surfaces.tile),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(999.dp))
                    .background(barColor),
            )
        }
        if (showLabel) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = days?.let { "${toPersianDigits(formatQuantity(it))} روز" } ?: "—",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun MobileStockCard(item: ReorderSummaryItem, onChart: () -> Unit, onAdjust: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val surfaces = AppThemeTokens.surfaceColors
    val statusColors = AppThemeTokens.statusColors
    RasadCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.titleLarge,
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
            }
            StatusBadge(status = item.stockStatus, isCounted = !item.isUncounted)
        }

        Spacer(Modifier.height(12.dp))

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            color = surfaces.input,
            border = BorderStroke(1.dp, surfaces.outline),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MobileMetric(
                        label = "موجودی",
                        value = formatStockLabel(item),
                        valueColor = stockValueColor(item),
                        modifier = Modifier.weight(1f),
                    )
                    Box(Modifier.width(1.dp).height(36.dp).background(surfaces.outline))
                    MobileMetric(
                        label = "مصرف روزانه",
                        value = toPersianDigits(formatQuantity(item.avgDailyBurn)),
                        modifier = Modifier.weight(1f),
                    )
                    Box(Modifier.width(1.dp).height(36.dp).background(surfaces.outline))
                    MobileMetric(
                        label = "باقی‌مانده",
                        value = item.estDaysRemaining?.let { "${toPersianDigits(formatQuantity(it))} روز" } ?: "—",
                        valueColor = when (item.stockStatus) {
                            StockStatus.CRITICAL -> statusColors.criticalContent
                            StockStatus.LOW -> statusColors.lowContent
                            StockStatus.HEALTHY -> colors.primary
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
                StockDaysBar(
                    days = item.estDaysRemaining,
                    status = item.stockStatus,
                    showLabel = false,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        StockActions(
            onChart = onChart,
            onAdjust = onAdjust,
            showChartLabel = true,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun MobileMetric(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color? = null,
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = colors.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = valueColor ?: colors.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun StockActions(
    onChart: () -> Unit,
    onAdjust: () -> Unit,
    showChartLabel: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val surfaces = AppThemeTokens.surfaceColors
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Surface(
            onClick = onChart,
            shape = RoundedCornerShape(12.dp),
            color = surfaces.tile,
            contentColor = colors.onSurface,
            border = BorderStroke(1.dp, surfaces.outline),
            modifier = if (showChartLabel) Modifier.heightIn(min = 44.dp) else Modifier.size(44.dp),
        ) {
            Row(
                modifier = Modifier
                    .heightIn(min = 44.dp)
                    .padding(horizontal = if (showChartLabel) 12.dp else 0.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Icon(
                    imageVector = AppIcons.BarChart,
                    contentDescription = if (showChartLabel) null else "نمودار خروج کالا",
                    modifier = Modifier.size(18.dp),
                    tint = colors.onSurface,
                )
                if (showChartLabel) {
                    Spacer(Modifier.width(4.dp))
                    Text("نمودار خروج", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                }
            }
        }
        Surface(
            onClick = onAdjust,
            shape = RoundedCornerShape(12.dp),
            color = surfaces.cardPure,
            contentColor = colors.onSurface,
            border = BorderStroke(1.dp, surfaces.outline),
            modifier = if (showChartLabel) Modifier.weight(1f) else Modifier,
        ) {
            Row(
                modifier = Modifier
                    .heightIn(min = 44.dp)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Icon(
                    imageVector = AppIcons.Tune,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = "شارژ / تعدیل",
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun AdjustmentDialog(
    item: ReorderSummaryItem,
    isSubmitting: Boolean,
    pending: PendingAdjustment?,
    error: String?,
    onDismiss: () -> Unit,
    onSubmit: (rawDelta: String, type: MovementType, note: String?) -> Unit,
) {
    val editable = !isSubmitting && pending == null
    var rawValue by rememberSaveable(item.itemId) {
        mutableStateOf(pending?.quantity?.let { formatQuantity(it) }.orEmpty())
    }
    var note by rememberSaveable(item.itemId + "_note") { mutableStateOf(pending?.movement?.note.orEmpty()) }
    var type by rememberSaveable(item.itemId + "_type") {
        mutableStateOf(pending?.type ?: if (item.isUncounted) MovementType.OPENING_BALANCE else MovementType.RESTOCK)
    }

    val parsed = stockAdjustmentQuantity(rawValue, type)
    val showError = rawValue.isNotBlank() && parsed == null
    val colors = MaterialTheme.colorScheme
    val surfaces = AppThemeTokens.surfaceColors

    AlertDialog(
        onDismissRequest = { if (editable) onDismiss() },
        shape = RoundedCornerShape(16.dp),
        containerColor = surfaces.card,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("شارژ / تعدیل موجودی", style = MaterialTheme.typography.headlineSmall)
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                )
            }
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                RasadSegmentedSelector(
                    options = listOf(MovementType.RESTOCK, MovementType.AUDIT, MovementType.OPENING_BALANCE),
                    selected = type,
                    label = { it.toPersianLabel() },
                    onSelect = { type = it },
                    enabled = editable,
                )

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = surfaces.tile,
                    border = BorderStroke(1.dp, surfaces.outline),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "موجودی فعلی:",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.onSurfaceVariant,
                        )
                        Text(
                            text = formatStockLabel(item),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = stockValueColor(item),
                        )
                    }
                }

                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    OutlinedTextField(
                        value = rawValue,
                        onValueChange = { rawValue = it },
                        label = {
                            Text(
                                when (type) {
                                    MovementType.RESTOCK -> "مقدار شارژ"
                                    MovementType.OPENING_BALANCE -> "موجودی اولیه"
                                    else -> "مقدار شمارش‌شده"
                                },
                            )
                        },
                        suffix = {
                            Text(
                                text = item.baseUnit,
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.onSurfaceVariant,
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
                        shape = RoundedCornerShape(12.dp),
                        colors = rasadFieldColors(),
                        enabled = editable,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("یادداشت (اختیاری)") },
                    placeholder = { Text("شماره فاکتور یا توضیح...") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = rasadFieldColors(),
                    enabled = editable,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (error != null) {
                    InlineErrorText(error)
                    if (pending != null) {
                        Text(
                            "تلاش دوباره با همان شناسه انجام می‌شود. انصراف، تغییر ثبت‌شده در سرور را برنمی‌گرداند.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSubmit(rawValue, type, note.ifBlank { null }) },
                enabled = !isSubmitting && (pending != null || parsed != null),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.heightIn(min = 44.dp),
            ) {
                if (isSubmitting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text(if (pending == null) "ثبت" else "تلاش دوباره")
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onDismiss,
                enabled = !isSubmitting,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, surfaces.outline),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = surfaces.tile,
                    contentColor = colors.onSurface,
                ),
                modifier = Modifier.heightIn(min = 44.dp),
            ) {
                Text(if (pending == null) "انصراف" else "انصراف از پیگیری")
            }
        },
    )
}

// ---------------------------------------------------------------------------------------------
// Tab 3: Bi-Weekly Order Generator
// ---------------------------------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OrderTab(
    summary: List<ReorderSummaryItem>,
    isLoading: Boolean,
    summaryError: String?,
    onRefresh: () -> Unit,
    orderOverrides: Map<String, String>,
    isTableCompact: Boolean,
    horizontal: Dp,
    onOrderOverrideChange: (String, String) -> Unit,
    onOrderOverrideReset: (String) -> Unit,
    onCopy: (List<ReorderSummaryItem>) -> Unit,
    onExportCsv: (List<ReorderSummaryItem>) -> Unit,
) {
    val rows = remember(summary) {
        summary.sortedWith(
            compareBy<ReorderSummaryItem> { if (it.isUncounted) 3 else statusRank(it.stockStatus) }.thenBy { it.name },
        )
    }
    fun exportRows() = rows.map { it.withOrderOverride(orderOverrides[it.itemId].orEmpty()) }
    val needsRestock = remember(rows) { rows.count { !it.isUncounted && it.stockStatus != StockStatus.HEALTHY } }
    val colors = MaterialTheme.colorScheme
    val surfaces = AppThemeTokens.surfaceColors
    val statusColors = AppThemeTokens.statusColors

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
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "سفارش دوهفته‌ای",
                        style = MaterialTheme.typography.headlineSmall,
                        color = colors.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = statusColors.lowContainer,
                        contentColor = statusColors.lowContent,
                    ) {
                        Text(
                            text = when {
                                rows.isEmpty() && isLoading -> "در حال دریافت موجودی…"
                                rows.isEmpty() && summaryError != null -> "موجودی نامشخص"
                                else -> "${toPersianDigits(needsRestock.toString())} قلم نیازمند تأمین"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = { onCopy(exportRows()) },
                        enabled = rows.isNotEmpty(),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, surfaces.outline),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = surfaces.cardPure,
                            contentColor = colors.onSurface,
                        ),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp),
                    ) {
                        Icon(
                            imageVector = AppIcons.ContentCopy,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "کپی متن سفارش",
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Button(
                        onClick = { onExportCsv(exportRows()) },
                        enabled = rows.isNotEmpty(),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp),
                    ) {
                        Icon(
                            imageVector = AppIcons.Download,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "دانلود اکسل (CSV)",
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        if (rows.isEmpty() && isLoading) {
            items(3) { InventoryRowSkeleton() }
        } else if (rows.isEmpty() && summaryError != null) {
            item(key = "order-error") {
                RasadCard(modifier = Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = AppIcons.Warning,
                                contentDescription = null,
                                tint = statusColors.criticalContent,
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                text = summaryError.ifBlank { "دریافت موجودی انبار ناموفق بود." },
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.onSurface,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        OutlinedButton(
                            onClick = onRefresh,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, surfaces.outline),
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text("تلاش دوباره", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        } else if (rows.isEmpty()) {
            item {
                RasadCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "کالایی برای سفارش وجود ندارد.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        } else if (isTableCompact) {
            items(rows, key = { it.itemId }) { item ->
                val raw = orderOverrides[item.itemId].orEmpty()
                MobileOrderCard(
                    item = remember(item, raw) { item.withOrderOverride(raw) },
                    override = raw,
                    onOverrideChange = { onOrderOverrideChange(item.itemId, it) },
                    onReset = { onOrderOverrideReset(item.itemId) },
                )
            }
        } else {
            item(key = "order-table-header") {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = colors.surfaceVariant,
                    border = BorderStroke(1.dp, colors.outlineVariant),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        HeaderCell("کالا", ORDER_COL_ITEM)
                        HeaderCell("وضعیت", ORDER_COL_STATUS)
                        HeaderCell("موجودی", ORDER_COL_STOCK)
                        HeaderCell("مصرف ۱۴ روزه", ORDER_COL_BURN)
                        HeaderCell("مقدار سفارش", ORDER_COL_QUANTITY)
                    }
                }
            }
            items(rows, key = { it.itemId }) { item ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = colors.surface,
                    border = BorderStroke(1.dp, colors.outlineVariant),
                ) {
                    val raw = orderOverrides[item.itemId].orEmpty()
                    OrderTableRow(
                        item = remember(item, raw) { item.withOrderOverride(raw) },
                        override = raw,
                        onOverrideChange = { onOrderOverrideChange(item.itemId, it) },
                        onReset = { onOrderOverrideReset(item.itemId) },
                    )
                }
            }
        }
    }
}

@Composable
private fun OrderTableRow(
    item: ReorderSummaryItem,
    override: String,
    onOverrideChange: (String) -> Unit,
    onReset: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val invalidOverride = override.isNotBlank() && parsePositiveNumber(override) == null
    Row(
        modifier = Modifier
            .fillMaxWidth()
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
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        TableCell(ORDER_COL_STATUS) {
            StatusBadge(status = item.stockStatus, isCounted = !item.isUncounted)
        }
        TableCell(ORDER_COL_STOCK) {
            Text(
                text = formatStockLabel(item),
                style = MaterialTheme.typography.bodySmall,
                color = stockValueColor(item),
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
                val fieldModifier = Modifier.weight(1f)
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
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
                                color = colors.onSurfaceVariant,
                            )
                        },
                        isError = invalidOverride,
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodySmall,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        shape = RoundedCornerShape(12.dp),
                        colors = rasadFieldColors(),
                        modifier = fieldModifier,
                    )
                }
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
    val colors = MaterialTheme.colorScheme
    val surfaces = AppThemeTokens.surfaceColors
    val statusColors = AppThemeTokens.statusColors
    val accent = if (item.isUncounted) {
        surfaces.outline
    } else {
        when (item.stockStatus) {
            StockStatus.CRITICAL -> statusColors.criticalContent
            StockStatus.LOW -> statusColors.lowContent
            StockStatus.HEALTHY -> statusColors.healthyContent
        }
    }
    val invalidOverride = override.isNotBlank() && parsePositiveNumber(override) == null

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = surfaces.card,
        border = BorderStroke(1.dp, surfaces.outline),
    ) {
        Row(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .fillMaxHeight()
                    .background(accent),
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = item.name,
                            style = MaterialTheme.typography.titleLarge,
                            color = colors.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Text(
                            text = "· ${item.category}",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    StatusBadge(status = item.stockStatus, isCounted = !item.isUncounted)
                }

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = "موجودی:",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                        )
                        Text(
                            text = formatStockLabel(item),
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = stockValueColor(item),
                            maxLines = 1,
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = "مصرف ۱۴ روزه:",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                        )
                        Text(
                            text = toPersianDigits(formatQuantity(item.avgDailyBurn)),
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = colors.onSurface,
                            maxLines = 1,
                        )
                    }
                }

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = surfaces.input,
                    border = BorderStroke(1.dp, surfaces.outline),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "پیشنهاد سیستم",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.onSurfaceVariant,
                            )
                            Text(
                                text = "${toPersianDigits(formatQuantity(item.suggestedBiweeklyOrder))} ${item.baseUnit}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = colors.primary,
                                maxLines = 1,
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            val fieldModifier = Modifier.weight(1f)
                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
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
                                            color = colors.onSurfaceVariant,
                                        )
                                    },
                                    isError = invalidOverride,
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = rasadFieldColors(),
                                    modifier = fieldModifier,
                                )
                            }
                            ResetOrderButton(enabled = override.isNotBlank(), onReset = onReset)
                        }
                        if (invalidOverride) {
                            Text(
                                text = "مقدار وارد شده معتبر نیست.",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.error,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ResetOrderButton(enabled: Boolean, onReset: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val surfaces = AppThemeTokens.surfaceColors
    Surface(
        onClick = onReset,
        enabled = enabled,
        modifier = Modifier.size(48.dp),
        shape = RoundedCornerShape(12.dp),
        color = surfaces.tile,
        contentColor = if (enabled) colors.onSurface else colors.onSurfaceVariant.copy(alpha = 0.4f),
        border = BorderStroke(1.dp, surfaces.outline),
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(
                imageVector = AppIcons.Undo,
                contentDescription = "بازنشانی به مقدار پیشنهادی",
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Shared helpers
// ---------------------------------------------------------------------------------------------

private fun formatStockLabel(item: ReorderSummaryItem): String {
    val stock = item.currentStock
    return when {
        item.isUncounted || stock == null -> "شمارش‌نشده"
        stock == 0.0 -> "ناموجود (۰ ${item.baseUnit})"
        else -> "${toPersianDigits(formatQuantity(stock))} ${item.baseUnit}"
    }
}

@Composable
private fun stockValueColor(item: ReorderSummaryItem): Color {
    val stock = item.currentStock
    return when {
        item.isUncounted || stock == null -> MaterialTheme.colorScheme.onSurfaceVariant
        stock <= 0.0 -> AppThemeTokens.statusColors.criticalContent
        else -> MaterialTheme.colorScheme.onSurface
    }
}

internal fun ReorderSummaryItem.withOrderOverride(raw: String): ReorderSummaryItem {
    val parsed = parsePositiveNumber(raw) ?: return this
    return copy(suggestedBiweeklyOrder = parsed)
}

private fun stockCounts(items: List<ReorderSummaryItem>): Triple<Int, Int, Int> {
    val counted = items.filterNot { it.isUncounted }
    val critical = counted.count { it.stockStatus == StockStatus.CRITICAL }
    val low = counted.count { it.stockStatus == StockStatus.LOW }
    val healthy = counted.count { it.stockStatus == StockStatus.HEALTHY }
    return Triple(critical, low, healthy)
}

private fun statusRank(status: StockStatus): Int = when (status) {
    StockStatus.CRITICAL -> 0
    StockStatus.LOW -> 1
    StockStatus.HEALTHY -> 2
}
