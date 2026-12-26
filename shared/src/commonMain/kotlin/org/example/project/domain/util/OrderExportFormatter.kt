package org.example.project.domain.util

import org.example.project.domain.model.ReorderSummaryItem
import org.example.project.domain.model.StockStatus

internal const val UTF8_BOM = "\uFEFF"

private val CSV_HEADER = listOf(
    "نام کالا",
    "دسته‌بندی",
    "واحد پایه",
    "موجودی فعلی",
    "مصرف روزانه",
    "روزهای باقی‌مانده",
    "پیشنهاد سفارش دو هفته‌ای",
    "وضعیت",
)

fun buildOrderCsv(rows: List<ReorderSummaryItem>): String = buildString {
    append(UTF8_BOM)
    append(CSV_HEADER.joinToString(",") { escapeCsv(it) })
    append("\r\n")
    rows.forEach { row ->
        append(
            listOf(
                escapeCsv(row.name),
                escapeCsv(row.category),
                escapeCsv(row.baseUnit),
                if (row.isUncounted) "شمارش‌نشده" else formatQuantity(row.currentStock!!),
                formatQuantity(row.avgDailyBurn),
                row.estDaysRemaining?.let { formatQuantity(it) } ?: "",
                formatQuantity(row.suggestedBiweeklyOrder),
                escapeCsv(row.stockStatus.toPersianLabel()),
            ).joinToString(","),
        )
        append("\r\n")
    }
}

fun buildOrderTextSummary(rows: List<ReorderSummaryItem>, title: String = "سفارش انبار شعبه"): String = buildString {
    appendLine(title)
    if (rows.isEmpty()) {
        append("موردی برای سفارش وجود ندارد.")
        return@buildString
    }
    rows.forEachIndexed { index, row ->
        val days = row.estDaysRemaining?.let { formatQuantity(it) } ?: "-"
        val stockText = if (row.isUncounted) "شمارش‌نشده" else "${formatQuantity(row.currentStock!!)} ${row.baseUnit}"
        append("${index + 1}. ${row.name} | موجودی: $stockText")
        append(" | مصرف روزانه: ${formatQuantity(row.avgDailyBurn)}")
        append(" | روز باقی‌مانده: $days")
        append(" | پیشنهاد سفارش: ${formatQuantity(row.suggestedBiweeklyOrder)} ${row.baseUnit}")
        val statusText = if (row.isUncounted) "شمارش‌نشده" else row.stockStatus.toPersianLabel()
        append(" | وضعیت: $statusText")
        if (index < rows.lastIndex) appendLine()
    }
}

fun StockStatus.toPersianLabel(): String = when (this) {
    StockStatus.CRITICAL -> "بحرانی"
    StockStatus.LOW -> "رو به اتمام"
    StockStatus.HEALTHY -> "مطلوب"
}

internal fun escapeCsv(value: String): String {
    val needsQuoting = value.any { it == ',' || it == '"' || it == '\n' || it == '\r' }
    val escaped = value.replace("\"", "\"\"")
    return if (needsQuoting) "\"$escaped\"" else escaped
}
