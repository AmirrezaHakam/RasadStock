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
    }
}
