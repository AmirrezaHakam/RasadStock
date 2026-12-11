package org.example.project.domain.util

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.example.project.domain.model.CatalogItem

class CatalogImportParserTest {

    @Test
    fun parsesCsvWithBomPersianDigitsAndQuotedValues() {
        val raw = "\uFEFFsku,name,unit,min_stock,is_active,category\r\n" +
            "MILK-010,\"شیر, پرچرب\",میلی‌لیتر,\"۵٬۰۰۰\",true,لبنیات\r\n" +
            "BEANS-010,دانه قهوه,گرم,,غیرفعال,قهوه\r\n"

        val preview = parseCatalogImport(raw, emptyList())

        assertTrue(preview.globalErrors.isEmpty())
        assertEquals(',', preview.delimiter)
        assertEquals(2, preview.validNew.size)
        assertTrue(preview.canCommit)

        val milk = preview.validNew.first()
        assertEquals("MILK-010", milk.sku)
        assertEquals("شیر, پرچرب", milk.nameFa)
        assertEquals(5000.0, milk.minStock)
        assertTrue(milk.isActive)
        assertEquals("لبنیات", milk.category)
        assertEquals(2, milk.rowNumber)

        val beans = preview.validNew.last()
        assertEquals(0.0, beans.minStock)
        assertFalse(beans.isActive)
        assertEquals(3, beans.rowNumber)
    }

    @Test
    fun detectsExistingItemsBySkuOrLegacyName() {
        val existing = listOf(
            CatalogItem(
                id = "item-milk",
                name = "شیر پرچرب",
                category = "لبنیات",
                baseUnit = "لیتر",
                sku = "MILK-001",
            ),
            CatalogItem(
                id = "item-legacy",
                name = "کالای قدیمی",
                category = "عمومی",
                baseUnit = "عدد",
                sku = null,
            ),
        )
        val raw = "sku,name,unit\n" +
            "MILK-001,شیر پرچرب,لیتر\n" +
            "LEG-1,کالای قدیمی,عدد\n" +
            "OTHER-1,شیر پرچرب,لیتر\n"

        val preview = parseCatalogImport(raw, existing)

        assertEquals(2, preview.validUpdates.size)
        assertEquals(1, preview.invalidRows.size)
        assertEquals("item-milk", preview.validUpdates.first().existingItemId)
        assertEquals("item-legacy", preview.validUpdates.last().existingItemId)
        assertTrue(preview.invalidRows.single().reasons.any { it.contains("تکراری") })
    }

    @Test
    fun rejectsDuplicateSkuAndHandlesQuotedNewlinesWithLineNumbers() {
        val raw = "sku,name,unit\n" +
            "A-1,\"نام\nچندخطی\",عدد\n" +
            "A-1,کالای دوم,عدد\n"

        val preview = parseCatalogImport(raw, emptyList())

        assertEquals(1, preview.validNew.size)
        assertEquals(1, preview.invalidRows.size)
        assertEquals(4, preview.invalidRows.single().rowNumber)
        assertTrue(preview.invalidRows.single().reasons.any { it.contains("تکراری") })
    }

    @Test
    fun reportsMissingRequiredHeaders() {
        val preview = parseCatalogImport("sku,name\nA-1,کالا\n", emptyList())

        assertTrue(preview.globalErrors.any { it.contains("unit") })
        assertFalse(preview.canCommit)
        assertEquals(1, preview.invalidRows.size)
    }
}
