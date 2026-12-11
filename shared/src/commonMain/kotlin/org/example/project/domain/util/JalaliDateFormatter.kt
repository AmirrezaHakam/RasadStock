@file:OptIn(kotlin.time.ExperimentalTime::class)

package org.example.project.domain.util

import kotlinx.datetime.TimeZone
import kotlinx.datetime.number
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

private val TEHRAN_OFFSET = 3.hours + 30.minutes

internal fun gregorianToJalali(gy: Int, gm: Int, gd: Int): Triple<Int, Int, Int> {
    val gDaysInMonth = intArrayOf(0, 31, 59, 90, 120, 151, 181, 212, 243, 273, 304, 334)
    val gy2 = if (gm > 2) gy + 1 else gy
    var days = 355666 + (365 * gy) + ((gy2 + 3) / 4) - ((gy2 + 99) / 100) + ((gy2 + 399) / 400) + gd + gDaysInMonth[gm - 1]
    var jy = -1595 + (33 * (days / 12053))
    days %= 12053
    jy += 4 * (days / 1461)
    days %= 1461
    if (days > 365) {
        jy += (days - 1) / 365
        days = (days - 1) % 365
    }
    val jm = if (days < 186) 1 + (days / 31) else 7 + ((days - 186) / 30)
    val jd = 1 + if (days < 186) (days % 31) else ((days - 186) % 30)
    return Triple(jy, jm, jd)
}

fun parseInstantOrNull(iso: String?): Instant? {
    if (iso.isNullOrBlank()) return null
    return try {
        Instant.parse(iso)
    } catch (_: IllegalArgumentException) {
        null
    }
}

fun formatJalaliDateTime(isoTimestamp: String?): String {
    val instant = parseInstantOrNull(isoTimestamp) ?: return ""
    val local = (instant + TEHRAN_OFFSET).toLocalDateTime(TimeZone.UTC)
    return formatShiftDate(local.date.toString()) + " - " + formatShiftTime(local)
}

fun formatShiftDate(isoDate: String): String {
    val date = kotlinx.datetime.LocalDate.parse(isoDate)
    val (year, month, day) = gregorianToJalali(date.year, date.month.number, date.day)
    return toPersianDigits(listOf(year.toString().padStart(4, '0'), month.toString().padStart(2, '0'),
        day.toString().padStart(2, '0')).joinToString("/"))
}

fun formatShiftTime(local: kotlinx.datetime.LocalDateTime): String =
    toPersianDigits(local.hour.toString().padStart(2, '0') + ":" + local.minute.toString().padStart(2, '0'))

expect fun localShiftTime(instant: Instant = kotlin.time.Clock.System.now(), zoneId: String? = null): kotlinx.datetime.LocalDateTime
