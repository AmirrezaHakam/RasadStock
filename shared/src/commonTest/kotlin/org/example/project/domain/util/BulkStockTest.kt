package org.example.project.domain.util

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import org.example.project.domain.model.CatalogItem
import org.example.project.domain.model.MovementType
import org.example.project.domain.model.ReorderSummaryItem
import org.example.project.domain.model.StockStatus

class BulkStockTest {
    private val cup = CatalogItem("cup", "Cup", "مصرفی", "عدد", sku = "C1")
    private val mug = CatalogItem("mug", "ماگ", "مصرفی", "عدد", sku = "M2")
    private val bowl = CatalogItem("bowl", "کاسه", "مصرفی", "عدد")
    private val catalog = listOf(cup, mug, bowl)
    private val summary = catalog.map {
        ReorderSummaryItem(it.id, it.name, it.category, it.baseUnit, 1.0, 10.0, 0.0,
            suggestedBiweeklyOrder = 0.0, stockStatus = StockStatus.HEALTHY)
    }

    @Test
    fun tsvAuditUsesExactCountsAndSkipsUnchangedRows() {
        val result = parseBulkStock(
            "\uFEFFsku\tname\tquantity\tnote\r\nC۱\tماگ\t۰\tکسری\r\n\tماگ\t١٢\tاضافه\n\tکاسه\t۱۰\t",
            catalog, summary, MovementType.AUDIT,
        )
        assertTrue(result.canCommit)
        assertEquals(listOf("cup", "mug", "bowl"), result.rows.map { it.item?.id })
        assertEquals(listOf(-10.0, 2.0, 0.0), result.rows.map { it.delta })
        assertEquals(listOf(0.0, 12.0, 10.0), result.rows.map { it.newStock })
        assertEquals(listOf("کسری", "اضافه"), result.changes.map { it.note })
    }

    @Test
    fun csvSupportsQuotedNotesAndHeaderlessNameFallback() {
        val result = parseBulkStock(" cup ,۲٫۵,\"شکسته, \"\"لب‌پر\"\"\"\nM2,۳,رسید", catalog, summary, MovementType.RESTOCK)
        assertTrue(result.canCommit)
        assertEquals(listOf(2.5, 3.0), result.changes.map { it.delta })
        assertEquals(listOf(12.5, 13.0), result.changes.map { it.newStock })
        assertEquals("شکسته, \"لب‌پر\"", result.changes.first().note)
    }

    @Test
    fun semicolonReportsDuplicatesUnmatchedAndInvalidQuantities() {
        val result = parseBulkStock(
            "sku;name;quantity\nC1;;۱۱\n;cup;۱۲\nUNKNOWN;;۲\nM2;;-۲\n;کاسه;abc",
            catalog, summary, MovementType.AUDIT,
        )
        assertFalse(result.canCommit)
        assertTrue(result.rows[0].error.orEmpty().contains("تکرار"))
        assertTrue(result.rows[1].error.orEmpty().contains("تکرار"))
        assertTrue(result.rows[2].error.orEmpty().contains("پیدا نشد"))
        assertTrue(result.rows[3].error.orEmpty().contains("نامنفی"))
        assertTrue(result.rows[4].error.orEmpty().contains("عددی"))
        assertFalse(parseBulkStock("C1;۰", catalog, summary, MovementType.RESTOCK).canCommit)
    }

    @Test
    fun tsvKeepsCommasInsideNotesAndRejectsUnclosedQuotes() {
        val result = parseBulkStock(
            "C1\t۲\tردیف، اول, دوم, سوم, چهارم\n\tماگ\t٣\tنام بدون کد",
            catalog, summary, MovementType.RESTOCK,
        )
        assertTrue(result.canCommit)
        assertEquals(listOf(2.0, 3.0), result.changes.map { it.delta })
        assertFailsWith<IllegalArgumentException> {
            parseBulkStock("C1,2,\"یادداشت ناتمام", catalog, summary, MovementType.RESTOCK)
        }
    }

