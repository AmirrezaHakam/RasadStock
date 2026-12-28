package org.example.project.domain.util

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PersianDigitsTest {

    @Test
    fun normalizesPersianAndArabicDigits() {
        assertEquals("1403/01/15", normalizeToAsciiDigits("۱۴۰۳/۰۱/۱۵"))
        assertEquals("1403/01/15", normalizeToAsciiDigits("١٤٠٣/٠١/١٥"))
        assertEquals("1234567890", normalizeToAsciiDigits("۱۲۳۴۵۶۷۸۹۰"))
        assertEquals("1234567890", normalizeToAsciiDigits("١٢٣٤٥٦٧٨٩٠"))
    }

    @Test
    fun normalizesDecimalAndStripsSeparators() {
        assertEquals("12.5", normalizeToAsciiDigits("۱۲٫۵"))
        assertEquals("1250", normalizeToAsciiDigits("1,250"))
        assertEquals("1250", normalizeToAsciiDigits("۱٬۲۵۰"))
        assertEquals("1250", normalizeToAsciiDigits("1 250"))
    }

    @Test
    fun parsesPositiveNumbersOnly() {
        assertEquals(12.5, parsePositiveNumber("۱۲٫۵"))
        assertEquals(1250.0, parsePositiveNumber("۱٬۲۵۰"))
        assertNull(parsePositiveNumber("0"))
        assertNull(parsePositiveNumber("۰"))
        assertNull(parsePositiveNumber("-5"))
        assertNull(parsePositiveNumber(""))
        assertNull(parsePositiveNumber("abc"))
    }

    @Test
    fun formatsQuantityWithoutTrailingZeros() {
        assertEquals("2", formatQuantity(2.0))
        assertEquals("2.5", formatQuantity(2.5))
        assertEquals("2.25", formatQuantity(2.25))
        assertEquals("0", formatQuantity(0.0))
    }

    @Test
    fun convertsAsciiDigitsToPersian() {
        assertEquals("۱۴۰۳/۱۲/۲۹", toPersianDigits("1403/12/29"))
        assertEquals("مطلوب ۲", toPersianDigits("مطلوب 2"))
    }

    @Test
    fun acceptsLocalizedDecimalAndGroupedQuantitiesOnly() {
        for (text in listOf("  ۱٫۵  ", "١٫٥", "۱/۵", "1.5")) {
            assertEquals(1.5, parsePositiveNumber(text), text)
        }
        assertEquals(0.5, parsePositiveNumber(".5"))
        for (text in listOf("1,250", "۱٬۲۵۰", "1 250", "1\u00A0250")) {
            assertEquals(1250.0, parsePositiveNumber(text), text)
        }
        assertEquals(1000000.0, parsePositiveNumber("۱٬۰۰۰٬۰۰۰"))
        assertEquals(0.0, parseNonNegativeNumber("۰"))
        for (text in listOf(
            "1,5", "۱٬۵", "1 2", "1,,2", "12,34", "1,234 567", "1.2,345",
            "1f", "0x1p3", "1e20", "1e-3", "1e303", "1e309", "NaN", "Infinity",
            "1/2/3", "۱/۵٫۲", "۱/", "  ", "-1", "9".repeat(400),
        )) {
            assertNull(parsePositiveNumber(text), text)
            assertNull(parseNonNegativeNumber(text), text)
        }
    }

    @Test
    fun quantityEditRoundTripsWithinTheSupportedBounds() {
        for (raw in listOf("0.0002", "0.001", "1.234", "1.2345", "999999.9999", "1000000")) {
            val value = raw.toDouble()
            assertEquals(raw, formatQuantity(value))
            assertEquals(value, parsePositiveNumber(formatQuantity(value)))
        }
        for (raw in listOf("0.0000004", "0.00001", "0.0001", "1.23456", "1000000.0001")) {
            assertNull(parsePositiveNumber(raw), raw)
        }
        assertEquals(1e20, formatQuantity(1e20).toDouble())
        assertEquals("", formatQuantity(Double.POSITIVE_INFINITY))
    }
}
