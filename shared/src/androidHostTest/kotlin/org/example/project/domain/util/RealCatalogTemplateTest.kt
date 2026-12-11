package org.example.project.domain.util

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class RealCatalogTemplateTest {

    @Test
    fun parsesAll126ItemsWithoutSkuOrNameConflicts() {
        val template = generateSequence(File("").absoluteFile) { it.parentFile }
            .map { it.resolve("docs/catalog_template.csv") }
            .firstOrNull { it.isFile }
        val csv = assertNotNull(template, "Could not locate docs/catalog_template.csv").readText()

        val preview = parseCatalogImport(csv, emptyList())

        assertTrue(preview.globalErrors.isEmpty(), preview.globalErrors.toString())
        assertEquals(0, preview.invalidRows.size, preview.invalidRows.toString())
        assertEquals(0, preview.validUpdates.size)
        assertEquals(126, preview.totalDataRows)
        assertEquals(126, preview.commitRowCount)

        val items = preview.validNew
        assertEquals(126, items.map { it.sku.lowercase() }.toSet().size)
        assertEquals(126, items.map { it.nameFa.lowercase() }.toSet().size)
        assertTrue(items.all { it.minStock == 0.0 && it.isActive })

        val bySku = items.associateBy { it.sku }
        for (number in 4..21) {
            val sku = "SYR-" + number.toString().padStart(3, '0')
            assertEquals("بطری", bySku.getValue(sku).unit, sku)
        }
        val packs = listOf("CLN-001", "CLN-014", "ING-007", "ING-008", "ING-009", "ING-010", "ING-012")
        for (sku in packs) assertEquals("بسته", bySku.getValue(sku).unit, sku)
        val pieces = listOf(
            "SYR-001", "SYR-002", "SYR-003", "ING-027", "ING-016", "COF-009",
            "COF-010", "ING-025", "CLN-009", "CLN-012", "CLN-013",
        )
        for (sku in pieces) assertEquals("عدد", bySku.getValue(sku).unit, sku)
    }
}
