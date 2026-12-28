package org.example.project.ui.screen

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import org.example.project.domain.model.CatalogItem
import org.example.project.domain.util.UnitPresetValidationResult
import org.example.project.domain.util.formatConversionQuantity
import org.example.project.domain.util.formatQuantity
import org.example.project.domain.util.normalizeSearchText
import org.example.project.domain.util.presetDefinitionPreviewText
import org.example.project.domain.util.sortedPresets
import org.example.project.domain.util.toPersianDigits
import org.example.project.domain.util.validateUnitPresetInput
import org.example.project.platform.pickTextFile
import org.example.project.theme.AppThemeTokens
import org.example.project.ui.components.AppIcons
import org.example.project.ui.components.InlineFeedbackBanner
import org.example.project.ui.components.RasadCard
import org.example.project.ui.components.rasadFieldColors
import org.example.project.ui.state.AdminInventoryActions
import org.example.project.ui.state.AdminInventoryState
import org.example.project.ui.state.CatalogEditorState

internal fun filterAdminItems(items: List<CatalogItem>, query: String): List<CatalogItem> {
    fun searchKey(text: String) = normalizeSearchText(text).filterNot { it.isWhitespace() || it == '\u200C' }
    val key = searchKey(query)
    if (key.isEmpty()) return items
    return items.filter { key in searchKey(it.name) || key in searchKey(it.category) }
}

@Composable
internal fun AdminInventoryTab(
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    admin: AdminInventoryState,
    actions: AdminInventoryActions,
    bulkStockActions: BulkStockActions,
    isAdjusting: Boolean,
    isCompact: Boolean,
    horizontal: Dp,
    supervisorDirectory: @Composable () -> Unit,
) {
    var pickerMessage by remember { mutableStateOf<String?>(null) }
    val visibleItems = remember(admin.items, searchQuery) { filterAdminItems(admin.items, searchQuery) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = horizontal),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 24.dp),
    ) {
        item { supervisorDirectory() }
        bulkStockSection(admin.bulkStock, isAdjusting, bulkStockActions)
        item {
            val colors = MaterialTheme.colorScheme
            val surfaces = AppThemeTokens.surfaceColors
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "مدیریت کالاهای شعبه",
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = surfaces.tile,
                            contentColor = colors.onSurfaceVariant,
                        ) {
                            Text(
                                text = "${toPersianDigits(admin.items.size.toString())} کالا",
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                    }
                    Text(
                        text = "فهرست کالاهای ثبت‌شده در این شعبه",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant,
                    )
                }
                OutlinedButton(
                    onClick = actions.onCreateItem,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, surfaces.outline),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = surfaces.cardPure,
                        contentColor = colors.onSurface,
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier.heightIn(min = 44.dp),
                ) {
                    Icon(
                        imageVector = AppIcons.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("کالای جدید", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                }
            }
        }

        val localMessage = pickerMessage
        if (localMessage != null) {
            item {
                InlineFeedbackBanner(
                    message = localMessage,
                    isError = true,
                    onDismiss = { pickerMessage = null },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        item {
            ImportPanel(
                admin = admin,
                actions = actions,
                isCompact = isCompact,
                onPickFile = {
                    val launched = pickTextFile { text ->
                        if (text == null) {
                            pickerMessage = "خواندن فایل ناموفق بود یا فایلی انتخاب نشد."
                        } else {
                            pickerMessage = null
                            actions.onImportTextChange(text)
                        }
                    }
                    if (!launched) {
                        pickerMessage = "انتخاب فایل در این محیط پشتیبانی نمی‌شود."
                    }
                },
            )
        }

        item { CatalogSearchField(searchQuery, onSearchChange) }

        if (admin.isLoading && admin.items.isEmpty()) {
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
        } else if (searchQuery.isNotBlank() && visibleItems.isEmpty()) {
            item {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = "کالایی با این جستجو پیدا نشد.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TextButton(onClick = { onSearchChange("") }) {
                        Text("پاک کردن جستجو")
                    }
                }
            }
        } else if (admin.items.isEmpty()) {
            item {
                RasadCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "هنوز کالایی برای این شعبه ثبت نشده است. یک کالای جدید بسازید یا فهرست را وارد کنید.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        } else if (isCompact) {
            items(visibleItems, key = { it.id }) { item ->
                AdminItemCard(
                    item = item,
                    isToggling = admin.togglingItemId == item.id,
                    actions = actions,
                )
            }
        } else {
            adminItemsTable(
                items = visibleItems,
                togglingItemId = admin.togglingItemId,
                actions = actions,
            )
        }
    }

    val editor = admin.editor
    if (editor != null) {
        CatalogEditorDialog(
            editor = editor,
            actions = actions,
        )
    }
}

