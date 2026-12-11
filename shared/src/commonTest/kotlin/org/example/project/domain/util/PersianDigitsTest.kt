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
}
