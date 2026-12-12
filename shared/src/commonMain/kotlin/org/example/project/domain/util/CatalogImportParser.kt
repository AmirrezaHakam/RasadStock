package org.example.project.domain.util

import org.example.project.domain.model.CatalogImportPreview
import org.example.project.domain.model.CatalogImportRow
import org.example.project.domain.model.CatalogItem
import org.example.project.domain.model.InvalidCatalogImportRow

internal data class ParsedRow(val lineNumber: Int, val cells: List<String>)

private data class HeaderColumns(
    val sku: Int?,
    val name: Int?,
    val unit: Int?,
    val minStock: Int?,
    val isActive: Int?,
    val category: Int?,
)

private val DELIMITER_CANDIDATES = charArrayOf(',', ';', '\t')

private val SKU_HEADERS = setOf(
    "sku", "code", "item code", "itemcode", "barcode", "بارکد",
    "کد", "کد کالا", "شناسه", "شناسه کالا",
)

private val NAME_HEADERS = setOf(
    "name", "name fa", "namefa", "item name", "title",
    "نام", "نام کالا", "عنوان", "عنوان کالا",
)

private val UNIT_HEADERS = setOf(
    "unit", "base unit", "baseunit", "uom",
    "واحد", "واحد پایه", "یونیت",
)

private val MIN_STOCK_HEADERS = setOf(
    "min stock", "minstock", "minimum", "minimum stock", "reorder point",
    "reorderpoint", "min", "حداقل", "حداقل موجودی", "نقطه سفارش",
)

private val IS_ACTIVE_HEADERS = setOf(
    "is active", "isactive", "active", "status",
    "فعال", "وضعیت", "وضعیت فعال",
)

private val CATEGORY_HEADERS = setOf(
    "category", "group", "دسته", "دسته بندی", "گروه",
)