@Composable
private fun ImportPanel(
    admin: AdminInventoryState,
    actions: AdminInventoryActions,
    isCompact: Boolean,
    onPickFile: () -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(admin.importText.isNotBlank() || admin.preview != null) }
    val preview = admin.preview
    var showHelp by rememberSaveable { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val surfaces = AppThemeTokens.surfaceColors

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
                Icon(
                    imageVector = AppIcons.ReceiptLong,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = colors.onSurfaceVariant,
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "ورود گروهی از فایل",
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.onSurface,
                    )
                    Text(
                        text = "قالب CSV یا TSV با ستون‌های sku، name و unit",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            OutlinedButton(
                onClick = { expanded = !expanded },
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, surfaces.outline),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = surfaces.tile,
                    contentColor = colors.onSurface,
                ),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                modifier = Modifier.heightIn(min = 44.dp),
            ) {
                Text(if (expanded) "بستن" else "باز کردن", style = MaterialTheme.typography.labelSmall)
                Spacer(Modifier.width(4.dp))
                Icon(
                    imageVector = if (expanded) AppIcons.ChevronUp else AppIcons.ChevronDown,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
            }
        }

        if (expanded) {
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = admin.importText,
                onValueChange = actions.onImportTextChange,
                label = { Text("محتوای فایل") },
                placeholder = { Text("sku,name,unit,min_stock,is_active,category") },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 120.dp, max = 220.dp),
                minLines = 4,
                maxLines = 8,
                shape = RoundedCornerShape(12.dp),
                textStyle = MaterialTheme.typography.bodySmall,
                colors = rasadFieldColors(),
            )

            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = onPickFile,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, surfaces.outline),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = surfaces.tile,
                        contentColor = colors.onSurface,
                    ),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                    enabled = !admin.isParsing && !admin.isCommitting,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 44.dp),
                ) {
                    Icon(
                        imageVector = AppIcons.Download,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "انتخاب فایل",
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Button(
                    onClick = actions.onParseImport,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                    enabled = admin.importText.isNotBlank() && !admin.isParsing && !admin.isCommitting,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 44.dp),
                ) {
                    if (admin.isParsing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = colors.onPrimary,
                        )
                    } else {
                        Icon(
                            imageVector = AppIcons.Search,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "بررسی فایل",
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            TextButton(
                onClick = { showHelp = !showHelp },
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.heightIn(min = 44.dp),
            ) {
                Text(
                    text = if (showHelp) "پنهان کردن راهنما" else "راهنمای ستون‌ها",
                    style = MaterialTheme.typography.labelMedium,
                )
            }

            if (showHelp) {
                ImportHelp()
            }

            if (preview != null) {
                Spacer(Modifier.height(8.dp))
                HorizontalDivider(color = surfaces.outline)
                Spacer(Modifier.height(8.dp))
                ImportPreviewSummary(preview)
                if (preview.canCommit) {
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = actions.onCommitImport,
                        enabled = !admin.isCommitting,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                    ) {
                        if (admin.isCommitting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = colors.onPrimary,
                            )
                            Spacer(Modifier.width(8.dp))
                        }
                        Text(
                            text = "ثبت ${toPersianDigits(preview.commitRowCount.toString())} کالا",
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }

            val lastCount = admin.lastCommitCount
            if (lastCount != null) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "آخرین ثبت گروهی: ${toPersianDigits(lastCount.toString())} کالا",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.primary,
                )
            }
        }
    }
}

