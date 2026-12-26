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

fun parsePositiveNumber(input: String): Double? {
    val normalized = normalizeToAsciiDigits(input).trim()
    if (normalized.isEmpty()) return null
    val value = normalized.toDoubleOrNull() ?: return null
    if (value <= 0.0 || value.isNaN() || value.isInfinite()) return null
    return value
}

fun parseNonNegativeNumber(input: String): Double? {
    val normalized = normalizeToAsciiDigits(input).trim()
    if (normalized.isEmpty()) return null
    val value = normalized.toDoubleOrNull() ?: return null
    if (value < 0.0 || value.isNaN() || value.isInfinite()) return null
    return value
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
    if (value.isNaN() || value.isInfinite()) return ""
    val sign = if (value < 0) "-" else ""
    val abs = kotlin.math.abs(value)
    val scaled = kotlin.math.round(abs * 100.0).toLong()
    val whole = scaled / 100
    val fraction = (scaled % 100).toInt()
    if (fraction == 0) return sign + whole.toString()
    val fractionText = fraction.toString().padStart(2, '0').trimEnd('0')
    return "$sign$whole.$fractionText"
}