fun parseCatalogImport(rawText: String, existingItems: List<CatalogItem>): CatalogImportPreview {
    val text = rawText.removePrefix("\uFEFF")
    if (text.isBlank()) {
        return CatalogImportPreview(
            validNew = emptyList(),
            validUpdates = emptyList(),
            invalidRows = emptyList(),
            delimiter = ',',
            globalErrors = listOf("فایل واردات خالی است."),
        )
    }

    val delimiter = detectDelimiter(text)
    val parsedRows = parseDelimitedRows(text, delimiter)
    if (parsedRows.isEmpty()) {
        return CatalogImportPreview(
            validNew = emptyList(),
            validUpdates = emptyList(),
            invalidRows = emptyList(),
            delimiter = delimiter,
            globalErrors = listOf("هیچ سطر یا سرصفحه‌ای در فایل پیدا نشد."),
        )
    }

    val headerRow = parsedRows.first()
    val headerNames = headerRow.cells.map(::normalizeHeader)
    val columns = mapColumns(headerNames)
    val headers = buildMap {
        columns.sku?.let { put("sku", headerRow.cells[it].trim()) }
        columns.name?.let { put("name", headerRow.cells[it].trim()) }
        columns.unit?.let { put("unit", headerRow.cells[it].trim()) }
        columns.minStock?.let { put("min_stock", headerRow.cells[it].trim()) }
        columns.isActive?.let { put("is_active", headerRow.cells[it].trim()) }
        columns.category?.let { put("category", headerRow.cells[it].trim()) }
    }
    val dataRows = parsedRows.drop(1)

    val missingReasons = buildList {
        if (columns.sku == null) add("ستون کد کالا (sku) پیدا نشد.")
        if (columns.name == null) add("ستون نام کالا (name) پیدا نشد.")
        if (columns.unit == null) add("ستون واحد (unit) پیدا نشد.")
    }
    if (missingReasons.isNotEmpty()) {
        return CatalogImportPreview(
            validNew = emptyList(),
            validUpdates = emptyList(),
            invalidRows = dataRows.map { row ->
                InvalidCatalogImportRow(
                    rowNumber = row.lineNumber,
                    raw = row.cells,
                    reasons = missingReasons,
                )
            },
            delimiter = delimiter,
            headers = headers,
            globalErrors = missingReasons,
        )
    }

    if (dataRows.isEmpty()) {
        return CatalogImportPreview(
            validNew = emptyList(),
            validUpdates = emptyList(),
            invalidRows = emptyList(),
            delimiter = delimiter,
            headers = headers,
            globalErrors = listOf("فایل فقط سرصفحه دارد و هیچ سطر داده‌ای ندارد."),
        )
    }

    val existingBySku = existingItems
        .mapNotNull { item -> item.sku?.trim()?.takeIf { it.isNotEmpty() }?.let { normalizeDigitsInText(it).lowercase() to item } }
        .toMap()
    val existingByName = existingItems.associateBy { item -> item.name.trim().lowercase() }

    val validNew = mutableListOf<CatalogImportRow>()
    val validUpdates = mutableListOf<CatalogImportRow>()
    val invalidRows = mutableListOf<InvalidCatalogImportRow>()
    val seenSkus = mutableMapOf<String, Int>()
    val seenNames = mutableMapOf<String, Int>()

    dataRows.forEach { row ->
        if (row.cells.all { it.isBlank() }) return@forEach

        val reasons = mutableListOf<String>()
        val sku = normalizeDigitsInText(cellAt(row, columns.sku)).trim()
        val name = cellAt(row, columns.name).trim()
        val unit = cellAt(row, columns.unit).trim()
        val minStockRaw = cellAt(row, columns.minStock)
        val isActiveRaw = cellAt(row, columns.isActive)
        val category = cellAt(row, columns.category).trim().ifBlank { "عمومی" }

        if (row.cells.size > headerNames.size && row.cells.drop(headerNames.size).any { it.isNotBlank() }) {
            reasons += "تعداد ستون‌های این سطر بیشتر از سرصفحه است."
        }
        if (sku.isBlank()) {
            reasons += "کد کالا خالی است."
        }
        if (name.isBlank()) {
            reasons += "نام کالا خالی است."
        }
        if (unit.isBlank()) {
            reasons += "واحد کالا خالی است."
        }

        val minStock = if (columns.minStock == null || minStockRaw.isBlank()) {
            0.0
        } else {
            parseNonNegativeNumber(minStockRaw) ?: run {
                reasons += "حداقل موجودی معتبر نیست."
                null
            }
        }

        val isActive = if (columns.isActive == null || isActiveRaw.isBlank()) {
            true
        } else {
            parseImportBoolean(isActiveRaw) ?: run {
                reasons += "وضعیت فعال بودن معتبر نیست؛ از true/false یا فعال/غیرفعال استفاده کنید."
                null
            }
        }

        val skuKey = sku.lowercase()
        if (skuKey.isNotEmpty()) {
            val previousRow = seenSkus[skuKey]
            if (previousRow != null) {
                reasons += "کد کالا در فایل تکراری است (سطر $previousRow)."
            } else {
                seenSkus[skuKey] = row.lineNumber
            }
        }

        val nameKey = name.lowercase()
        if (nameKey.isNotEmpty()) {
            val previousRow = seenNames[nameKey]
            if (previousRow != null) {
                reasons += "نام کالا در فایل تکراری است (سطر $previousRow)."
            } else {
                seenNames[nameKey] = row.lineNumber
            }
        }

        var existingItem: CatalogItem? = null
        if (skuKey.isNotEmpty() && nameKey.isNotEmpty() && reasons.isEmpty()) {
            val bySku = existingBySku[skuKey]
            val byName = existingByName[nameKey]
            existingItem = when {
                bySku != null -> {
                    if (byName != null && byName.id != bySku.id) {
                        reasons += "نام کالا برای کد دیگری در انبار ثبت شده است."
                    }
                    bySku
                }

                byName != null -> {
                    val existingSku = byName.sku?.trim().orEmpty()
                    if (existingSku.isNotEmpty() && !existingSku.equals(sku, ignoreCase = true)) {
                        reasons += "نام کالا قبلاً با کد «$existingSku» ثبت شده است."
                        null
                    } else {
                        byName
                    }
                }

                else -> null
            }
        }

        if (reasons.isNotEmpty() || minStock == null || isActive == null) {
            invalidRows += InvalidCatalogImportRow(
                rowNumber = row.lineNumber,
                raw = row.cells,
                reasons = reasons.ifEmpty { listOf("سطر معتبر نیست.") },
            )
            return@forEach
        }

        val importRow = CatalogImportRow(
            sku = sku,
            nameFa = name,
            unit = unit,
            minStock = minStock,
            isActive = isActive,
            category = category,
            rowNumber = row.lineNumber,
            existingItemId = existingItem?.id,
        )
        if (existingItem == null) {
            validNew += importRow
        } else {
            validUpdates += importRow
        }
    }

    return CatalogImportPreview(
        validNew = validNew,
        validUpdates = validUpdates,
        invalidRows = invalidRows,
        delimiter = delimiter,
        headers = headers,
        globalErrors = emptyList(),
    )
}

private fun cellAt(row: ParsedRow, index: Int?): String =
    if (index == null) "" else row.cells.getOrNull(index).orEmpty()