@Composable
private fun ImportHelp() {
    val surfaces = AppThemeTokens.surfaceColors
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = surfaces.tile,
        border = BorderStroke(1.dp, surfaces.outline),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = "ستون‌های اجباری: sku، name، unit",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "ستون‌های اختیاری: min_stock (پیش‌فرض ۰)، is_active (پیش‌فرض true)، category (پیش‌فرض عمومی)",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = "sku,name,unit,min_stock,is_active,category\nMILK-001,شیر پرچرب,میلی‌لیتر,5000,true,لبنیات",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun ImportPreviewSummary(preview: org.example.project.domain.model.CatalogImportPreview) {
    val delimiterLabel = when (preview.delimiter) {
        ',' -> "کاما"
        '\t' -> "تب"
        ';' -> "نقطه‌ویرگول"
        else -> preview.delimiter.toString()
    }
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(
            text = "نتیجه بررسی: ${toPersianDigits(preview.totalDataRows.toString())} سطر داده، جداکننده $delimiterLabel",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PreviewStat("جدید", preview.validNew.size, MaterialTheme.colorScheme.primary)
            PreviewStat("به‌روزرسانی", preview.validUpdates.size, MaterialTheme.colorScheme.secondary)
            PreviewStat("نامعتبر", preview.invalidRows.size, MaterialTheme.colorScheme.error)
        }
        preview.globalErrors.forEach { error ->
            Text(
                text = error,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        if (preview.invalidRows.isNotEmpty()) {
            Text(
                text = "سطرهای نامعتبر (حداکثر ۸ مورد نمایش داده می‌شود):",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.error,
            )
            preview.invalidRows.take(8).forEach { row ->
                Text(
                    text = "سطر ${toPersianDigits(row.rowNumber.toString())}: ${row.reasons.joinToString("؛ ")}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (preview.invalidRows.size > 8) {
                Text(
                    text = "و ${toPersianDigits((preview.invalidRows.size - 8).toString())} سطر نامعتبر دیگر",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun PreviewStat(label: String, count: Int, color: Color) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = color.copy(alpha = 0.12f),
        contentColor = color,
    ) {
        Text(
            text = "$label: ${toPersianDigits(count.toString())}",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
        )
    }
}

private fun LazyListScope.adminItemsTable(
    items: List<CatalogItem>,
    togglingItemId: String?,
    actions: AdminInventoryActions,
) {
    item(key = "admin-table-header") {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                TableHeaderCell("کالا", 2.2f)
                TableHeaderCell("کد", 1.2f)
                TableHeaderCell("واحد", 1.1f)
                TableHeaderCell("حداقل موجودی", 1.3f)
                TableHeaderCell("وضعیت", 0.9f)
                TableHeaderCell("عملیات", 1.7f)
            }
        }
    }
    items(items, key = { it.id }) { item ->
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            color = if (item.isActive) {
                MaterialTheme.colorScheme.surface
            } else {
                AppThemeTokens.surfaceColors.tile
            },
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            AdminItemRow(
                item = item,
                isToggling = togglingItemId == item.id,
                actions = actions,
            )
        }
    }
}

@Composable
private fun RowScope.TableHeaderCell(label: String, weight: Float) {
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
private fun AdminItemRow(
    item: CatalogItem,
    isToggling: Boolean,
    actions: AdminInventoryActions,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(2.2f)) {
            Text(
                text = item.name,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = if (item.presets.isEmpty()) {
                    item.category
                } else {
                    "${item.category} • ${toPersianDigits(item.presets.size.toString())} پریست"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = item.sku.orEmpty().ifBlank { "—" },
            style = MaterialTheme.typography.bodySmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1.2f),
        )
        Text(
            text = item.baseUnit,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1.1f),
        )
        Text(
            text = toPersianDigits(formatQuantity(item.safetyStockBase)),
            style = MaterialTheme.typography.bodySmall,
            maxLines = 1,
            modifier = Modifier.weight(1.3f),
        )
        Box(modifier = Modifier.weight(0.9f)) {
            ActiveBadge(isActive = item.isActive)
        }
        Row(
            modifier = Modifier.weight(1.7f),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(
                onClick = { actions.onEditItem(item) },
                shape = RoundedCornerShape(8.dp),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                modifier = Modifier.heightIn(min = 44.dp),
            ) {
                Icon(
                    imageVector = AppIcons.Tune,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text("ویرایش", style = MaterialTheme.typography.labelSmall)
            }
            TextButton(
                onClick = { actions.onToggleItemActive(item) },
                enabled = !isToggling,
                shape = RoundedCornerShape(8.dp),
                colors = ButtonDefaults.textButtonColors(
                    contentColor = if (item.isActive) {
                        AppThemeTokens.statusColors.criticalContent
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                ),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                modifier = Modifier.heightIn(min = 44.dp),
            ) {
                Text(
                    text = if (item.isActive) "غیرفعال" else "فعال",
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
    }
}

@Composable
private fun AdminItemCard(
    item: CatalogItem,
    isToggling: Boolean,
    actions: AdminInventoryActions,
) {
    val colors = MaterialTheme.colorScheme
    val surfaces = AppThemeTokens.surfaceColors
    val status = AppThemeTokens.statusColors
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = if (item.isActive) surfaces.card else surfaces.tile,
        border = BorderStroke(1.dp, surfaces.outline),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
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
                    ActiveBadge(isActive = item.isActive)
                }
                Text(
                    text = "${item.sku.orEmpty().ifBlank { "—" }} • ${item.category} • واحد: ${item.baseUnit}",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                )
                Text(
                    text = buildString {
                        append("حداقل موجودی: ")
                        append(toPersianDigits(formatQuantity(item.safetyStockBase)))
                        if (item.presets.isNotEmpty()) {
                            append(" • ")
                            append(toPersianDigits(item.presets.size.toString()))
                            append(" پریست")
                        }
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = { actions.onEditItem(item) },
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, surfaces.outline),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = surfaces.tile,
                        contentColor = colors.onSurface,
                    ),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 44.dp),
                ) {
                    Text("ویرایش", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                }
                OutlinedButton(
                    onClick = { actions.onToggleItemActive(item) },
                    enabled = !isToggling,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, surfaces.outline),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = surfaces.cardPure,
                        contentColor = if (item.isActive) status.criticalContent else colors.primary,
                    ),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 44.dp),
                ) {
                    Text(
                        text = if (item.isActive) "غیرفعال کردن" else "فعال کردن",
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun ActiveBadge(isActive: Boolean) {
    val status = AppThemeTokens.statusColors
    val surfaces = AppThemeTokens.surfaceColors
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = if (isActive) status.healthyContainer else surfaces.card,
        contentColor = if (isActive) status.healthyContent else colors.onSurfaceVariant,
        border = if (isActive) null else BorderStroke(1.dp, surfaces.outline),
    ) {
        Text(
            text = if (isActive) "فعال" else "غیرفعال",
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun CatalogPresetEditor(editor: CatalogEditorState, actions: AdminInventoryActions) {
    val colors = MaterialTheme.colorScheme
    val surfaces = AppThemeTokens.surfaceColors
    val status = AppThemeTokens.statusColors
    val orderedPresets = editor.presets.sortedPresets()
    val isEditingPreset = editor.editingPresetId != null
    val baseUnit = editor.unit.trim().ifBlank { "واحد پایه" }
    val hasTypedInput = editor.presetLabel.isNotBlank() || editor.presetMultiplier.isNotBlank()
    val liveValidation = if (hasTypedInput) {
        validateUnitPresetInput(
            rawLabel = editor.presetLabel,
            rawMultiplier = editor.presetMultiplier,
            existingPresets = orderedPresets,
            excludePresetId = editor.editingPresetId,
        )
    } else {
        null
    }
    val inlineValidationError = (liveValidation as? UnitPresetValidationResult.Invalid)?.message
    val canSubmitPreset = !editor.isBusy && liveValidation is UnitPresetValidationResult.Valid
    val livePreview = presetDefinitionPreviewText(
        rawLabel = editor.presetLabel,
        rawMultiplier = editor.presetMultiplier,
        baseUnit = baseUnit,
    )

    HorizontalDivider(color = surfaces.outline)
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "واحدهای شمارش سریع (پریست)",
            style = MaterialTheme.typography.labelLarge,
            color = colors.onSurface,
            modifier = Modifier.weight(1f),
        )
        if (isEditingPreset) {
            Text(
                text = "در حال ویرایش",
                style = MaterialTheme.typography.labelSmall,
                color = colors.primary,
            )
        }
    }

    if (orderedPresets.isEmpty()) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            color = surfaces.tile,
        ) {
            Text(
                text = "هنوز پریستی برای این کالا ثبت نشده است. با فرم زیر اولین پریست را بسازید.",
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            )
        }
    } else {
        orderedPresets.forEach { preset ->
            val isSelectedForEdit = editor.editingPresetId == preset.id
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = surfaces.tile,
                border = if (isSelectedForEdit) BorderStroke(1.dp, colors.primary) else null,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = preset.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "هر ۱ ${preset.label} = ${toPersianDigits(formatConversionQuantity(preset.multiplierToBase))} $baseUnit",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    TextButton(
                        onClick = { actions.onBeginEditPreset(preset) },
                        enabled = !editor.isBusy,
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        modifier = Modifier.heightIn(min = 44.dp),
                    ) { Text("ویرایش", style = MaterialTheme.typography.labelSmall) }
                    TextButton(
                        onClick = { actions.onDeletePreset(preset.id) },
                        enabled = !editor.isBusy,
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.textButtonColors(contentColor = status.criticalContent),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        modifier = Modifier.heightIn(min = 44.dp),
                    ) { Text("حذف", style = MaterialTheme.typography.labelSmall) }
                }
            }
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedTextField(
            value = editor.presetLabel,
            onValueChange = actions.onPresetLabelChange,
            label = { Text("نام پریست") },
            placeholder = { Text("مثلاً کارتن یا بسته") },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            colors = rasadFieldColors(),
            enabled = !editor.isBusy,
            modifier = Modifier.weight(1f),
        )
        val multiplierModifier = Modifier.weight(1f)
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            OutlinedTextField(
                value = editor.presetMultiplier,
                onValueChange = actions.onPresetMultiplierChange,
                label = { Text("ضریب تبدیل") },
                suffix = {
                    Text(
                        text = baseUnit,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant,
                    )
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                colors = rasadFieldColors(),
                enabled = !editor.isBusy,
                modifier = multiplierModifier,
            )
        }
    }

    if (livePreview != null) {
        Text(
            text = livePreview,
            style = MaterialTheme.typography.labelMedium,
            color = colors.primary,
        )
    }

    val serverError = editor.presetError
    if (serverError != null) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            color = status.criticalContainer,
            contentColor = status.criticalContent,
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
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = serverError,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    } else if (inlineValidationError != null) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = AppIcons.Warning,
                contentDescription = null,
                tint = colors.error,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = inlineValidationError,
                style = MaterialTheme.typography.labelSmall,
                color = colors.error,
                modifier = Modifier.weight(1f),
            )
        }
    }

    if (isEditingPreset) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(
                onClick = actions.onCancelEditPreset,
                enabled = !editor.isBusy,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, surfaces.outline),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = surfaces.tile,
                    contentColor = colors.onSurface,
                ),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 44.dp),
            ) {
                Text("انصراف ویرایش", style = MaterialTheme.typography.labelMedium, maxLines = 1)
            }
            OutlinedButton(
                onClick = actions.onSavePreset,
                enabled = canSubmitPreset,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, if (canSubmitPreset) colors.primary else surfaces.outline),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = surfaces.cardPure,
                    contentColor = colors.primary,
                ),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 44.dp),
            ) {
                if (editor.isChangingPresets) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = colors.primary,
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text("ذخیره تغییرات", style = MaterialTheme.typography.labelMedium, maxLines = 1)
            }
        }
    } else {
        OutlinedButton(
            onClick = actions.onSavePreset,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, surfaces.outline),
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = surfaces.cardPure,
                contentColor = colors.onSurface,
            ),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
            enabled = canSubmitPreset,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp),
        ) {
            if (editor.isChangingPresets) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = colors.primary,
                )
                Spacer(Modifier.width(8.dp))
            } else {
                Icon(
                    imageVector = AppIcons.Add,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(6.dp))
            }
            Text("افزودن پریست", style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun CatalogEditorDialog(
    editor: CatalogEditorState,
    actions: AdminInventoryActions,
) {
    val colors = MaterialTheme.colorScheme
    val surfaces = AppThemeTokens.surfaceColors
    val status = AppThemeTokens.statusColors
    val missingRequired = editor.sku.isBlank() || editor.nameFa.isBlank() || editor.unit.isBlank()

    Dialog(onDismissRequest = { if (!editor.isBusy) actions.onCancelEditor() }) {
        Surface(
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = surfaces.card,
            border = BorderStroke(1.dp, surfaces.outline),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 560.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = if (editor.isEditing) "ویرایش کالا" else "کالای جدید",
                        style = MaterialTheme.typography.headlineSmall,
                        color = colors.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    Surface(
                        onClick = { if (!editor.isBusy) actions.onCancelEditor() },
                        enabled = !editor.isBusy,
                        modifier = Modifier.size(44.dp),
                        shape = RoundedCornerShape(8.dp),
                        color = Color.Transparent,
                        contentColor = colors.onSurfaceVariant,
                    ) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = AppIcons.Close,
                                contentDescription = "بستن پنجره",
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }

                if (missingRequired) {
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
                            Icon(
                                imageVector = AppIcons.Warning,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = "کد، نام و واحد کالا الزامی است.",
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val skuModifier = Modifier.weight(1f)
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        OutlinedTextField(
                            value = editor.sku,
                            onValueChange = actions.onSkuChange,
                            label = { Text("کد کالا (SKU)") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            colors = rasadFieldColors(),
                            enabled = !editor.isBusy,
                            modifier = skuModifier,
                        )
                    }
                    OutlinedTextField(
                        value = editor.nameFa,
                        onValueChange = actions.onNameChange,
                        label = { Text("نام کالا") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = rasadFieldColors(),
                        enabled = !editor.isBusy,
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = editor.unit,
                        onValueChange = actions.onUnitChange,
                        label = { Text("واحد") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = rasadFieldColors(),
                        enabled = !editor.isBusy,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = editor.category,
                        onValueChange = actions.onCategoryChange,
                        label = { Text("دسته‌بندی") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = rasadFieldColors(),
                        enabled = !editor.isBusy,
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val minStockModifier = Modifier.weight(1f)
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        OutlinedTextField(
                            value = editor.minStock,
                            onValueChange = actions.onMinStockChange,
                            label = { Text("حداقل موجودی") },
                            suffix = {
                                Text(
                                    text = editor.unit,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.onSurfaceVariant,
                                )
                            },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            shape = RoundedCornerShape(12.dp),
                            colors = rasadFieldColors(),
                            enabled = !editor.isBusy,
                            modifier = minStockModifier,
                        )
                    }
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp),
                        shape = RoundedCornerShape(12.dp),
                        color = surfaces.tile,
                        border = BorderStroke(1.dp, surfaces.outline),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = "کالا فعال باشد",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.onSurface,
                                modifier = Modifier.weight(1f),
                            )
                            Switch(
                                checked = editor.isActive,
                                onCheckedChange = actions.onActiveChange,
                                enabled = !editor.isBusy,
                            )
                        }
                    }
                }
                if (editor.isEditing) {
                    CatalogPresetEditor(editor, actions)
                } else {
                    Text(
                        text = "پس از ذخیره کالا می‌توانید واحدهای شمارش سریع (پریست) تعریف کنید.",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = actions.onCancelEditor,
                        enabled = !editor.isBusy,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, surfaces.outline),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = surfaces.tile,
                            contentColor = colors.onSurface,
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp),
                    ) {
                        Text("انصراف", style = MaterialTheme.typography.labelLarge)
                    }
                    Button(
                        onClick = actions.onSaveItem,
                        enabled = !editor.isBusy,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp),
                    ) {
                        if (editor.isSaving) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = colors.onPrimary,
                            )
                            Spacer(Modifier.width(8.dp))
                        }
                        Text("ذخیره", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }
}
