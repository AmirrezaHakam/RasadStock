package org.example.project.domain.util

import org.example.project.domain.model.CatalogItem
import org.example.project.domain.model.MovementType
import org.example.project.domain.model.ReorderSummaryItem

data class StockAdjustment(
    val id: String,
    val itemId: String,
    val delta: Double,
    val note: String?,
)

data class BulkStockRow(
    val line: Int,
    val identifier: String,
    val item: CatalogItem?,
    val currentStock: Double?,
    val newStock: Double?,
    val delta: Double?,
    val note: String?,
    val error: String?,
)

data class BulkStockPreview(
    val rows: List<BulkStockRow>,
    val type: MovementType = MovementType.AUDIT,
) {
    val changes = rows.filter {
        it.error == null && it.delta != null && (
            it.delta != 0.0 || type == MovementType.OPENING_BALANCE
        )
    }
    val canCommit = changes.isNotEmpty() && rows.none { it.error != null }
}

fun stockAdjustmentQuantity(text: String, type: MovementType): Double? = when (type) {
    MovementType.AUDIT, MovementType.OPENING_BALANCE -> parseNonNegativeNumber(text)
    MovementType.RESTOCK -> parsePositiveNumber(text)
    MovementType.WITHDRAWAL, MovementType.DISPATCH -> null
}

private val skuHeaders = setOf("sku", "کد", "کد کالا")
private val nameHeaders = setOf("name", "نام", "نام کالا")
private val quantityHeaders = setOf("quantity", "new_stock", "new stock", "مقدار", "تعداد", "موجودی جدید")
private val noteHeaders = setOf("note", "یادداشت")

