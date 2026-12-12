package org.example.project.ui.screen

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.example.project.domain.model.CatalogItem
import org.example.project.domain.util.formatQuantity
import org.example.project.domain.util.parsePositiveNumber
import org.example.project.domain.util.toPersianDigits
import org.example.project.platform.pickTextFile
import org.example.project.ui.components.AppIcons
import org.example.project.ui.components.InlineFeedbackBanner
import org.example.project.ui.components.RasadCard
import org.example.project.ui.components.rasadFieldColors
import org.example.project.ui.state.AdminInventoryActions
import org.example.project.ui.state.AdminInventoryState
import org.example.project.ui.state.CatalogEditorState

@Composable
internal fun AdminInventoryTab(
    admin: AdminInventoryState,
    actions: AdminInventoryActions,
    bulkStockActions: BulkStockActions,
    isAdjusting: Boolean,
    isCompact: Boolean,
    horizontal: Dp,
    supervisorDirectory: @Composable () -> Unit,
) {
    var pickerMessage by remember { mutableStateOf<String?>(null) }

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
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "مدیریت کالاهای شعبه",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "${toPersianDigits(admin.items.size.toString())} کالا در فهرست این شعبه",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = actions.onCreateItem,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    Icon(
                        imageVector = AppIcons.Add,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("کالای جدید", style = MaterialTheme.typography.labelLarge)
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
            items(admin.items, key = { it.id }) { item ->
                AdminItemCard(
                    item = item,
                    isToggling = admin.togglingItemId == item.id,
                    actions = actions,
                )
            }
        } else {
            item {
                AdminItemsTable(
                    items = admin.items,
                    togglingItemId = admin.togglingItemId,
                    actions = actions,
                )
            }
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

    RasadCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "ورود گروهی از فایل",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "قالب CSV یا TSV با ستون‌های sku، name و unit",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(onClick = { expanded = !expanded }, shape = RoundedCornerShape(8.dp)) {
                Text(if (expanded) "بستن" else "باز کردن")
                Spacer(Modifier.width(4.dp))
                Icon(
                    imageVector = if (expanded) AppIcons.ChevronUp else AppIcons.ChevronDown,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
            }
        }

        if (expanded) {
            Spacer(Modifier.height(10.dp))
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
                shape = RoundedCornerShape(10.dp),
                textStyle = MaterialTheme.typography.bodySmall,
                colors = OutlinedTextFieldDefaults.colors(
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                ),
            )

            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = onPickFile,
                    shape = RoundedCornerShape(10.dp),
                    enabled = !admin.isParsing && !admin.isCommitting,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = AppIcons.Download,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("انتخاب فایل", style = MaterialTheme.typography.labelLarge)
                }
                Button(
                    onClick = actions.onParseImport,
                    shape = RoundedCornerShape(10.dp),
                    enabled = admin.importText.isNotBlank() && !admin.isParsing && !admin.isCommitting,
                    modifier = Modifier.weight(1f),
                ) {
                    if (admin.isParsing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(15.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                    } else {
                        Icon(
                            imageVector = AppIcons.Search,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                    Text("بررسی فایل", style = MaterialTheme.typography.labelLarge)
                }
            }

            TextButton(
                onClick = { showHelp = !showHelp },
                contentPadding = PaddingValues(horizontal = 0.dp, vertical = 2.dp),
                shape = RoundedCornerShape(8.dp),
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
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Spacer(Modifier.height(8.dp))
                ImportPreviewSummary(preview)
                if (preview.canCommit) {
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = actions.onCommitImport,
                        enabled = !admin.isCommitting,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        if (admin.isCommitting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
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
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

@Composable
private fun ImportHelp() {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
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

@Composable
private fun AdminItemsTable(
    items: List<CatalogItem>,
    togglingItemId: String?,
    actions: AdminInventoryActions,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            ) {
                TableHeaderCell("کالا", 2.2f)
                TableHeaderCell("کد", 1.2f)
                TableHeaderCell("واحد", 1.1f)
                TableHeaderCell("حداقل موجودی", 1.3f)
                TableHeaderCell("وضعیت", 0.9f)
                TableHeaderCell("عملیات", 1.7f)
            }
            items.forEachIndexed { index, item ->
                AdminItemRow(
                    item = item,
                    alternate = index % 2 == 1,
                    isToggling = togglingItemId == item.id,
                    actions = actions,
                )
                if (index < items.lastIndex) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
                }
            }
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
    alternate: Boolean,
    isToggling: Boolean,
    actions: AdminInventoryActions,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                if (!item.isActive) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                else if (alternate) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f)
                else MaterialTheme.colorScheme.surface,
            )
            .padding(horizontal = 16.dp, vertical = 10.dp),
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
                text = item.category,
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
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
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
    RasadCard(
        modifier = Modifier.fillMaxWidth(),
        containerColor = if (item.isActive) {
            MaterialTheme.colorScheme.surface
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = item.category,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(8.dp))
            ActiveBadge(isActive = item.isActive)
        }

        Spacer(Modifier.height(8.dp))
        Text(
            text = "کد: ${item.sku.orEmpty().ifBlank { "—" }} • واحد: ${item.baseUnit} • حداقل موجودی: ${toPersianDigits(formatQuantity(item.safetyStockBase))}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
                onClick = { actions.onEditItem(item) },
                shape = RoundedCornerShape(9.dp),
                modifier = Modifier.weight(1f),
            ) {
                Icon(
                    imageVector = AppIcons.Tune,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp),
                )
                Spacer(Modifier.width(5.dp))
                Text("ویرایش", style = MaterialTheme.typography.labelLarge)
            }
            OutlinedButton(
                onClick = { actions.onToggleItemActive(item) },
                enabled = !isToggling,
                shape = RoundedCornerShape(9.dp),
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    text = if (item.isActive) "غیرفعال کردن" else "فعال کردن",
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}

@Composable
private fun ActiveBadge(isActive: Boolean) {
    val container = if (isActive) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceVariant
    }
    val content = if (isActive) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = container,
        contentColor = content,
    ) {
        Text(
            text = if (isActive) "فعال" else "غیرفعال",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
        )
    }
}

@Composable
private fun CatalogPresetEditor(editor: CatalogEditorState, actions: AdminInventoryActions) {
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    Text(
        text = "واحدهای شمارش سریع (پریست)",
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface,
    )
    if (editor.presets.isEmpty()) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Text(
                text = "هنوز پریستی برای این کالا ثبت نشده است.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            )
        }
    } else {
        editor.presets.forEach { preset ->
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = preset.label,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = toPersianDigits(formatQuantity(preset.multiplierToBase)) + " در واحد پایه",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(
                        onClick = { actions.onDeletePreset(preset.id) },
                        enabled = !editor.isBusy,
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    ) { Text("حذف") }
                }
            }
        }
    }
    OutlinedTextField(
        value = editor.presetLabel,
        onValueChange = actions.onPresetLabelChange,
        label = { Text("نام پریست") },
        singleLine = true,
        shape = RoundedCornerShape(10.dp),
        colors = rasadFieldColors(),
        enabled = !editor.isBusy,
        modifier = Modifier.fillMaxWidth(),
    )
    OutlinedTextField(
        value = editor.presetMultiplier,
        onValueChange = actions.onPresetMultiplierChange,
        label = { Text("ضریب تبدیل به واحد پایه") },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        singleLine = true,
        shape = RoundedCornerShape(10.dp),
        colors = rasadFieldColors(),
        enabled = !editor.isBusy,
        modifier = Modifier.fillMaxWidth(),
    )
    editor.presetError?.let {
        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
    }
    OutlinedButton(
        onClick = actions.onAddPreset,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.primary),
        contentPadding = PaddingValues(vertical = 12.dp),
        enabled = !editor.isBusy && editor.presetLabel.isNotBlank() &&
            parsePositiveNumber(editor.presetMultiplier) != null,
        modifier = Modifier.fillMaxWidth(),
    ) {
        if (editor.isChangingPresets) {
            CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.primary,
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
        Text("افزودن پریست", style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun CatalogEditorDialog(
    editor: CatalogEditorState,
    actions: AdminInventoryActions,
) {
    AlertDialog(
        onDismissRequest = { if (!editor.isBusy) actions.onCancelEditor() },
        shape = RoundedCornerShape(18.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text(
                text = if (editor.isEditing) "ویرایش کالا" else "کالای جدید",
                style = MaterialTheme.typography.titleMedium,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 480.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = editor.sku,
                    onValueChange = actions.onSkuChange,
                    label = { Text("کد کالا (SKU)") },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    colors = rasadFieldColors(),
                    enabled = !editor.isBusy,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = editor.nameFa,
                    onValueChange = actions.onNameChange,
                    label = { Text("نام کالا") },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    colors = rasadFieldColors(),
                    enabled = !editor.isBusy,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = editor.unit,
                        onValueChange = actions.onUnitChange,
                        label = { Text("واحد") },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        colors = rasadFieldColors(),
                        enabled = !editor.isBusy,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = editor.category,
                        onValueChange = actions.onCategoryChange,
                        label = { Text("دسته‌بندی") },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        colors = rasadFieldColors(),
                        enabled = !editor.isBusy,
                        modifier = Modifier.weight(1f),
                    )
                }
                OutlinedTextField(
                    value = editor.minStock,
                    onValueChange = actions.onMinStockChange,
                    label = { Text("حداقل موجودی") },
                    suffix = {
                        Text(
                            text = editor.unit,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = RoundedCornerShape(10.dp),
                    colors = rasadFieldColors(),
                    enabled = !editor.isBusy,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "کالا فعال باشد",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Switch(
                        checked = editor.isActive,
                        onCheckedChange = actions.onActiveChange,
                        enabled = !editor.isBusy,
                    )
                }
                if (editor.isEditing) CatalogPresetEditor(editor, actions)
            }
        },
        confirmButton = {
            Button(
                onClick = actions.onSaveItem,
                enabled = !editor.isBusy,
                shape = RoundedCornerShape(10.dp),
            ) {
                if (editor.isSaving) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text("ذخیره")
            }
        },
        dismissButton = {
            TextButton(
                onClick = actions.onCancelEditor,
                enabled = !editor.isBusy,
            ) {
                Text("انصراف")
            }
        },
    )
}
