package org.example.project.ui.screen

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.togetherWith
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import org.example.project.domain.model.ActiveShiftContext
import org.example.project.domain.model.CatalogItem
import org.example.project.domain.model.DispatchDraftLine
import org.example.project.domain.model.ShiftSlot
import org.example.project.domain.model.UnitPreset
import org.example.project.domain.util.formatQuantity
import org.example.project.domain.util.formatShiftDate
import org.example.project.domain.util.localShiftTime
import org.example.project.domain.util.parsePositiveNumber
import org.example.project.domain.util.toPersianDigits
import org.example.project.theme.AppThemeTokens
import org.example.project.ui.components.AppIcons
import org.example.project.ui.components.AppTopBar
import org.example.project.ui.components.InlineFeedbackBanner
import org.example.project.ui.components.RasadCard
import org.example.project.ui.components.RasadSegmentedSelector
import org.example.project.ui.state.SupervisorDraftState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SupervisorDispatchScreen(
    catalog: List<CatalogItem>,
    categories: List<String>,
    draft: SupervisorDraftState,
    isCatalogLoading: Boolean,
    errorMessage: String?,
    successMessage: String?,
    onRefresh: () -> Unit,
    onLogout: () -> Unit,
    onSearchChange: (String) -> Unit,
    onCategoryChange: (String?) -> Unit,
    onAddPreset: (CatalogItem, UnitPreset) -> Unit,
    onAddCustom: (CatalogItem, String) -> Unit,
    onRemoveDraftLine: (String) -> Unit,
    onDecreaseQuantity: (String) -> Unit,
    onNoteChange: (String) -> Unit,
    onUpdateDelayedEntry: (Boolean, String, ShiftSlot) -> Unit,
    onSubmit: () -> Unit,
    onClearMessages: () -> Unit,
    shiftHeader: @Composable () -> Unit = {},
) {
    val customInputs = remember { mutableStateMapOf<String, String>() }
    var showMobileDraftSheet by remember { mutableStateOf(false) }

    LaunchedEffect(draft.lastSubmittedDispatchId) {
        if (draft.lastSubmittedDispatchId != null) {
            showMobileDraftSheet = false
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            AppTopBar(
                roleLabel = null,
                isRefreshing = isCatalogLoading,
                onRefresh = onRefresh,
                onLogout = onLogout,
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
                            draft = draft,
                            isCatalogLoading = isCatalogLoading,
                            customInputs = customInputs,
                            onSearchChange = onSearchChange,
                            onCategoryChange = onCategoryChange,
                            onAddPreset = onAddPreset,
                            onAddCustom = onAddCustom,
                            onRemoveDraftLine = onRemoveDraftLine,
                            onDecreaseQuantity = onDecreaseQuantity,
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
                                    draftLines = draft.draftLines,
                                    note = draft.note,
                                    isSubmitting = draft.isSubmitting,
                                    onNoteChange = onNoteChange,
                                    onRemoveLine = onRemoveDraftLine,
                                    onUpdateDelayedEntry = onUpdateDelayedEntry,
                                    onSubmit = onSubmit,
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
                            draft = draft,
                            isCatalogLoading = isCatalogLoading,
                            customInputs = customInputs,
                            onSearchChange = onSearchChange,
                            onCategoryChange = onCategoryChange,
                            onAddPreset = onAddPreset,
                            onAddCustom = onAddCustom,
                            onRemoveDraftLine = onRemoveDraftLine,
                            onDecreaseQuantity = onDecreaseQuantity,
                        )

                        MobileStickyDraftBar(
                            shiftLabel = draft.shiftLabel,
                            lineCount = draft.draftLines.size,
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
            shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        ) {
            DraftReceiptContent(
                shiftLabel = draft.shiftLabel,
                shiftContext = draft.context,
                draftLines = draft.draftLines,
                note = draft.note,
                isSubmitting = draft.isSubmitting,
                onNoteChange = onNoteChange,
                onRemoveLine = onRemoveDraftLine,
                onUpdateDelayedEntry = onUpdateDelayedEntry,
                onSubmit = onSubmit,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CatalogWorkspaceColumn(
    modifier: Modifier,
    isWide: Boolean,
    catalog: List<CatalogItem>,
    categories: List<String>,
    draft: SupervisorDraftState,
    isCatalogLoading: Boolean,
    customInputs: MutableMap<String, String>,
    onSearchChange: (String) -> Unit,
    onCategoryChange: (String?) -> Unit,
    onAddPreset: (CatalogItem, UnitPreset) -> Unit,
    onAddCustom: (CatalogItem, String) -> Unit,
    onRemoveDraftLine: (String) -> Unit,
    onDecreaseQuantity: (String) -> Unit,
) {
    val chunkedCatalog = remember(catalog) { catalog.chunked(2) }
    val draftLinesByItemId = remember(draft.draftLines) { draft.draftLines.associateBy { it.itemId } }

    LazyColumn(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(
            top = if (isWide) 0.dp else 12.dp,
            bottom = if (isWide) 16.dp else 112.dp,
        ),
    ) {

        item {
            OutlinedTextField(
                value = draft.searchQuery,
                onValueChange = onSearchChange,
                placeholder = { Text("جستجوی نام کالا یا دسته‌بندی...") },
                leadingIcon = {
                    Icon(
                        imageVector = AppIcons.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                },
                trailingIcon = {
                    if (draft.searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchChange("") }) {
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
                modifier = Modifier.fillMaxWidth(),
            )
        }

        item {
            InventoryCategoryTags(categories, draft.categoryFilter, isWide, onCategoryChange)
        }

        if (isCatalogLoading && catalog.isEmpty()) {
            items(3) {
                RasadCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(12.dp)) {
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
                        Surface(
                            modifier = Modifier.fillMaxWidth().height(44.dp),
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                        ) {}
                    }
                }
            }
        } else if (catalog.isEmpty()) {
            item {
                RasadCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "کالایی مطابق فیلتر انتخاب‌شده یافت نشد.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                            draftLine = draftLinesByItemId[item.id],
                            customValue = customInputs[item.id] ?: "",
                            onCustomValueChange = { customInputs[item.id] = it },
                            onAddPreset = { preset -> onAddPreset(item, preset) },
                            onAddOne = { onAddCustom(item, "1") },
                            onAddCustom = {
                                val raw = customInputs[item.id].orEmpty().ifBlank { "1" }
                                onAddCustom(item, raw)
                                if (parsePositiveNumber(raw) != null) {
                                    customInputs[item.id] = ""
                                }
                            },
                            onDecreaseQuantity = { onDecreaseQuantity(item.id) },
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
                    draftLine = draftLinesByItemId[item.id],
                    customValue = customInputs[item.id] ?: "",
                    onCustomValueChange = { customInputs[item.id] = it },
                    onAddPreset = { preset -> onAddPreset(item, preset) },
                    onAddOne = { onAddCustom(item, "1") },
                    onAddCustom = {
                        val raw = customInputs[item.id].orEmpty().ifBlank { "1" }
                        onAddCustom(item, raw)
                        if (parsePositiveNumber(raw) != null) {
                            customInputs[item.id] = ""
                        }
                    },
                    onDecreaseQuantity = { onDecreaseQuantity(item.id) },
                    onRemoveFromDraft = { onRemoveDraftLine(item.id) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
internal fun ShiftSegmentedSelector(
    selectedShift: String,
    onShiftChange: (String) -> Unit,
) {
    RasadSegmentedSelector(
        options = SupervisorDraftState.SHIFT_OPTIONS,
        selected = selectedShift,
        label = { it },
        onSelect = onShiftChange,
    )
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
        CategoryFilterChip(category ?: "همه دسته‌ها", selected == category) { onSelect(category) }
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
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CatalogItemCard(
    item: CatalogItem,
    draftLine: DispatchDraftLine?,
    customValue: String,
    onCustomValueChange: (String) -> Unit,
    onAddPreset: (UnitPreset) -> Unit,
    onAddCustom: () -> Unit,
    onAddOne: () -> Unit,
    onRemoveFromDraft: () -> Unit,
    onDecreaseQuantity: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val statusColors = AppThemeTokens.statusColors
    val haptics = LocalHapticFeedback.current
    var feedbackTick by remember(item.id) { mutableStateOf(0) }
    var showAddedFeedback by remember(item.id) { mutableStateOf(false) }

    LaunchedEffect(feedbackTick) {
        if (feedbackTick > 0) {
            showAddedFeedback = true
            delay(1500.milliseconds)
            showAddedFeedback = false
        }
    }

    RasadCard(
        modifier = modifier,
        contentPadding = PaddingValues(12.dp),
    ) {
        Text(
            text = item.name,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(4.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "واحد پایه: ${item.baseUnit}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            ) {
                Text(
                    text = item.category,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    style = MaterialTheme.typography.labelSmall,
                )
            }
            if (draftLine != null) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = statusColors.healthyContainer,
                    contentColor = statusColors.healthyContent,
                ) {
                    Row(
                        Modifier.padding(start = 8.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        AnimatedVisibility(showAddedFeedback, enter = fadeIn(), exit = fadeOut()) {
                            Icon(AppIcons.Check, "اضافه شد", Modifier.size(14.dp))
                        }
                        Text(
                            text = "در رسید: ${toPersianDigits(formatQuantity(draftLine.quantityBase))} ${item.baseUnit}",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        IconButton(
                            onClick = onRemoveFromDraft,
                            colors = IconButtonDefaults.iconButtonColors(contentColor = MaterialTheme.colorScheme.error),
                            modifier = Modifier.size(28.dp),
                        ) {
                            Icon(AppIcons.Delete, "حذف از رسید", Modifier.size(15.dp))
                        }
                    }
                }
            }
        }

        if (item.presets.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                item.presets.forEach { preset ->
                    Surface(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            feedbackTick++
                            onAddPreset(preset)
                        },
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                        contentColor = MaterialTheme.colorScheme.primary,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = AppIcons.Add,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp),
                            )
                            Text(
                                text = preset.label,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val decreaseEnabled = draftLine != null
            Surface(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onDecreaseQuantity()
                },
                enabled = decreaseEnabled,
                modifier = Modifier.semantics { contentDescription = "کم کردن یک ${item.baseUnit}" },
                shape = RoundedCornerShape(10.dp),
                color = if (decreaseEnabled) {
                    MaterialTheme.colorScheme.surfaceVariant
                } else {
                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                },
                contentColor = if (decreaseEnabled) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                },
                border = BorderStroke(
                    width = 1.dp,
                    color = if (decreaseEnabled) {
                        MaterialTheme.colorScheme.outlineVariant
                    } else {
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                    },
                ),
            ) {
                Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                    Text("−", style = MaterialTheme.typography.titleLarge)
                }
            }
            OutlinedTextField(
                value = customValue,
                onValueChange = onCustomValueChange,
                trailingIcon = if (customValue.isNotBlank()) {
                    {
                        IconButton(onClick = {
                            if (parsePositiveNumber(customValue) != null) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                feedbackTick++
                            }
                            onAddCustom()
                        }) {
                            Icon(AppIcons.Check, "افزودن مقدار دلخواه", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                } else null,
                placeholder = {
                    Text(
                        text = "مقدار (${item.baseUnit})",
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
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

            Surface(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    feedbackTick++
                    onAddOne()
                },
                modifier = Modifier.semantics { contentDescription = "افزودن یک ${item.baseUnit}" },
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ) {
                Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                    Icon(imageVector = AppIcons.Add, contentDescription = null, modifier = Modifier.size(20.dp))
                }
            }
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
    onNoteChange: (String) -> Unit,
    onRemoveLine: (String) -> Unit,
    onUpdateDelayedEntry: (Boolean, String, ShiftSlot) -> Unit,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier,
) {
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
    val selectedSlot = shiftContext?.shiftSlot ?: ShiftSlot.atHour(now.hour)

    Column(
        modifier = modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "رسید حواله شیفت",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = shiftLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (isDelayed) {
                        DelayedEntryBadge("با تأخیر • ${formatShiftDate(selectedDate.toString())}")
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.primary,
            ) {
                Text(
                    text = "${toPersianDigits(draftLines.size.toString())} قلم",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                )
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        if (draftLines.isEmpty()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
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
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(28.dp),
                    )
                    Text(
                        text = "هنوز کالایی به حواله اضافه نشده است.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 260.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                draftLines.forEachIndexed { index, line ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = line.itemName,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "${line.displaySummary}  •  مجموع: ${toPersianDigits(formatQuantity(line.quantityBase))} ${line.baseUnit}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(
                            onClick = { onRemoveLine(line.itemId) },
                            colors = IconButtonDefaults.iconButtonColors(
                                contentColor = MaterialTheme.colorScheme.error,
                            ),
                            modifier = Modifier.size(34.dp),
                        ) {
                            Icon(
                                imageVector = AppIcons.Delete,
                                contentDescription = "حذف قلم",
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    if (index < draftLines.lastIndex) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
                    }
                }
            }
        }

        OutlinedTextField(
            value = note,
            onValueChange = onNoteChange,
            label = { Text("یادداشت شیفت (اختیاری)") },
            singleLine = false,
            maxLines = 2,
            shape = RoundedCornerShape(10.dp),
            colors = OutlinedTextFieldDefaults.colors(
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                focusedContainerColor = MaterialTheme.colorScheme.surface,
                unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                focusedBorderColor = MaterialTheme.colorScheme.primary,
            ),
            modifier = Modifier.fillMaxWidth(),
        )

        if (shiftContext != null) {
            DelayedEntryDatePicker(
                isDelayed = isDelayed,
                today = today,
                selectedDate = selectedDate,
                selectedSlot = selectedSlot,
                enabled = !isSubmitting,
                onDelayedChange = { enabled ->
                    val targetSlot = if (enabled) selectedSlot else shiftContext.confirmedDuring
                    onUpdateDelayedEntry(enabled, selectedDate.toString(), targetSlot)
                },
                onDateChange = { newDate ->
                    onUpdateDelayedEntry(true, newDate.toString(), selectedSlot)
                },
                onSlotChange = { newSlot ->
                    onUpdateDelayedEntry(true, selectedDate.toString(), newSlot)
                },
            )
        }

        Button(
            onClick = onSubmit,
            enabled = !isSubmitting && draftLines.isNotEmpty(),
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ),
            contentPadding = PaddingValues(vertical = 14.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (isSubmitting) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary,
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
                    text = if (isDelayed) "ثبت نهایی با تأخیر" else "ثبت نهایی حواله شیفت",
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
    val status = AppThemeTokens.statusColors
    val shape = RoundedCornerShape(12.dp)
    Surface(
        shape = shape,
        color = if (isDelayed) status.lowContainer else colors.surfaceVariant.copy(alpha = 0.65f),
        border = BorderStroke(
            width = 1.dp,
            color = if (isDelayed) status.lowContent.copy(alpha = 0.35f) else colors.outlineVariant,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .toggleable(
                    value = isDelayed,
                    enabled = enabled,
                    role = Role.Switch,
                    onValueChange = onDelayedChange,
                )
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "ثبت با تأخیر (تاریخ یا شیفت قبلی)",
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Medium,
                color = if (isDelayed) status.lowContent else colors.onSurface,
            )
            Switch(checked = isDelayed, onCheckedChange = null, enabled = enabled)
        }
    }
    if (isDelayed) {
        Surface(
            shape = shape,
            color = status.lowContainer,
            border = BorderStroke(1.dp, status.lowContent.copy(alpha = 0.3f)),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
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
                            shape = RoundedCornerShape(999.dp),
                            color = if (selected) colors.primary else colors.surface,
                            contentColor = if (selected) colors.onPrimary else colors.onSurface,
                            border = BorderStroke(
                                width = 1.dp,
                                color = if (selected) colors.primary else colors.outlineVariant,
                            ),
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = colors.surface,
                    border = BorderStroke(1.dp, colors.outlineVariant),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(
                            onClick = { onDateChange(selectedDate.minus(1, DateTimeUnit.DAY)) },
                            enabled = enabled,
                            shape = RoundedCornerShape(8.dp),
                        ) { Text("روز قبل", style = MaterialTheme.typography.labelMedium) }
                        Text(
                            text = formatShiftDate(selectedDate.toString()),
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = colors.onSurface,
                            textAlign = TextAlign.Center,
                        )
                        TextButton(
                            onClick = { onDateChange(selectedDate.plus(1, DateTimeUnit.DAY)) },
                            enabled = enabled && selectedDate < today,
                            shape = RoundedCornerShape(8.dp),
                        ) { Text("روز بعد", style = MaterialTheme.typography.labelMedium) }
                    }
                }
                RasadSegmentedSelector(
                    options = ShiftSlot.entries,
                    selected = selectedSlot,
                    label = { it.label },
                    onSelect = onSlotChange,
                    enabled = enabled,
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
                        text = "این حواله با برچسب «ثبت با تأخیر» در پنل مدیر ثبت می‌شود.",
                        style = MaterialTheme.typography.bodySmall,
                        color = status.lowContent,
                    )
                }
            }
        }
    }
}

@Composable
private fun MobileStickyDraftBar(
    shiftLabel: String,
    lineCount: Int,
    onOpenDraft: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val statusColors = AppThemeTokens.statusColors
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shadowElevation = 0.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (lineCount == 0) {
                    Text(
                        text = "حواله فعلی خالی است",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                } else {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = statusColors.healthyContainer,
                        contentColor = statusColors.healthyContent,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
                    ) {
                        Text(
                            text = "${toPersianDigits(lineCount.toString())} قلم در رسید",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                        )
                    }
                }
                Text(
                    text = shiftLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Button(
                onClick = onOpenDraft,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            ) {
                Text(
                    text = "مشاهده رسید",
                    style = MaterialTheme.typography.labelLarge,
                )
                AnimatedContent(
                    targetState = lineCount,
                    transitionSpec = { fadeIn(tween(130)) togetherWith fadeOut(tween(90)) },
                    label = "Draft item count",
                ) { count ->
                    if (count > 0) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Spacer(Modifier.width(8.dp))
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.22f),
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                            ) {
                                Text(
                                    text = toPersianDigits(count.toString()),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
