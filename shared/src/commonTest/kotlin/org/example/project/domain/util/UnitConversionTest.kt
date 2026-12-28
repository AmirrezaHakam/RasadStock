package org.example.project.domain.util

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import org.example.project.domain.model.UnitPreset

class UnitConversionTest {

    private val packKgPreset = UnitPreset(
        id = "p-pack",
        itemId = "item-coffee",
        label = "بسته",
        multiplierToBase = 0.07,
        sortOrder = 0,
    )

    private val cartonKgPreset = UnitPreset(
        id = "p-carton",
        itemId = "item-coffee",
        label = "کارتن",
        multiplierToBase = 0.7,
        sortOrder = 1,
    )

    private val bottleCountPreset = UnitPreset(
        id = "p-bottle",
        itemId = "item-cap",
        label = "بطری",
        multiplierToBase = 250.0,
        sortOrder = 0,
    )

    @Test
    fun primaryPresetFollowsLowestSortOrder() {
        val unsorted = listOf(cartonKgPreset, packKgPreset)
        assertEquals(packKgPreset, primaryPreset(unsorted))
        assertEquals(listOf(packKgPreset, cartonKgPreset), unsorted.sortedPresets())
        assertNull(primaryPreset(emptyList()))
    }

    @Test
    fun convertsIntegerAndDecimalPresetQuantitiesToBaseUnit() {
        // Eliminates IEEE-754 artifact (3 * 0.07 = 0.21000000000000002)
        assertEquals(0.21, convertToBaseQuantity(3.0, packKgPreset))
        assertEquals(250.0, convertToBaseQuantity(1.0, bottleCountPreset))
        assertEquals(625.0, convertToBaseQuantity(2.5, bottleCountPreset))
        assertEquals(0.105, convertToBaseQuantity(1.5, packKgPreset))
        assertEquals(1.4, convertToBaseQuantity(2.0, cartonKgPreset))
    }

    @Test
    fun switchingToBaseUnitLeavesQuantityUnchanged() {
        assertEquals(3.0, convertToBaseQuantity(3.0, null))
        assertEquals(0.21, convertToBaseQuantity(0.21, null))
        assertEquals(2.5, convertToBaseQuantity(2.5, null))
    }

    @Test
    fun formatsConversionPreviewInPersianForPresetAndHidesForBaseUnit() {
        assertEquals("معادل: ۰.۲۱ کیلوگرم", conversionPreviewText("3", packKgPreset, "کیلوگرم"))
        assertEquals("معادل: ۰.۲۱ کیلوگرم", conversionPreviewText("۳", packKgPreset, "کیلوگرم"))
        assertEquals("معادل: ۰.۱۰۵ کیلوگرم", conversionPreviewText("۱٫۵", packKgPreset, "کیلوگرم"))
        assertEquals("معادل: ۲۵۰ عدد", conversionPreviewText("1", bottleCountPreset, "عدد"))
        assertEquals("هر ۱ بسته = ۰.۰۷ کیلوگرم", conversionPreviewText("", packKgPreset, "کیلوگرم"))
        assertEquals("هر ۱ بسته = ۰.۰۷ کیلوگرم", conversionPreviewText("abc", packKgPreset, "کیلوگرم"))
        assertNull(conversionPreviewText("3", null, "کیلوگرم"))
        assertNull(conversionPreviewText("", null, "کیلوگرم"))
    }

    @Test
    fun formatsConversionQuantityWithUpToFourDecimalsAndNoTrailingZeros() {
        assertEquals("250", formatConversionQuantity(250.0))
        assertEquals("0.21", formatConversionQuantity(0.21000000000000002))
        assertEquals("0.105", formatConversionQuantity(0.105))
        assertEquals("0.0025", formatConversionQuantity(0.0025))
    }
}
