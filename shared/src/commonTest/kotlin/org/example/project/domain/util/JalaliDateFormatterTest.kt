package org.example.project.domain.util

import kotlin.test.Test
import kotlin.test.assertEquals

class JalaliDateFormatterTest {

    @Test
    fun convertsKnownUtcAnchorsToExactJalaliStrings() {
        assertEquals("۱۳۴۸/۱۰/۱۱ - ۰۳:۳۰", formatJalaliDateTime("1970-01-01T00:00:00Z"))
        assertEquals("۱۴۰۲/۱۲/۱۰ - ۰۳:۳۰", formatJalaliDateTime("2024-02-29T00:00:00Z"))
        assertEquals("۱۴۰۳/۰۱/۰۱ - ۰۳:۳۰", formatJalaliDateTime("2024-03-20T00:00:00Z"))
        assertEquals("۱۴۰۴/۱۰/۱۱ - ۰۳:۳۰", formatJalaliDateTime("2026-01-01T00:00:00Z"))
    }

    @Test
    fun handlesTehranMidnightRollover() {
        assertEquals("۱۴۰۲/۱۲/۲۹ - ۲۳:۵۹", formatJalaliDateTime("2024-03-19T20:29:00Z"))
        assertEquals("۱۴۰۳/۰۱/۰۱ - ۰۰:۰۰", formatJalaliDateTime("2024-03-19T20:30:00Z"))
    }

    @Test
    fun handlesLeapYearBoundary() {
        assertEquals("۱۴۰۳/۱۲/۳۰ - ۰۳:۳۰", formatJalaliDateTime("2025-03-20T00:00:00Z"))
        assertEquals("۱۴۰۴/۰۱/۰۱ - ۰۳:۳۰", formatJalaliDateTime("2025-03-21T00:00:00Z"))
    }

    @Test
    fun returnsEmptyForInvalidInput() {
        assertEquals("", formatJalaliDateTime(null))
        assertEquals("", formatJalaliDateTime(""))
        assertEquals("", formatJalaliDateTime("not-a-date"))
    }
}
