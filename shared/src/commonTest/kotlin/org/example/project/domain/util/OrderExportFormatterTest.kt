package org.example.project.domain.util

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.example.project.domain.model.ReorderSummaryItem
import org.example.project.domain.model.StockStatus

class OrderExportFormatterTest {

    @Test
    fun csvStartsWithUtf8BomAndHeader() {
        val csv = buildOrderCsv(emptyList())

        assertTrue(csv.startsWith("\uFEFF"))
        assertTrue(csv.contains("نام کالا"))
        assertTrue(csv.contains("پیشنهاد سفارش دو هفته‌ای"))
    }

    @Test
    fun csvEscapesCommasAndQuotes() {
        val csv = buildOrderCsv(
            listOf(
                ReorderSummaryItem(
                    itemId = "item-1",
                    name = "شیر, پرچرب",
                    category = "لبنیات \"محلی\"",
                    baseUnit = "میلی‌لیتر",
                    safetyStockBase = 5000.0,
                    currentStock = 12000.5,
                    avgDailyBurn = 900.25,
                    estDaysRemaining = 13.3,
                    suggestedBiweeklyOrder = 12554.0,
                    stockStatus = StockStatus.LOW,
                ),
            ),
        )

        assertTrue(csv.contains("\"شیر, پرچرب\""))
        assertTrue(csv.contains("\"لبنیات \"\"محلی\"\"\""))
        assertTrue(csv.contains("12000.5"))
        assertTrue(csv.contains("رو به اتمام"))
    }

    @Test
    fun textSummaryIsPersianAndCopyReady() {
        val text = buildOrderTextSummary(
            listOf(
                ReorderSummaryItem(
                    itemId = "item-1",
                    name = "دانه قهوه",
                    category = "قهوه",
                    baseUnit = "گرم",
                    safetyStockBase = 2000.0,
                    currentStock = 500.0,
                    avgDailyBurn = 200.0,
                    estDaysRemaining = 2.5,
                    suggestedBiweeklyOrder = 4300.0,
                    stockStatus = StockStatus.CRITICAL,
                ),
            ),
        )

        assertTrue(text.contains("سفارش انبار شعبه"))
        assertTrue(text.contains("دانه قهوه"))
        assertTrue(text.contains("پیشنهاد سفارش: 4300 گرم"))
        assertTrue(text.contains("وضعیت: بحرانی"))
    }

    @Test
    fun healthyStockLabelIsOptimal() {
        assertEquals("مطلوب", StockStatus.HEALTHY.toPersianLabel())
    }

    @Test
    fun escapeCsvHandlesSpecialCases() {
        assertEquals("plain", escapeCsv("plain"))
        assertEquals("\"a,b\"", escapeCsv("a,b"))
        assertEquals("\"say \"\"hi\"\"\"", escapeCsv("say \"hi\""))
    }
}