    @Test
    fun exportedDeficitIsUnchangedButAnEditedNegativeCountIsRejected() {
        val deficitSummary = summary.map { if (it.itemId == "cup") it.copy(currentStock = -5.0) else it }
        val template = buildStockCountTemplate(catalog, deficitSummary)
        val changed = template.replace("M2,ماگ,عدد,10.0,10.0,", "M2,ماگ,عدد,10.0,12.0,")
        val preview = parseBulkStock(changed, catalog, deficitSummary, MovementType.AUDIT)
        assertTrue(preview.canCommit)
        assertEquals(0.0, preview.rows.first().delta)
        assertEquals(listOf("mug"), preview.changes.map { it.item?.id })
        val editedNegative = changed.replace("-5.0,-5.0", "-5.0,-6.0")
        assertFalse(parseBulkStock(editedNegative, catalog, deficitSummary, MovementType.AUDIT).canCommit)
    }

    @Test
    fun skuMatchingPrefersExactCaseAndAcceptsUniqueCaseInsensitiveMatch() {
        val exact = mug.copy(sku = "c1")
        val unique = parseBulkStock("c1;12", catalog, summary, MovementType.AUDIT)
        assertEquals("cup", unique.changes.single().item?.id)
        val caseSensitive = parseBulkStock("c1;12", listOf(cup, exact), summary, MovementType.AUDIT)
        assertEquals("mug", caseSensitive.changes.single().item?.id)
        val ambiguous = parseBulkStock("cAb;12", listOf(cup.copy(sku = "CAB"), mug.copy(sku = "Cab")), summary, MovementType.AUDIT)
        assertFalse(ambiguous.canCommit)
        assertTrue(ambiguous.rows.single().error.orEmpty().contains("چند کالا"))
    }

    @Test
    fun exportedTemplateHasBomAndRoundTripsAsUnchangedAudit() {
        val template = buildStockCountTemplate(catalog + mug.copy(id = "inactive", isActive = false), summary)
        assertTrue(template.startsWith("\uFEFFsku,name,unit,current_stock,new_stock,note\r\n"))
        val result = parseBulkStock(template, catalog, summary, MovementType.AUDIT)
        assertEquals(3, result.rows.size)
        assertEquals(listOf(0.0, 0.0, 0.0), result.rows.map { it.delta })
        assertTrue(result.rows.all { it.error == null })
        assertFalse(result.canCommit)
    }

    @Test
    fun openingBalanceAcceptsZeroOnUncountedItemsWhileAuditRejectsUncounted() {
        val uncountedSummary = catalog.map {
            ReorderSummaryItem(
                it.id, it.name, it.category, it.baseUnit, 1.0,
                currentStock = null, avgDailyBurn = 0.0,
                suggestedBiweeklyOrder = 0.0, stockStatus = StockStatus.HEALTHY,
                isCounted = false,
            )
        }
        val opening = parseBulkStock("C1\t۰\tناموجود\nM2\t۲۵\tشروع", catalog, uncountedSummary, MovementType.OPENING_BALANCE)
        assertTrue(opening.canCommit)
        assertEquals(listOf(null, null), opening.rows.map { it.currentStock })
        assertEquals(listOf(0.0, 25.0), opening.changes.map { it.delta })
        assertEquals(listOf(0.0, 25.0), opening.changes.map { it.newStock })

        // AUDIT must not treat null (uncounted) as 0.0
        val audit = parseBulkStock("C1\t۰", catalog, uncountedSummary, MovementType.AUDIT)
        assertFalse(audit.canCommit)
        assertTrue(audit.rows.single().error.orEmpty().contains("موجودی اولیه"))

        // Stock count template leaves uncounted stock cells blank instead of 0.0
        val template = buildStockCountTemplate(catalog, uncountedSummary)
        assertTrue(template.contains("C1,Cup,عدد,,,\r\n"))
    }
}
