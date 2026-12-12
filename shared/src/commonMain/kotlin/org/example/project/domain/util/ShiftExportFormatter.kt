package org.example.project.domain.util

import org.example.project.domain.model.ShiftItem
import org.example.project.domain.model.ShiftList

private val SHIFT_CSV_HEADER = listOf(
    "تاریخ (شمسی)",
    "شیفت",
    "مسئول شیفت",
    "نام کالا",
    "واحد",
    "مقدار کل",
)

private val SUMMARY_CSV_HEADER = listOf(
    "بازه گزارش",
    "نام کالا",
    "واحد",
    "مجموع خروج",
)

fun buildShiftCsv(list: ShiftList, items: List<ShiftItem>): String = buildString {
    append(UTF8_BOM)
    append(SHIFT_CSV_HEADER.joinToString(",") { escapeCsv(it) })
    append("\r\n")
    val jalaliDate = formatShiftDate(list.date)
    val supervisor = list.supervisorName.ifBlank { "ثبت نشده" }
    items.forEach { item ->
        append(
            listOf(
                escapeCsv(jalaliDate),
                escapeCsv(list.slot.label),
                escapeCsv(supervisor),
                escapeCsv(item.name),
                escapeCsv(item.unit),
                formatQuantity(item.quantity),
            ).joinToString(","),
        )
        append("\r\n")
    }
}

fun buildPeriodSummaryCsv(rangeLabel: String, items: List<ShiftItem>): String = buildString {
    append(UTF8_BOM)
    append(SUMMARY_CSV_HEADER.joinToString(",") { escapeCsv(it) })
    append("\r\n")
    items.forEach { item ->
        append(
            listOf(
                escapeCsv(rangeLabel),
                escapeCsv(item.name),
                escapeCsv(item.unit),
                formatQuantity(item.quantity),
            ).joinToString(","),
        )
        append("\r\n")
    }
}
