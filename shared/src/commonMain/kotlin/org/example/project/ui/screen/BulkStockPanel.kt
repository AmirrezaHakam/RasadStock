package org.example.project.ui.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.example.project.domain.model.MovementType
import org.example.project.domain.util.BulkStockRow
import org.example.project.domain.util.formatQuantity
import org.example.project.domain.util.toPersianDigits
import org.example.project.platform.csvExportSuccessMessage
import org.example.project.platform.exportCsvFile
import org.example.project.platform.pickTextFile
import org.example.project.theme.AppThemeTokens
import org.example.project.ui.components.RasadCard
import org.example.project.ui.components.RasadSegmentedSelector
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

    RasadCard(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("به‌روزرسانی گروهی موجودی", style = MaterialTheme.typography.titleMedium)
            RasadSegmentedSelector(
                options = listOf(MovementType.AUDIT, MovementType.RESTOCK),
                selected = state.type,
                label = { if (it == MovementType.AUDIT) "شمارش انبار" else "شارژ گروهی" },
                onSelect = { if (enabled) actions.edit(state.text, it) },
                enabled = enabled,
            )
            Text(
                if (state.type == MovementType.AUDIT) "مقدار شمارش‌شده، موجودی نهایی کالا است."
                else "مقدار واردشده به موجودی فعلی اضافه می‌شود.",
                style = MaterialTheme.typography.bodySmall,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(enabled = enabled, onClick = {
                    feedback = null
                    val launched = pickTextFile { text ->
                        if (text == null) feedback = "فایل خوانده نشد یا فایلی انتخاب نشد."
                        else actions.edit(text, state.type)
                    }
                    if (!launched) feedback = "انتخاب فایل در این محیط در دسترس نیست."
                }) { Text("انتخاب فایل") }
                OutlinedButton(enabled = enabled && !exporting, onClick = {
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
                }) { Text("دانلود فایل نمونه شمارش") }
            }
            OutlinedTextField(
                value = state.text,
                onValueChange = { actions.edit(it, state.type) },
                enabled = enabled,
                label = { Text("داده‌های Excel یا Google Sheets") },
                supportingText = { Text("ستون‌ها: کد یا نام کالا، مقدار، یادداشت اختیاری") },
                minLines = 4,
                maxLines = 8,
                modifier = Modifier.fillMaxWidth(),
            )
            feedback?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            val preview = state.preview
            if (preview != null && preview.rows.isNotEmpty()) {
                val changes = toPersianDigits(preview.changes.size.toString())
                val errors = toPersianDigits(preview.rows.count { it.error != null }.toString())
                Text("تغییر قابل ثبت: $changes  •  سطر دارای خطا: $errors", style = MaterialTheme.typography.bodyMedium)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = actions.preview, enabled = enabled && state.text.isNotBlank()) {
                    Text(if (state.isPreviewing) "در حال بررسی…" else "پیش‌نمایش")
                }
                Button(onClick = actions.commit, enabled = enabled && preview?.canCommit == true) {
                    Text("ثبت نهایی تغییرات")
                }
            }
        }
    }
}

@Composable
private fun BulkStockPreviewRow(row: BulkStockRow) {
    val colors = MaterialTheme.colorScheme
    val status = AppThemeTokens.statusColors
    val delta = row.delta
    fun amount(value: Double) = toPersianDigits(formatQuantity(value))
    val item = row.item
    RasadCard(Modifier.fillMaxWidth(), borderColor = if (row.error != null) colors.error else colors.outlineVariant) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val name = item?.name ?: row.identifier.ifBlank { "کالای نامشخص" }
            Text("سطر ${toPersianDigits(row.line.toString())} • $name", style = MaterialTheme.typography.titleSmall)
            if (item != null) Text("کد کالا: ${item.sku.orEmpty().ifBlank { "—" }}", style = MaterialTheme.typography.bodySmall)
            if (row.currentStock != null && row.newStock != null && delta != null) {
                Text("موجودی فعلی: ${amount(row.currentStock)} • موجودی جدید: ${amount(row.newStock)} ${item?.baseUnit.orEmpty()}",
                    style = MaterialTheme.typography.bodySmall)
                Text(
                    text = when {
                        delta > 0 -> "تغییر: \u2066+${amount(delta)}\u2069"
                        delta < 0 -> "تغییر: \u2066${amount(delta)}\u2069"
                        else -> "بدون تغییر"
                    },
                    color = when {
                        delta > 0 -> status.healthyContent
                        delta < 0 -> status.criticalContent
                        else -> colors.onSurfaceVariant
                    },
                    style = MaterialTheme.typography.labelLarge,
                )
            }
            row.error?.let { Text(it, color = colors.error, style = MaterialTheme.typography.bodySmall) }
        }
    }
}
