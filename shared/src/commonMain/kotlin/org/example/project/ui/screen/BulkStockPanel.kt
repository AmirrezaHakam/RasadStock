package org.example.project.ui.screen

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.example.project.domain.model.MovementType
import org.example.project.domain.model.toPersianLabel
import org.example.project.domain.util.BulkStockRow
import org.example.project.domain.util.formatQuantity
import org.example.project.domain.util.toPersianDigits
import org.example.project.platform.csvExportSuccessMessage
import org.example.project.platform.exportCsvFile
import org.example.project.platform.pickTextFile
import org.example.project.theme.AppThemeTokens
import org.example.project.ui.components.AppIcons
import org.example.project.ui.components.RasadCard
import org.example.project.ui.components.RasadSegmentedSelector
import org.example.project.ui.components.rasadFieldColors
import org.example.project.ui.state.BulkStockState

class BulkStockActions(
    val edit: (String, MovementType) -> Unit,
    val preview: () -> Unit,
    val commit: () -> Unit,
    val template: suspend () -> Result<String>,
)

internal fun LazyListScope.bulkStockSection(state: BulkStockState, isAdjusting: Boolean, actions: BulkStockActions) {
    item(key = "bulk-stock-controls") { BulkStockControls(state, isAdjusting, actions) }
    items(state.preview?.rows.orEmpty(), key = { "bulk-stock-row-${it.line}" }) { row ->
        BulkStockPreviewRow(row)
    }
}