fun parseBulkStock(
    raw: String,
    catalog: List<CatalogItem>,
    summary: List<ReorderSummaryItem>,
    type: MovementType,
): BulkStockPreview {
    val text = raw.removePrefix("\uFEFF")
    // Spreadsheet paste may contain many literal commas in a tab-separated note.
    val tabRows = parseDelimitedRows(text, '\t')
    val delimiter = if (tabRows.firstOrNull()?.cells?.size?.let { it > 1 } == true) '\t' else detectDelimiter(text)
    val rows = parseDelimitedRows(text, delimiter, requireClosedQuotes = true)
    val activeItems = catalog.filter { it.isActive }
    val bySku = activeItems.filter { !it.sku.isNullOrBlank() }.groupBy { normalizeDigitsInText(it.sku.orEmpty().trim()) }
    val byFoldedSku = bySku.entries.groupBy({ it.key.lowercase() }, { it.value }).mapValues { it.value.flatten() }
    val byName = activeItems.groupBy { it.name.trim().lowercase() }
    val balances = summary.associateBy { it.itemId }

    fun header(cells: List<String>) = cells.map { it.trim().lowercase() }
    val headers = rows.firstOrNull()?.let { header(it.cells) }.orEmpty()
    val hasHeader = headers.any { it in skuHeaders || it in nameHeaders } && headers.any { it in quantityHeaders }
    val templateStockColumn = headers.indexOf("current_stock")
    val parsed = rows.drop(if (hasHeader) 1 else 0).filterNot { hasHeader && header(it.cells) == headers }.map { row ->
        fun cell(index: Int) = row.cells.getOrNull(index)?.trim().orEmpty()
        val sku = cell(if (hasHeader) headers.indexOfFirst { it in skuHeaders } else 0)
        val hasNameColumn = !hasHeader && sku.isBlank() && row.cells.size >= 3
        val name = when {
            hasHeader -> cell(headers.indexOfFirst { it in nameHeaders })
            hasNameColumn -> cell(1)
            else -> sku
        }
        val quantityColumn = if (hasHeader) headers.indexOfFirst { it in quantityHeaders } else if (hasNameColumn) 2 else 1
        val identifier = sku.ifBlank { name }
        val normalizedSku = normalizeDigitsInText(sku)
        val matches = bySku[normalizedSku] ?: byFoldedSku[normalizedSku.lowercase()] ?: byName[name.lowercase()].orEmpty()
        val item = matches.singleOrNull()
        val summaryRow = item?.let { balances[it.id] }
        val current = summaryRow?.takeIf { !it.isUncounted }?.currentStock
        val rawQuantity = cell(quantityColumn)
        // Exported templates may carry forward an existing deficit without requesting a movement.
        val unchangedDeficit = current?.takeIf {
            type == MovementType.AUDIT && it < 0 && headers.getOrNull(quantityColumn) == "new_stock" &&
                normalizeToAsciiDigits(cell(templateStockColumn)).toDoubleOrNull() == it &&
                normalizeToAsciiDigits(rawQuantity).toDoubleOrNull() == it
        }
        val quantity = stockAdjustmentQuantity(rawQuantity, type) ?: unchangedDeficit
        val delta = when {
            quantity == null -> null
            type == MovementType.OPENING_BALANCE -> quantity
            type == MovementType.RESTOCK -> quantity
            type == MovementType.AUDIT && current != null -> quantity - current
            else -> null
        }
        val newStock = when {
            delta == null || quantity == null -> null
            type == MovementType.AUDIT -> if (current != null) quantity else null
            type == MovementType.OPENING_BALANCE -> if (current != null) current + delta else delta
            type == MovementType.RESTOCK -> if (current != null) current + delta else delta
            else -> null
        }
        val note = cell(if (hasHeader) headers.indexOfFirst { it in noteHeaders } else quantityColumn + 1).ifBlank { null }
        val error = when {
            matches.size > 1 -> "چند کالا با این نام یا کد پیدا شد. کد دقیق کالا را وارد کنید."
            item == null -> "کالای فعال با این نام یا کد پیدا نشد."
            type == MovementType.AUDIT && summaryRow == null -> "موجودی فعلی کالا در دسترس نیست."
            type == MovementType.AUDIT && current == null -> "این کالا هنوز شمارش نشده است؛ ابتدا موجودی اولیه ثبت کنید."
            type == MovementType.RESTOCK && summaryRow == null -> "موجودی فعلی کالا در دسترس نیست."
            quantity == null -> when (type) {
                MovementType.AUDIT -> "مقدار باید عددی و نامنفی باشد."
                MovementType.OPENING_BALANCE -> "مقدار موجودی اولیه باید عددی و نامنفی باشد."
                else -> "مقدار شارژ باید عددی و بیشتر از صفر باشد."
            }
            delta?.isFinite() != true || newStock?.isFinite() != true -> "مقدار واردشده خارج از محدوده است."
            row.cells.drop(if (hasHeader) headers.size else quantityColumn + 2).any { it.isNotBlank() } -> "تعداد ستون‌های سطر معتبر نیست."
            else -> null
        }
        BulkStockRow(row.lineNumber, identifier, item, current, newStock, delta, note, error)
    }
    val duplicates = parsed.mapNotNull { it.item?.id }.groupingBy { it }.eachCount().filterValues { it > 1 }.keys
    return BulkStockPreview(
        rows = parsed.map { row ->
            if (row.item?.id in duplicates) row.copy(error = listOfNotNull(row.error, "این کالا در فایل تکرار شده است.").joinToString(" "))
            else row
        },
        type = type,
    )
}

fun buildStockCountTemplate(catalog: List<CatalogItem>, summary: List<ReorderSummaryItem>): String = buildString {
    val balances = summary.associateBy { it.itemId }
    append("\uFEFFsku,name,unit,current_stock,new_stock,note\r\n")
    catalog.filter { it.isActive }.forEach { item ->
        val row = requireNotNull(balances[item.id]) { "موجودی فعلی همه کالاها در دسترس نیست." }
        val currentText = if (row.isUncounted) "" else row.currentStock.toString()
        val fields = listOf(item.sku.orEmpty(), item.name, item.baseUnit, currentText, currentText, "")
        append(fields.joinToString(",", transform = ::escapeCsv))
        append("\r\n")
    }
}
