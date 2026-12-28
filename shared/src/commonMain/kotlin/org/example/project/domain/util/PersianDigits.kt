package org.example.project.domain.util

private const val PERSIAN_ZERO = '\u06F0'
private const val PERSIAN_NINE = '\u06F9'
private const val ARABIC_ZERO = '\u0660'
private const val ARABIC_NINE = '\u0669'
private const val ARABIC_DECIMAL_SEPARATOR = '\u066B'
private const val ARABIC_THOUSANDS_SEPARATOR = '\u066C'

fun normalizeToAsciiDigits(input: String): String = buildString(input.length) {
    input.forEach { char ->
        when (char) {
            in PERSIAN_ZERO..PERSIAN_NINE -> append('0' + (char - PERSIAN_ZERO))
            in ARABIC_ZERO..ARABIC_NINE -> append('0' + (char - ARABIC_ZERO))
            ARABIC_DECIMAL_SEPARATOR -> append('.')
            ARABIC_THOUSANDS_SEPARATOR, ',', '\u00A0', ' ' -> Unit
            else -> append(char)
        }
    }
}

internal const val QUANTITY_SCALE = 10_000L
internal const val MAX_QUANTITY = 1_000_000.0
internal const val QUANTITY_FLOOR = 0.0001

// Only quantity fields treat a single slash as a Persian keyboard decimal point.
// Keep normalizeToAsciiDigits unchanged for dates, search and other free text.
fun parsePositiveNumber(input: String): Double? =
    parseNonNegativeNumber(input)?.takeIf { it > QUANTITY_FLOOR }

fun parseNonNegativeNumber(input: String): Double? {
    val raw = input.trim()
    if (raw.isEmpty() || raw.length > 64) return null
    val text = normalizeDigitsInText(raw).replace(ARABIC_DECIMAL_SEPARATOR, '.').replace('/', '.')
    val whole = text.substringBefore('.')
    val fraction = text.substringAfter('.', "")
    if ('.' in text && (fraction.isEmpty() || fraction.any { it !in '0'..'9' })) return null
    if (fraction.trimEnd('0').length > 4) return null

    val separator = whole.firstOrNull { it !in '0'..'9' }
    if (separator != null) {
        if (separator !in listOf(',', ARABIC_THOUSANDS_SEPARATOR, ' ', '\u00A0')) return null
        val groups = whole.split(separator)
        if (groups.first().length !in 1..3 || groups.drop(1).any { it.length != 3 }) return null
        if (groups.any { group -> group.any { it !in '0'..'9' } }) return null
    }
    val value = normalizeToAsciiDigits(text).toDoubleOrNull() ?: return null
    return value.takeIf { it == 0.0 || (it > QUANTITY_FLOOR && it <= MAX_QUANTITY) }
}

fun normalizeDigitsInText(input: String): String = buildString(input.length) {
    input.forEach { char ->
        when (char) {
            in PERSIAN_ZERO..PERSIAN_NINE -> append('0' + (char - PERSIAN_ZERO))
            in ARABIC_ZERO..ARABIC_NINE -> append('0' + (char - ARABIC_ZERO))
            else -> append(char)
        }
    }
}

fun normalizeSearchText(input: String): String =
    normalizeDigitsInText(input)
        .trim()
        .replace('\u064A', '\u06CC')
        .replace('\u0643', '\u06A9')
        .lowercase()

fun toPersianDigits(input: String): String = buildString(input.length) {
    input.forEach { char ->
        append(if (char in '0'..'9') PERSIAN_ZERO + (char - '0') else char)
    }
}

fun formatQuantity(value: Double): String {
    if (!value.isFinite()) return ""
    val magnitude = kotlin.math.abs(value)
    // Aggregated reports may exceed the per-line limit. Never saturate a Long.
    if (magnitude >= Long.MAX_VALUE.toDouble() / QUANTITY_SCALE) return value.toString()
    val scaled = kotlin.math.round(magnitude * QUANTITY_SCALE).toLong()
    val sign = if (value < 0 && scaled != 0L) "-" else ""
    val whole = scaled / QUANTITY_SCALE
    val fraction = scaled % QUANTITY_SCALE
    if (fraction == 0L) return sign + whole.toString()
    val fractionText = fraction.toString().padStart(4, '0').trimEnd('0')
    return "$sign$whole.$fractionText"
}