@Composable
private fun BulkStockControls(state: BulkStockState, isAdjusting: Boolean, actions: BulkStockActions) {
    var feedback by remember { mutableStateOf<String?>(null) }
    var exporting by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val enabled = !isAdjusting && !state.isPreviewing
    val colors = MaterialTheme.colorScheme
    val surfaces = AppThemeTokens.surfaceColors

    RasadCard(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = "به‌روزرسانی گروهی موجودی",
                style = MaterialTheme.typography.titleMedium,
                color = colors.onSurface,
            )
            RasadSegmentedSelector(
                options = listOf(MovementType.AUDIT, MovementType.RESTOCK, MovementType.OPENING_BALANCE),
                selected = state.type,
                label = {
                    when (it) {
                        MovementType.AUDIT -> "شمارش انبار"
                        MovementType.RESTOCK -> "شارژ گروهی"
                        MovementType.OPENING_BALANCE -> "موجودی اولیه"
                        MovementType.WITHDRAWAL, MovementType.DISPATCH -> it.toPersianLabel()
                    }
                },
                onSelect = { if (enabled) actions.edit(state.text, it) },
                enabled = enabled,
            )
            Text(
                when (state.type) {
                    MovementType.AUDIT -> "مقدار شمارش‌شده، موجودی نهایی کالا است."
                    MovementType.OPENING_BALANCE -> "مقدار واردشده به‌عنوان موجودی اولیه ثبت می‌شود (مقدار ۰ برای کالای ناموجود مجاز است)."
                    else -> "مقدار واردشده به موجودی فعلی اضافه می‌شود."
                },
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    enabled = enabled,
                    onClick = {
                        feedback = null
                        val launched = pickTextFile { text ->
                            if (text == null) feedback = "فایل خوانده نشد یا فایلی انتخاب نشد."
                            else actions.edit(text, state.type)
                        }
                        if (!launched) feedback = "انتخاب فایل در این محیط در دسترس نیست."
                    },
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
                    Icon(
                        imageVector = AppIcons.ReceiptLong,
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
                OutlinedButton(
                    enabled = enabled && !exporting,
                    onClick = {
                        exporting = true
                        feedback = null
                        scope.launch {
                            try {
                                actions.template().onSuccess { csv ->
                                    if (exportCsvFile("stock-count-template.csv", csv)) {
                                        feedback = csvExportSuccessMessage
                                    } else {
                                        clipboard.setText(AnnotatedString(csv))
                                        feedback = "فایل نمونه در کلیپ‌بورد کپی شد."
                                    }
                                }.onFailure { feedback = it.message ?: "دریافت فایل نمونه ممکن نشد." }
                            } finally {
                                exporting = false
                            }
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, surfaces.outline),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = surfaces.cardPure,
                        contentColor = colors.onSurface,
                    ),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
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
                        text = "دانلود فایل نمونه شمارش",
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 2,
                        textAlign = TextAlign.Center,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "داده‌های Excel یا Google Sheets",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurface,
                )
                OutlinedTextField(
                    value = state.text,
                    onValueChange = { actions.edit(it, state.type) },
                    enabled = enabled,
                    placeholder = {
                        Text(
                            text = "کد کالا [Tab] مقدار جدید",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    },
                    supportingText = { Text("ستون‌ها: کد یا نام کالا، مقدار، یادداشت اختیاری") },
                    textStyle = MaterialTheme.typography.bodyMedium,
                    minLines = 4,
                    maxLines = 8,
                    shape = RoundedCornerShape(12.dp),
                    colors = rasadFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            feedback?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                )
            }
            val preview = state.preview
            if (preview != null && preview.rows.isNotEmpty()) {
                val changes = toPersianDigits(preview.changes.size.toString())
                val errors = toPersianDigits(preview.rows.count { it.error != null }.toString())
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = surfaces.tile,
                    border = BorderStroke(1.dp, surfaces.outline),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "تغییر قابل ثبت: $changes • سطر دارای خطا: $errors",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurface,
                        )
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = actions.preview,
                    enabled = enabled && state.text.isNotBlank(),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, surfaces.outline),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = surfaces.cardPure,
                        contentColor = colors.onSurface,
                    ),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp),
                ) {
                    Text(
                        text = if (state.isPreviewing) "در حال بررسی…" else "پیش‌نمایش",
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Button(
                    onClick = actions.commit,
                    enabled = enabled && preview?.canCommit == true,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp),
                ) {
                    Text(
                        text = "ثبت نهایی تغییرات",
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun BulkStockPreviewRow(row: BulkStockRow) {
    val colors = MaterialTheme.colorScheme
    val surfaces = AppThemeTokens.surfaceColors
    val status = AppThemeTokens.statusColors
    val delta = row.delta
    fun amount(value: Double) = toPersianDigits(formatQuantity(value))
    val item = row.item
    val hasError = row.error != null
    val container = if (hasError) status.criticalContainer else status.healthyContainer
    val content = if (hasError) status.criticalContent else status.healthyContent
    val borderColor = if (hasError) {
        status.criticalBorder ?: surfaces.outline
    } else {
        status.healthyBorder ?: surfaces.outline
    }
    val name = item?.name ?: row.identifier.ifBlank { "کالای نامشخص" }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = container,
        contentColor = content,
        border = BorderStroke(1.dp, borderColor),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = name,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (row.error != null) {
                    Text(
                        text = row.error,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                } else if (item != null) {
                    Text(
                        text = "کد کالا: ${item.sku.orEmpty().ifBlank { "—" }}",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (hasError) {
                Text(
                    text = item?.sku?.takeIf { it.isNotBlank() } ?: row.identifier.ifBlank { "—" },
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            } else {
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    if (row.newStock != null && delta != null) {
                        val deltaText = when {
                            row.currentStock == null -> "موجودی اولیه: \u2066${amount(delta)}\u2069"
                            delta > 0 -> "\u2066+${amount(delta)}\u2069"
                            delta < 0 -> "\u2066${amount(delta)}\u2069"
                            else -> "بدون تغییر"
                        }
                        Text(
                            text = "$deltaText ${item?.baseUnit.orEmpty()}",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                        )
                        Text(
                            text = "موجودی: ${amount(row.newStock)} ${item?.baseUnit.orEmpty()}",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}