internal fun detectDelimiter(text: String): Char {
    val counts = IntArray(DELIMITER_CANDIDATES.size)
    var inQuotes = false
    var nonEmptyLines = 0
    var lineHasContent = false

    for (char in text) {
        if (char == '"') {
            inQuotes = !inQuotes
            if (!inQuotes) lineHasContent = true
            continue
        }
        if (inQuotes) {
            if (char == '\n') lineHasContent = true
            continue
        }
        if (char == '\n') {
            if (lineHasContent) nonEmptyLines++
            lineHasContent = false
            if (nonEmptyLines >= 10) break
            continue
        }
        if (char == '\r') continue
        if (!char.isWhitespace()) lineHasContent = true
        val index = DELIMITER_CANDIDATES.indexOf(char)
        if (index >= 0) counts[index]++
    }

    val max = counts.maxOrNull() ?: 0
    if (max == 0) return ','
    return DELIMITER_CANDIDATES[counts.indexOf(max)]
}

internal fun parseDelimitedRows(
    text: String,
    delimiter: Char,
    requireClosedQuotes: Boolean = false,
): List<ParsedRow> {
    val rows = mutableListOf<ParsedRow>()
    var cells = mutableListOf<String>()
    val field = StringBuilder()
    var inQuotes = false
    var lineNumber = 1
    var rowStartLine = 1

    fun finishRow() {
        cells.add(field.toString())
        field.clear()
        if (cells.any { it.isNotBlank() }) {
            rows.add(ParsedRow(rowStartLine, cells.toList()))
        }
        cells = mutableListOf()
    }

    var index = 0
    while (index < text.length) {
        val char = text[index]
        if (inQuotes) {
            when (char) {
                '"' -> {
                    if (index + 1 < text.length && text[index + 1] == '"') {
                        field.append('"')
                        index++
                    } else {
                        inQuotes = false
                    }
                }

                '\r' -> {
                    if (index + 1 < text.length && text[index + 1] == '\n') {
                        field.append('\n')
                        index++
                    } else {
                        field.append('\n')
                    }
                    lineNumber++
                }

                '\n' -> {
                    field.append('\n')
                    lineNumber++
                }

                else -> field.append(char)
            }
        } else {
            when (char) {
                '"' -> inQuotes = true
                delimiter -> {
                    cells.add(field.toString())
                    field.clear()
                }

                '\r' -> {
                    finishRow()
                    if (index + 1 < text.length && text[index + 1] == '\n') index++
                    lineNumber++
                    rowStartLine = lineNumber
                }

                '\n' -> {
                    finishRow()
                    lineNumber++
                    rowStartLine = lineNumber
                }

                else -> field.append(char)
            }
        }
        index++
    }

    require(!requireClosedQuotes || !inQuotes) { "نقل‌قول سطر $rowStartLine بسته نشده است." }
    if (field.isNotEmpty() || cells.isNotEmpty()) {
        finishRow()
    }
    return rows
}

private fun mapColumns(headers: List<String>): HeaderColumns {
    var sku: Int? = null
    var name: Int? = null
    var unit: Int? = null
    var minStock: Int? = null
    var isActive: Int? = null
    var category: Int? = null

    headers.forEachIndexed { index, header ->
        when {
            sku == null && header in SKU_HEADERS -> sku = index
            name == null && header in NAME_HEADERS -> name = index
            unit == null && header in UNIT_HEADERS -> unit = index
            minStock == null && header in MIN_STOCK_HEADERS -> minStock = index
            isActive == null && header in IS_ACTIVE_HEADERS -> isActive = index
            category == null && header in CATEGORY_HEADERS -> category = index
        }
    }

    return HeaderColumns(
        sku = sku,
        name = name,
        unit = unit,
        minStock = minStock,
        isActive = isActive,
        category = category,
    )
}

private fun normalizeHeader(raw: String): String =
    raw.removePrefix("\uFEFF")
        .trim()
        .lowercase()
        .replace('ي', 'ی')
        .replace('ك', 'ک')
        .replace('\u200c', ' ')
        .replace('_', ' ')
        .replace('-', ' ')
        .replace(Regex("\\s+"), " ")

private fun parseImportBoolean(raw: String): Boolean? {
    val normalized = raw.trim().lowercase()
        .replace('ي', 'ی')
        .replace('ك', 'ک')
        .replace('\u200c', ' ')
        .replace(Regex("\\s+"), " ")
    return when (normalized) {
        "true", "1", "yes", "y", "on", "فعال", "بله", "درست" -> true
        "false", "0", "no", "n", "off", "غیر فعال", "غیرفعال", "خیر", "نادرست" -> false
        else -> null
    }
}
