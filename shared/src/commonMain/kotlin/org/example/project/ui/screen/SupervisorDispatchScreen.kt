package org.example.project.ui.screen

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.togetherWith
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.TextButton
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import org.example.project.domain.model.ActiveShiftContext
import org.example.project.domain.model.CatalogItem
import org.example.project.domain.model.DispatchDraftLine
import org.example.project.domain.model.ShiftSlot
import org.example.project.domain.model.ShiftVoucherStatus
import org.example.project.domain.util.adjustQuantity
import org.example.project.domain.util.conversionPreviewText
import org.example.project.domain.util.convertToBaseQuantity
import org.example.project.domain.util.formatQuantity
import org.example.project.domain.util.formatShiftDate
import org.example.project.domain.util.localShiftTime
import org.example.project.domain.util.parsePositiveNumber
import org.example.project.domain.util.sortedPresets
import org.example.project.domain.util.toPersianDigits
import org.example.project.theme.AppThemeTokens
import org.example.project.theme.LocalIsDarkTheme
import org.example.project.ui.components.AppIcons
import org.example.project.ui.components.AppTopBar
import org.example.project.ui.components.InlineFeedbackBanner
import org.example.project.ui.components.RasadCard
import org.example.project.ui.components.rasadFieldColors
import org.example.project.ui.state.QuantityEdit
import org.example.project.ui.state.QuantityEdits
import org.example.project.ui.state.ShiftVoucherUiState
import org.example.project.ui.state.SupervisorDraftState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SupervisorDispatchScreen(
    catalog: List<CatalogItem>,
    fullCatalog: List<CatalogItem>,
    categories: List<String>,
    draft: SupervisorDraftState,
    isCatalogLoading: Boolean,
    catalogError: String?,
    errorMessage: String?,
    successMessage: String?,
    onRefresh: () -> Unit,
    onLogout: () -> Unit,
    onSearchChange: (String) -> Unit,
    onCategoryChange: (String?) -> Unit,
    onAddCustom: (CatalogItem, String, (Boolean) -> Unit) -> Unit,
    onRemoveDraftLine: (String) -> Unit,
    onDecreaseQuantity: (String, Double) -> Unit,
    onNoteChange: (String) -> Unit,
    onUpdateDelayedEntry: (Boolean, String, ShiftSlot) -> Unit,
    onSubmit: () -> Unit,
    onClearMessages: () -> Unit,
    voucherState: ShiftVoucherUiState = ShiftVoucherUiState(),
    onVoucherAddCustom: ((CatalogItem, String, (Boolean) -> Unit) -> Unit)? = null,
    onVoucherSetQuantity: ((CatalogItem, String, (Boolean) -> Unit) -> Unit)? = null,
    onVoucherDecrease: ((String, Double) -> Unit)? = null,
    onVoucherRemoveItem: ((String) -> Unit)? = null,
    onVoucherFinalize: (() -> Unit)? = null,
    onVoucherRetry: (() -> Unit)? = null,
    shiftHeader: @Composable () -> Unit = {},
    modeSwitchLabel: String? = null,
    modeSwitchEnabled: Boolean = true,
    onModeSwitch: (() -> Unit)? = null,
) {
    val scope = rememberCoroutineScope()
    val edits = voucherState.quantityEdits ?: remember(
        draft.context?.copy(isDelayed = false), voucherState.voucher?.id, draft.restored,
    ) { QuantityEdits() }
    var showMobileDraftSheet by remember { mutableStateOf(false) }
    var showFinalizeConfirm by remember(edits) { mutableStateOf(false) }
    var editQtyError by remember(edits) { mutableStateOf<String?>(null) }

    val catalogById = remember(fullCatalog) { fullCatalog.associateBy { it.id } }
    val activeVoucher = voucherState.voucher
    val isVoucherMode = voucherState.usesVoucher && onVoucherFinalize != null
    val isVoucherLocked = activeVoucher?.status == ShiftVoucherStatus.FINALIZED
    val effectiveLines = remember(isVoucherMode, voucherState.items, draft.draftLines, catalogById) {
        if (!isVoucherMode) {
            draft.draftLines
        } else {
            voucherState.items.map { vi ->
                val cat = catalogById[vi.itemId]
                val unit = cat?.baseUnit.orEmpty()
                DispatchDraftLine(
                    itemId = vi.itemId,
                    itemName = cat?.name ?: vi.itemId,
                    baseUnit = unit,
                    quantityBase = vi.qtyBase,
                    displaySummary = vi.note?.takeIf { it.isNotBlank() }
                        ?: "${toPersianDigits(formatQuantity(vi.qtyBase))} $unit".trim(),
                )
            }
        }
    }
    val effectiveBusy = draft.isSubmitting || voucherState.isFinalizing
    val effectiveEditable = !effectiveBusy && !draft.restored &&
        (!isVoucherMode || voucherState.canEditQuantities(draft.context))
    val effectiveAddCustom: (CatalogItem, String, (Boolean) -> Unit) -> Unit = { item, raw, result ->
        val add = if (isVoucherMode) onVoucherAddCustom else onAddCustom
        if (add == null) result(false)
        else add(item, raw) { success -> scope.launch { result(success) } }
    }
    val effectiveRemoveLine: (String) -> Unit = { itemId ->
        if (isVoucherMode && onVoucherRemoveItem != null) onVoucherRemoveItem(itemId)
        else onRemoveDraftLine(itemId)
    }
    val effectiveDecreaseLine: (String, Double) -> Unit = { itemId, step ->
        if (isVoucherMode) onVoucherDecrease?.invoke(itemId, step)
        else onDecreaseQuantity(itemId, step)
    }
    val openEditDialog: (String, Double) -> Unit = { itemId, currentQty ->
        val cat = catalogById[itemId]
        if (cat != null && onVoucherSetQuantity != null && effectiveEditable) {
            edits.editingItemId = cat.id
            edits.editText = formatQuantity(currentQty)
            editQtyError = null
        }
    }

    LaunchedEffect(draft.lastSubmittedDispatchId) {
        if (draft.lastSubmittedDispatchId != null) {
            edits.reset()
            showMobileDraftSheet = false
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            AppTopBar(
                roleLabel = "ثبت حواله شیفت",
                isRefreshing = isCatalogLoading,
                onRefresh = onRefresh,
                onLogout = onLogout,
                modeSwitchLabel = modeSwitchLabel,
                modeSwitchEnabled = modeSwitchEnabled,
                onModeSwitch = onModeSwitch,
            )
        },
    ) { padding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentAlignment = Alignment.TopCenter,
        ) {
            val isWide = maxWidth >= 900.dp

            Column(
                modifier = Modifier
                    .widthIn(max = 1240.dp)
                    .fillMaxSize(),
            ) {
                shiftHeader()
                val bannerMessage = errorMessage ?: successMessage
                if (bannerMessage != null) {
                    InlineFeedbackBanner(
                        message = bannerMessage,
                        isError = errorMessage != null,
                        onDismiss = onClearMessages,
                        modifier = Modifier.padding(
                            start = if (isWide) 24.dp else 16.dp,
                            end = if (isWide) 24.dp else 16.dp,
                            top = 12.dp,
                        ),
                    )
                }

                if (isWide) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .navigationBarsPadding()
                            .padding(horizontal = 24.dp, vertical = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                    ) {
                        // Start/Right column (~64%): Shift, search, categories, 2-col catalog grid
                        CatalogWorkspaceColumn(
                            modifier = Modifier
                                .weight(0.64f)
                                .fillMaxHeight(),
                            isWide = true,
                            catalog = catalog,
                            categories = categories,
                            catalogError = catalogError,
                            draft = draft,
                            isCatalogLoading = isCatalogLoading,
                            edits = edits,
                            onRefresh = onRefresh,
                            onSearchChange = onSearchChange,
                            onCategoryChange = onCategoryChange,
                            onAddCustom = effectiveAddCustom,
                            onRemoveDraftLine = effectiveRemoveLine,
                            onDecreaseQuantity = effectiveDecreaseLine,
                            overrideDraftLines = effectiveLines,
                            cardsEditable = effectiveEditable,
                        )

                        // End/Left column (~36%): Sticky live dispatch draft receipt
                        Box(
                            modifier = Modifier
                                .weight(0.36f)
                                .fillMaxHeight(),
                        ) {
                            RasadCard(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 760.dp),
                                contentPadding = PaddingValues(18.dp),
                            ) {
                                DraftReceiptContent(
                                    shiftLabel = draft.shiftLabel,
                                    shiftContext = draft.context,
                                    draftLines = effectiveLines,
                                    note = draft.note,
                                    isSubmitting = effectiveBusy,
                                    restored = draft.restored,
                                    showDragHandle = false,
                                    voucherState = voucherState,
                                    isVoucherMode = isVoucherMode,
                                    onNoteChange = onNoteChange,
                                    onRemoveLine = effectiveRemoveLine,
                                    onEditLineQuantity = if (isVoucherMode && onVoucherSetQuantity != null) openEditDialog else null,
                                    onUpdateDelayedEntry = onUpdateDelayedEntry,
                                    onVoucherRetry = onVoucherRetry,
                                    onSubmit = {
                                        if (isVoucherMode) showFinalizeConfirm = true
                                        else onSubmit()
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                } else {
                    Box(modifier = Modifier.fillMaxSize()) {
                        CatalogWorkspaceColumn(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 16.dp),
                            isWide = false,
                            catalog = catalog,
                            categories = categories,
                            catalogError = catalogError,
                            draft = draft,
                            isCatalogLoading = isCatalogLoading,
                            edits = edits,
                            onRefresh = onRefresh,
                            onSearchChange = onSearchChange,
                            onCategoryChange = onCategoryChange,
                            onAddCustom = effectiveAddCustom,
                            onRemoveDraftLine = effectiveRemoveLine,
                            onDecreaseQuantity = effectiveDecreaseLine,
                            overrideDraftLines = effectiveLines,
                            cardsEditable = effectiveEditable,
                        )

                        MobileStickyDraftBar(
                            shiftLabel = if (isVoucherLocked) "${draft.shiftLabel} • نهایی شده" else draft.shiftLabel,
                            lineCount = effectiveLines.size,
                            itemNames = effectiveLines.joinToString("، ") { it.itemName },
                            onOpenDraft = { showMobileDraftSheet = true },
                            modifier = Modifier.align(Alignment.BottomCenter),
                        )
                    }
                }
            }
        }
    }

    if (showMobileDraftSheet) {
        ModalBottomSheet(
            onDismissRequest = { showMobileDraftSheet = false },
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            dragHandle = null,
        ) {
            DraftReceiptContent(
                shiftLabel = draft.shiftLabel,
                shiftContext = draft.context,
                draftLines = effectiveLines,
                note = draft.note,
                isSubmitting = effectiveBusy,
                restored = draft.restored,
                showDragHandle = true,
                voucherState = voucherState,
                isVoucherMode = isVoucherMode,
                onNoteChange = onNoteChange,
                onRemoveLine = effectiveRemoveLine,
                onEditLineQuantity = if (isVoucherMode && onVoucherSetQuantity != null) openEditDialog else null,
                onUpdateDelayedEntry = onUpdateDelayedEntry,
                onVoucherRetry = onVoucherRetry,
                onSubmit = {
                    if (isVoucherMode) showFinalizeConfirm = true
                    else onSubmit()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
            )
        }
    }

    if (showFinalizeConfirm && activeVoucher != null) {
        AlertDialog(
            onDismissRequest = { if (!voucherState.isFinalizing) showFinalizeConfirm = false },
            title = { Text("تأیید ثبت نهایی حواله شیفت") },
            text = {
                Text(
                    "پس از ثبت نهایی، حواله ${activeVoucher.shiftType.label} به تاریخ ${formatShiftDate(activeVoucher.shiftDateIso)} " +
                        "با ${toPersianDigits(effectiveLines.size.toString())} قلم کالا قفل می‌شود و در دفتر انبار ثبت خواهد شد. ادامه می‌دهید؟",
                )
            },
            confirmButton = {
                Button(
                    enabled = effectiveEditable,
                    onClick = {
                        showFinalizeConfirm = false
                        showMobileDraftSheet = false
                        onVoucherFinalize?.invoke()
                    },
                ) {
                    Text("ثبت نهایی حواله شیفت")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showFinalizeConfirm = false },
                    enabled = !voucherState.isFinalizing,
                ) {
                    Text("انصراف")
                }
            },
        )
    }

    edits.editingItemId?.let(catalogById::get)?.let { catItem ->
        var saving by remember(edits, catItem.id) { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { if (!saving) edits.editingItemId = null },
            title = { Text("ویرایش مقدار ${catItem.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = edits.editText,
                        enabled = !saving,
                        onValueChange = {
                            edits.editText = it
                            editQtyError = null
                        },
                        label = { Text("مقدار (${catItem.baseUnit})") },
                        singleLine = true,
                        isError = editQtyError != null,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (editQtyError != null) {
                        Text(
                            text = editQtyError.orEmpty(),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = effectiveEditable && !saving,
                    onClick = {
                        if (parsePositiveNumber(edits.editText) == null) {
                            editQtyError = "مقدار باید عددی و بیشتر از صفر باشد."
                        } else {
                            saving = true
                            onVoucherSetQuantity?.invoke(catItem, edits.editText) { success ->
                                scope.launch {
                                    saving = false
                                    if (success) edits.editingItemId = null
                                    else editQtyError = "ذخیره مقدار تأیید نشد. مقدار را بررسی و دوباره تلاش کنید."
                                }
                            }
                        }
                    },
                ) {
                    Text("ذخیره مقدار")
                }
            },
            dismissButton = {
                TextButton(onClick = { edits.editingItemId = null }, enabled = !saving) {
                    Text("انصراف")
                }
            },
        )
    }
}

@Composable
internal fun CatalogSearchField(searchQuery: String, onSearchChange: (String) -> Unit) {
    OutlinedTextField(
        value = searchQuery,
        onValueChange = onSearchChange,
        placeholder = {
            Text(
                "جستجوی نام کالا یا دسته‌بندی...",
                style = MaterialTheme.typography.bodyMedium,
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
            if (searchQuery.isNotBlank()) {
                IconButton(
                    onClick = { onSearchChange("") },
                    modifier = Modifier.size(44.dp),
                ) {
                    Icon(
                        imageVector = AppIcons.Close,
                        contentDescription = "پاک کردن جستجو",
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        },
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyMedium,
        shape = RoundedCornerShape(12.dp),
        colors = rasadFieldColors(),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CatalogWorkspaceColumn(
    modifier: Modifier,
    isWide: Boolean,
    catalog: List<CatalogItem>,
    categories: List<String>,
    catalogError: String?,
    draft: SupervisorDraftState,
    isCatalogLoading: Boolean,
    edits: QuantityEdits,
    onRefresh: () -> Unit,
    onSearchChange: (String) -> Unit,
    onCategoryChange: (String?) -> Unit,
    onAddCustom: (CatalogItem, String, (Boolean) -> Unit) -> Unit,
    onRemoveDraftLine: (String) -> Unit,
    onDecreaseQuantity: (String, Double) -> Unit,
    overrideDraftLines: List<DispatchDraftLine> = draft.draftLines,
    cardsEditable: Boolean = !draft.isSubmitting,
) {
    val chunkedCatalog = remember(catalog) { catalog.chunked(2) }
    val draftLinesByItemId = remember(overrideDraftLines) { overrideDraftLines.associateBy { it.itemId } }
    val surfaces = AppThemeTokens.surfaceColors

    Column(modifier = modifier) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.background,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = if (isWide) 0.dp else 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CatalogSearchField(draft.searchQuery, onSearchChange)

                InventoryCategoryTags(categories, draft.categoryFilter, isWide, onCategoryChange)

                HorizontalDivider(thickness = Dp.Hairline, color = surfaces.outline)
            }
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(
                top = 12.dp,
                bottom = if (isWide) 16.dp else 112.dp,
            ),
        ) {

        if (isCatalogLoading && catalog.isEmpty()) {
            items(3) {
                val surfaces = AppThemeTokens.surfaceColors
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = surfaces.card,
                    border = BorderStroke(1.dp, surfaces.outline),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(0.55f).height(20.dp),
                            shape = RoundedCornerShape(8.dp),
                            color = surfaces.tile,
                        ) {}
                        Surface(
                            modifier = Modifier.fillMaxWidth(0.85f).height(14.dp),
                            shape = RoundedCornerShape(8.dp),
                            color = surfaces.tile,
                        ) {}
                        Surface(
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                            shape = RoundedCornerShape(12.dp),
                            color = surfaces.tile,
                        ) {}
                    }
                }
            }
        } else if (catalog.isEmpty() && catalogError != null) {
            item {
                val colors = MaterialTheme.colorScheme
                val surfaces = AppThemeTokens.surfaceColors
                val status = AppThemeTokens.statusColors
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = surfaces.card,
                    border = BorderStroke(1.dp, status.criticalBorder ?: surfaces.outline),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = AppIcons.Warning,
                                contentDescription = null,
                                tint = status.criticalContent,
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                text = "دریافت فهرست کالاها ناموفق بود.",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = colors.onSurface,
                            )
                        }
                        Text(
                            text = catalogError,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                        )
                        Surface(
                            onClick = onRefresh,
                            shape = RoundedCornerShape(8.dp),
                            color = surfaces.tile,
                            contentColor = colors.onSurface,
                            border = BorderStroke(1.dp, dispatchControlBorder()),
                        ) {
                            Box(
                                modifier = Modifier
                                    .heightIn(min = 44.dp)
                                    .padding(horizontal = 12.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "تلاش دوباره",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                }
            }
        } else if (catalog.isEmpty()) {
            item {
                val surfaces = AppThemeTokens.surfaceColors
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = surfaces.card,
                    border = BorderStroke(1.dp, surfaces.outline),
                ) {
                    val hasActiveFilter = draft.searchQuery.isNotBlank() || draft.categoryFilter != null
                    Text(
                        text = if (hasActiveFilter) {
                            "کالایی مطابق فیلتر انتخاب‌شده یافت نشد."
                        } else {
                            "در حال حاضر کالایی برای ثبت حواله وجود ندارد."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
        } else if (isWide) {
            items(chunkedCatalog, key = { row -> row.joinToString("_") { it.id } }) { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    rowItems.forEach { item ->
                        CatalogItemCard(
                            item = item,
                            editable = cardsEditable,
                            draftLine = draftLinesByItemId[item.id],
                            edit = edits.forItem(item),
                            onAddCustom = onAddCustom,
                            onDecreaseQuantity = { step -> onDecreaseQuantity(item.id, step) },
                            onRemoveFromDraft = { onRemoveDraftLine(item.id) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (rowItems.size == 1) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        } else {
            items(catalog, key = { it.id }) { item ->
                CatalogItemCard(
                    item = item,
                    editable = cardsEditable,
                    draftLine = draftLinesByItemId[item.id],
                    edit = edits.forItem(item),
                    onAddCustom = onAddCustom,
                    onDecreaseQuantity = { step -> onDecreaseQuantity(item.id, step) },
                    onRemoveFromDraft = { onRemoveDraftLine(item.id) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        }
    }
}

@Composable
internal fun ShiftSegmentedSelector(
    selectedShift: String,
    onShiftChange: (String) -> Unit,
) {
    val selectedSlot = ShiftSlot.entries.firstOrNull { it.label == selectedShift } ?: ShiftSlot.MORNING
    ShiftSlotSelector(
        selectedSlot = selectedSlot,
        enabled = true,
        onSelect = { onShiftChange(it.label) },
    )
}

@Composable
private fun dispatchControlBorder() = if (LocalIsDarkTheme.current) {
    AppThemeTokens.surfaceColors.outlineStrong
} else {
    AppThemeTokens.surfaceColors.outline
}

@Composable
private fun ShiftSlotSelector(
    selectedSlot: ShiftSlot,
    enabled: Boolean,
    onSelect: (ShiftSlot) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val surfaces = AppThemeTokens.surfaceColors
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = surfaces.cardPure,
        border = BorderStroke(1.dp, dispatchControlBorder()),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .selectableGroup()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ShiftSlot.entries.forEach { slot ->
                val active = slot == selectedSlot
                Surface(
                    selected = active,
                    onClick = { onSelect(slot) },
                    enabled = enabled,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(8.dp),
                    color = if (active) surfaces.card else Color.Transparent,
                    contentColor = if (active) colors.onSurface else colors.onSurfaceVariant,
                    border = if (active) BorderStroke(1.dp, colors.primary) else null,
                ) {
                    Row(
                        modifier = Modifier
                            .heightIn(min = 44.dp)
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            imageVector = if (slot == ShiftSlot.MORNING) AppIcons.Sun else AppIcons.Moon,
                            contentDescription = null,
                            tint = if (active) colors.primary else colors.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = slot.label,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun InventoryCategoryTags(
    categories: List<String>,
    selected: String?,
    isWide: Boolean,
    onSelect: (String?) -> Unit,
) {
    val options = listOf(null) + categories
    val chip: @Composable (String?) -> Unit = { category ->
        val label = when (category) {
            null -> "همه دسته‌ها"
            SupervisorDraftState.FREQUENT_CATEGORY_FILTER -> "پرمصرف"
            else -> category
        }
        CategoryFilterChip(label, selected == category) { onSelect(category) }
    }
    if (isWide) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { chip(it) }
        }
    } else {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(options) { chip(it) }
        }
    }
}

@Composable
private fun CategoryFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val surfaces = AppThemeTokens.surfaceColors
    Surface(
        selected = selected,
        onClick = onClick,
        shape = RoundedCornerShape(999.dp),
        color = if (selected) colors.primary else surfaces.tile,
        contentColor = if (selected) colors.onPrimary else colors.onSurface,
        border = if (selected) null else BorderStroke(1.dp, dispatchControlBorder()),
    ) {
        Box(
            modifier = Modifier
                .heightIn(min = 44.dp)
                .padding(horizontal = 16.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CatalogItemCard(
    item: CatalogItem,
    editable: Boolean,
    draftLine: DispatchDraftLine?,
    edit: QuantityEdit,
    onAddCustom: (CatalogItem, String, (Boolean) -> Unit) -> Unit,
    onRemoveFromDraft: () -> Unit,
    onDecreaseQuantity: (Double) -> Unit,
    modifier: Modifier = Modifier,
) {
    val statusColors = AppThemeTokens.statusColors
    val colors = MaterialTheme.colorScheme
    val surfaces = AppThemeTokens.surfaceColors
    val controlBorder = if (LocalIsDarkTheme.current) surfaces.outlineStrong else surfaces.outline
    val haptics = LocalHapticFeedback.current
    var feedbackTick by remember(edit) { mutableStateOf(0) }
    var showAddedFeedback by remember(edit) { mutableStateOf(false) }
    val sortedPresets = remember(item.presets) { item.presets.sortedPresets() }
    val selectedPreset = sortedPresets.firstOrNull { it.id == edit.presetId }
    val activeUnitLabel = selectedPreset?.label ?: item.baseUnit
    val customValue = edit.text
    val typed = customValue.isNotBlank()
    val entered = if (typed) parsePositiveNumber(customValue) else 1.0
    val baseQty = entered?.let { convertToBaseQuantity(it, selectedPreset) }
    val invalid = baseQty == null || adjustQuantity(draftLine?.quantityBase ?: 0.0, baseQty) == null
    val canEdit = editable && !edit.saving
    val canAdd = canEdit && !invalid
    val previewText = if (invalid) null else conversionPreviewText(customValue, selectedPreset, item.baseUnit)
    val disabledContent = colors.onSurface.copy(alpha = 0.38f)
    val disabledContainer = colors.onSurface.copy(alpha = 0.12f)
    val addDescription = if (typed) "افزودن مقدار واردشده به ${item.name} بر حسب $activeUnitLabel"
        else "افزودن یک $activeUnitLabel به ${item.name}"

    fun submit() {
        if (!canAdd || edit.saving || edit.text != customValue ||
            edit.presetId != selectedPreset?.id) return
        // Keep single-step taps queueable. A typed entry can only be in flight once.
        if (typed) edit.saving = true
        onAddCustom(item, formatQuantity(baseQty)) { success ->
            if (typed) edit.saving = false
            if (success) {
                if (typed && edit.text == customValue) edit.text = ""
                feedbackTick++
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
        }
    }

    LaunchedEffect(feedbackTick) {
        if (feedbackTick > 0) {
            showAddedFeedback = true
            delay(1500.milliseconds)
            showAddedFeedback = false
        }
    }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = surfaces.card,
        border = BorderStroke(1.dp, surfaces.outline),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        itemVerticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = item.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "· ${item.category}",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                    if (draftLine != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = "در رسید: ${toPersianDigits(formatQuantity(draftLine.quantityBase))} ${item.baseUnit}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = statusColors.healthyContent,
                            )
                            AnimatedVisibility(showAddedFeedback, enter = fadeIn(), exit = fadeOut()) {
                                Icon(
                                    imageVector = AppIcons.Check,
                                    contentDescription = "اضافه شد",
                                    tint = statusColors.healthyContent,
                                    modifier = Modifier.size(14.dp),
                                )
                            }
                        }
                    } else {
                        Text(
                            text = "واحد پایه: ${item.baseUnit}",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                }
                if (draftLine != null) {
                    Surface(
                        onClick = onRemoveFromDraft,
                        enabled = canEdit,
                        modifier = Modifier
                            .size(44.dp)
                            .semantics { contentDescription = "حذف ${item.name} از رسید" },
                        shape = RoundedCornerShape(10.dp),
                        color = statusColors.criticalContainer.copy(alpha = 0.6f),
                        contentColor = statusColors.criticalContent,
                        border = BorderStroke(1.dp, statusColors.criticalBorder ?: surfaces.outline),
                    ) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = AppIcons.Delete,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }

            HorizontalDivider(thickness = 1.dp, color = surfaces.outline)

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(surfaces.input)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (sortedPresets.isNotEmpty()) {
                    FlowRow(
                        modifier = Modifier.selectableGroup(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        sortedPresets.forEach { preset ->
                            val isSelected = selectedPreset?.id == preset.id
                            UnitSelectorChip(
                                itemName = item.name,
                                label = preset.label,
                                selected = isSelected,
                                enabled = canEdit,
                                onClick = { edit.select(preset.id) },
                            )
                        }
                        UnitSelectorChip(
                            itemName = item.name,
                            label = item.baseUnit,
                            selected = selectedPreset == null,
                            enabled = canEdit,
                            onClick = { edit.select(null) },
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Surface(
                        enabled = canAdd,
                        onClick = { submit() },
                        modifier = Modifier
                            .size(48.dp)
                            .semantics { contentDescription = addDescription },
                        shape = RoundedCornerShape(12.dp),
                        color = if (canAdd) colors.primary else disabledContainer,
                        contentColor = if (canAdd) colors.onPrimary else disabledContent,
                        border = if (canAdd) null else BorderStroke(1.dp, surfaces.outline),
                    ) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = AppIcons.Add,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }

                    OutlinedTextField(
                        value = customValue,
                        onValueChange = { edit.text = it },
                        enabled = canEdit,
                        isError = typed && invalid,
                        supportingText = if (typed && invalid) {
                            {
                                Text(
                                    if (entered == null) "عدد معتبر با حداکثر ۴ رقم اعشار وارد کنید، مثل ۱٫۵"
                                    else "مقدار کل باید بین ۰٫۰۰۰۲ و ۱٬۰۰۰٬۰۰۰ ${item.baseUnit} باشد.",
                                )
                            }
                        } else null,
                        trailingIcon = if (typed) {
                            {
                                IconButton(
                                    enabled = canAdd,
                                    onClick = { submit() },
                                    modifier = Modifier.size(48.dp),
                                ) {
                                    Icon(
                                        imageVector = AppIcons.Check,
                                        contentDescription = addDescription,
                                        tint = if (canAdd) colors.primary else disabledContent,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        } else null,
                        placeholder = {
                            Text(
                                text = "مقدار ($activeUnitLabel)",
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            textAlign = TextAlign.Center,
                            fontWeight = FontWeight.Bold,
                        ),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { if (typed) submit() }),
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            unfocusedContainerColor = surfaces.card,
                            focusedContainerColor = surfaces.card,
                            disabledContainerColor = surfaces.card.copy(alpha = 0.7f),
                            unfocusedBorderColor = controlBorder,
                            focusedBorderColor = colors.primary,
                            disabledBorderColor = surfaces.outline,
                            focusedTextColor = colors.onSurface,
                            unfocusedTextColor = colors.onSurface,
                            disabledTextColor = colors.onSurfaceVariant.copy(alpha = 0.5f),
                            cursorColor = colors.primary,
                            focusedPlaceholderColor = colors.onSurfaceVariant,
                            unfocusedPlaceholderColor = colors.onSurfaceVariant,
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .semantics { contentDescription = "ورود مقدار ${item.name} بر حسب $activeUnitLabel" }
                            .onPreviewKeyEvent { event ->
                                if (event.key != Key.Enter && event.key != Key.NumPadEnter) return@onPreviewKeyEvent false
                                if (typed && event.type == KeyEventType.KeyUp) submit()
                                true
                            },
                    )

                    val decreaseEnabled = canEdit && (draftLine?.quantityBase ?: 0.0) > 0.0
                    Surface(
                        onClick = { onDecreaseQuantity(selectedPreset?.multiplierToBase ?: 1.0) },
                        enabled = decreaseEnabled,
                        modifier = Modifier
                            .size(48.dp)
                            .semantics { contentDescription = "کم کردن یک $activeUnitLabel از ${item.name}" },
                        shape = RoundedCornerShape(12.dp),
                        color = if (decreaseEnabled) surfaces.tile else disabledContainer,
                        contentColor = if (decreaseEnabled) colors.onSurface else disabledContent,
                        border = BorderStroke(
                            width = 1.dp,
                            color = if (decreaseEnabled) controlBorder else surfaces.outline,
                        ),
                    ) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = AppIcons.Remove,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }

                if (previewText != null) {
                    Text(
                        text = previewText,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun UnitSelectorChip(
    itemName: String,
    label: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val surfaces = AppThemeTokens.surfaceColors
    Surface(
        selected = selected,
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.semantics { contentDescription = "انتخاب واحد $label برای $itemName" },
        shape = RoundedCornerShape(8.dp),
        color = when {
            !enabled -> colors.onSurface.copy(alpha = if (selected) 0.16f else 0.06f)
            selected -> colors.primary
            else -> surfaces.card
        },
        contentColor = when {
            !enabled -> colors.onSurface.copy(alpha = 0.38f)
            selected -> colors.onPrimary
            else -> colors.onSurface
        },
        border = when {
            !enabled -> BorderStroke(1.dp, surfaces.outline)
            selected -> null
            else -> BorderStroke(1.dp, dispatchControlBorder())
        },
    ) {
        Box(
            modifier = Modifier
                .widthIn(min = 48.dp)
                .heightIn(min = 48.dp)
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DraftReceiptContent(
    shiftLabel: String,
    shiftContext: ActiveShiftContext?,
    draftLines: List<DispatchDraftLine>,
    note: String,
    isSubmitting: Boolean,
    restored: Boolean,
    showDragHandle: Boolean = false,
    voucherState: ShiftVoucherUiState = ShiftVoucherUiState(),
    isVoucherMode: Boolean = false,
    onNoteChange: (String) -> Unit,
    onRemoveLine: (String) -> Unit,
    onEditLineQuantity: ((String, Double) -> Unit)? = null,
    onUpdateDelayedEntry: (Boolean, String, ShiftSlot) -> Unit,
    onVoucherRetry: (() -> Unit)? = null,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val surfaces = AppThemeTokens.surfaceColors
    val status = AppThemeTokens.statusColors
    val activeVoucher = voucherState.voucher
    val isVoucherLocked = isVoucherMode && activeVoucher?.status == ShiftVoucherStatus.FINALIZED
    var pendingTarget by remember(shiftContext) { mutableStateOf<ActiveShiftContext?>(null) }
    val controlsEnabled = pendingTarget == null && !isSubmitting && !restored &&
        (!isVoucherMode || voucherState.canEditQuantities(shiftContext))
    val now by produceState(localShiftTime()) {
        while (true) {
            value = localShiftTime()
            delay(15_000.milliseconds)
        }
    }
    val today = now.date
    val isDelayed = shiftContext?.isDelayed == true
    val selectedDate = remember(shiftContext?.shiftDateIso, today) {
        shiftContext?.shiftDateIso
            ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            ?.coerceAtMost(today)
            ?: today
    }

    Column(
        modifier = modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (showDragHandle) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Box(
                    Modifier
                        .width(40.dp)
                        .height(4.dp)
                        .background(surfaces.outlineStrong, RoundedCornerShape(999.dp)),
                )
            }
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "رسید حواله شیفت",
                    style = MaterialTheme.typography.headlineSmall,
                    color = colors.onSurface,
                )
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = colors.primaryContainer,
                    contentColor = colors.onPrimaryContainer,
                ) {
                    Text(
                        text = "${toPersianDigits(draftLines.size.toString())} قلم",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (activeVoucher != null) {
                        "${activeVoucher.shiftType.label} • ${formatShiftDate(activeVoucher.shiftDateIso)}"
                    } else {
                        shiftLabel
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                )
                if (activeVoucher != null) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = if (isVoucherLocked) status.healthyContainer else status.lowContainer,
                        contentColor = if (isVoucherLocked) status.healthyContent else status.lowContent,
                    ) {
                        Text(
                            text = when {
                                isVoucherLocked -> "نهایی شده (قفل)"
                                voucherState.isLoading -> "در حال به‌روزرسانی"
                                voucherState.needsReload -> "نیاز به بارگذاری مجدد"
                                else -> "باز • قابل ویرایش"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                }
                if (isDelayed) {
                    DelayedEntryBadge("با تأخیر • ${formatShiftDate(selectedDate.toString())}")
                }
            }
            if (isVoucherLocked) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    color = status.healthyContainer,
                    contentColor = status.healthyContent,
                ) {
                    Text(
                        text = "این حواله نهایی شده و دیگر قابل تغییر نیست.",
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }
            if (voucherState.isLoading && activeVoucher == null) {
                Text(
                    text = "در حال بارگذاری حواله فعال شیفت...",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                )
            } else if (voucherState.error != null && (activeVoucher == null || voucherState.needsReload)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = voucherState.error,
                        style = MaterialTheme.typography.labelSmall,
                        color = status.criticalContent,
                        modifier = Modifier.weight(1f),
                    )
                    if (onVoucherRetry != null) {
                        TextButton(onClick = onVoucherRetry) {
                            Text(
                                if (voucherState.finalizationUncertain) "بررسی وضعیت" else "تلاش مجدد",
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                }
            }
        }

        if (shiftContext != null) {
            // Choose both parts of the key before loading or creating another voucher.
            val target = pendingTarget ?: shiftContext
            val canSwitch = !isSubmitting && !restored && !voucherState.isLoading &&
                voucherState.pendingVoucherWrites == 0
            fun select(next: ActiveShiftContext) {
                val changesVoucher = next.shiftDateIso != shiftContext.shiftDateIso ||
                    next.shiftSlot != shiftContext.shiftSlot
                if (isVoucherMode && changesVoucher) {
                    pendingTarget = next
                } else {
                    pendingTarget = null
                    onUpdateDelayedEntry(next.isDelayed, next.shiftDateIso, next.shiftSlot)
                }
            }
            DelayedEntryDatePicker(
                isDelayed = target.isDelayed,
                today = today,
                selectedDate = pendingTarget?.let { LocalDate.parse(it.shiftDateIso) } ?: selectedDate,
                selectedSlot = target.shiftSlot,
                enabled = canSwitch,
                onDelayedChange = { delayed ->
                    val next = if (delayed) shiftContext.copy(isDelayed = true) else shiftContext.copy(
                        isDelayed = false, shiftDateIso = today.toString(), shiftSlot = shiftContext.confirmedDuring,
                    )
                    select(next)
                },
                onDateChange = { select(target.copy(shiftDateIso = it.toString())) },
                onSlotChange = { select(target.copy(shiftSlot = it)) },
            )
            if (pendingTarget != null) {
                if (draftLines.isNotEmpty()) {
                    Text(
                        "اقلام در حواله ${shiftContext.shiftSlot.label} تاریخ ${formatShiftDate(shiftContext.shiftDateIso)} " +
                            "می‌مانند و به حواله انتخابی منتقل نمی‌شوند.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Button(
                        onClick = { onUpdateDelayedEntry(target.isDelayed, target.shiftDateIso, target.shiftSlot) },
                        enabled = canSwitch,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("باز کردن حواله ${target.shiftSlot.label} • ${formatShiftDate(target.shiftDateIso)}")
                    }
                    TextButton(onClick = { pendingTarget = null }) { Text("انصراف") }
                }
            }
        }

        if (draftLines.isEmpty()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = surfaces.cardPure,
                border = BorderStroke(1.dp, surfaces.outline),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 24.dp, horizontal = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = AppIcons.InventoryBox,
                        contentDescription = null,
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.size(28.dp),
                    )
                    Text(
                        text = "هنوز کالایی به حواله اضافه نشده است.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        } else {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = surfaces.cardPure,
                border = BorderStroke(1.dp, surfaces.outline),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                ) {
                    draftLines.forEachIndexed { index, line ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = line.itemName,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.onSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${line.displaySummary} • مجموع: ${toPersianDigits(formatQuantity(line.quantityBase))} ${line.baseUnit}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (onEditLineQuantity != null) {
                                IconButton(
                                    onClick = { onEditLineQuantity(line.itemId, line.quantityBase) },
                                    enabled = controlsEnabled,
                                    modifier = Modifier.size(40.dp),
                                ) {
                                    Icon(
                                        imageVector = AppIcons.Tune,
                                        contentDescription = "ویرایش مقدار ${line.itemName}",
                                        tint = colors.primary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                            IconButton(
                                onClick = { onRemoveLine(line.itemId) },
                                enabled = controlsEnabled,
                                modifier = Modifier.size(44.dp),
                            ) {
                                Icon(
                                    imageVector = AppIcons.Delete,
                                    contentDescription = "حذف ${line.itemName}",
                                    tint = status.criticalContent,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                        if (index < draftLines.lastIndex) {
                            HorizontalDivider(color = surfaces.outline)
                        }
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "یادداشت شیفت (اختیاری)",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
                color = colors.onSurface,
            )
            OutlinedTextField(
                value = note,
                onValueChange = onNoteChange,
                enabled = !isSubmitting && !restored,
                placeholder = {
                    Text(
                        "توضیحات تکمیلی برای مدیر شعبه...",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                },
                singleLine = false,
                maxLines = 2,
                textStyle = MaterialTheme.typography.bodyMedium,
                shape = RoundedCornerShape(12.dp),
                colors = rasadFieldColors(),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
            )
        }

        Button(
            onClick = onSubmit,
            enabled = controlsEnabled && draftLines.isNotEmpty(),
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = colors.primary,
                contentColor = colors.onPrimary,
            ),
            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp),
        ) {
            if (isSubmitting) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = colors.onPrimary,
                )
                Spacer(Modifier.width(8.dp))
                Text("در حال ثبت حواله...", style = MaterialTheme.typography.labelLarge)
            } else {
                Icon(
                    imageVector = AppIcons.Check,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = when {
                        isVoucherLocked -> "حواله نهایی شده (قفل)"
                        isDelayed -> "ثبت نهایی با تأخیر"
                        else -> "ثبت نهایی حواله شیفت"
                    },
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DelayedEntryDatePicker(
    isDelayed: Boolean,
    today: LocalDate,
    selectedDate: LocalDate,
    selectedSlot: ShiftSlot,
    enabled: Boolean = true,
    onDelayedChange: (Boolean) -> Unit,
    onDateChange: (LocalDate) -> Unit,
    onSlotChange: (ShiftSlot) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val surfaces = AppThemeTokens.surfaceColors
    val status = AppThemeTokens.statusColors
    val controlBorder = dispatchControlBorder()
    val containerBorder = status.lowBorder ?: status.lowContent.copy(alpha = 0.35f)

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = status.lowContainer,
        contentColor = status.lowContent,
        border = BorderStroke(1.dp, containerBorder),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .toggleable(
                        value = isDelayed,
                        enabled = enabled,
                        role = Role.Switch,
                        onValueChange = onDelayedChange,
                    )
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = AppIcons.History,
                    contentDescription = null,
                    tint = status.lowContent,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = "ثبت با تأخیر (تاریخ یا شیفت قبلی)",
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium,
                    color = status.lowContent,
                )
                Switch(
                    checked = isDelayed,
                    onCheckedChange = null,
                    enabled = enabled,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = colors.onPrimary,
                        checkedTrackColor = colors.primary,
                        uncheckedThumbColor = colors.onSurfaceVariant,
                        uncheckedTrackColor = surfaces.tile,
                        uncheckedBorderColor = controlBorder,
                    ),
                )
            }

            if (isDelayed) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        listOf(
                            "دیروز" to today.minus(1, DateTimeUnit.DAY),
                            "پریروز" to today.minus(2, DateTimeUnit.DAY),
                            "امروز" to today,
                        ).forEach { (label, target) ->
                            val selected = selectedDate == target
                            Surface(
                                onClick = { onDateChange(target) },
                                enabled = enabled,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(8.dp),
                                color = if (selected) colors.primary else surfaces.cardPure,
                                contentColor = if (selected) colors.onPrimary else colors.onSurface,
                                border = BorderStroke(
                                    width = 1.dp,
                                    color = if (selected) colors.primary else status.lowBorder ?: controlBorder,
                                ),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .heightIn(min = 44.dp)
                                        .padding(horizontal = 4.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        textAlign = TextAlign.Center,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = surfaces.cardPure,
                        border = BorderStroke(1.dp, status.lowBorder ?: controlBorder),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Surface(
                                onClick = { onDateChange(selectedDate.minus(1, DateTimeUnit.DAY)) },
                                enabled = enabled,
                                shape = RoundedCornerShape(6.dp),
                                color = surfaces.tile,
                                contentColor = colors.onSurface,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .heightIn(min = 44.dp)
                                        .padding(horizontal = 12.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text("روز قبل", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                            Text(
                                text = formatShiftDate(selectedDate.toString()),
                                modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = colors.onSurface,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                            )
                            Surface(
                                onClick = { onDateChange(selectedDate.plus(1, DateTimeUnit.DAY)) },
                                enabled = enabled && selectedDate < today,
                                shape = RoundedCornerShape(6.dp),
                                color = surfaces.tile,
                                contentColor = colors.onSurface,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .heightIn(min = 44.dp)
                                        .padding(horizontal = 12.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text("روز بعد", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }

                    ShiftSlotSelector(
                        selectedSlot = selectedSlot,
                        enabled = enabled,
                        onSelect = onSlotChange,
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = AppIcons.Warning,
                            contentDescription = null,
                            tint = status.lowContent,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = "پیش از افزودن اقلام، تاریخ و شیفت حواله را بررسی کنید.",
                            style = MaterialTheme.typography.labelSmall,
                            color = status.lowContent,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MobileStickyDraftBar(
    shiftLabel: String,
    lineCount: Int,
    itemNames: String = "",
    onOpenDraft: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val surfaces = AppThemeTokens.surfaceColors
    val dark = LocalIsDarkTheme.current
    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = 16.dp, end = 16.dp, bottom = 16.dp, top = 4.dp),
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = colors.primary,
            contentColor = colors.onPrimary,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = colors.onPrimary.copy(alpha = 0.15f),
                    contentColor = colors.onPrimary,
                    modifier = Modifier.size(36.dp),
                ) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = AppIcons.ReceiptLong,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    Text(
                        text = if (lineCount == 0) {
                            "حواله فعلی خالی است"
                        } else {
                            "${toPersianDigits(lineCount.toString())} قلم در رسید"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = colors.onPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = if (lineCount > 0 && itemNames.isNotBlank()) itemNames else shiftLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onPrimary.copy(alpha = 0.85f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Surface(
                    onClick = onOpenDraft,
                    shape = RoundedCornerShape(12.dp),
                    color = if (dark) colors.surface else surfaces.cardPure,
                    contentColor = if (dark) colors.onSurface else colors.onPrimaryContainer,
                    border = if (dark) BorderStroke(1.dp, surfaces.outline) else null,
                ) {
                    Row(
                        modifier = Modifier
                            .heightIn(min = 44.dp)
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = "مشاهده رسید",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                        )
                        Icon(
                            imageVector = AppIcons.ArrowBack,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }
    }
}
